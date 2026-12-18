package com.example.jukebox.client;

import com.example.jukebox.YoutubeNoteBlock;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.concurrent.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.resources.ResourceLocation;
import io.github.jaredmdobson.concentus.OpusDecoder;
import io.github.jaredmdobson.concentus.OpusException;
import org.lwjgl.BufferUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class YtSession {
    private static final Logger LOG = LoggerFactory.getLogger("YoutubeNoteBlock");
    /** Моно, 48 кГц, 16 бит: стерео OpenAL не позиционирует и не затухает по расстоянию. */
    static final AudioFormat FORMAT = new AudioFormat(48000f, 16, 1, true, false);
    private static final int BYTES_PER_MS = 96;      // 48000 * 2 / 1000
    private static final int READY_CHUNKS = 250;     // ~5 с PCM, чтобы начальная прокачка буферов не дала тишину
    private static final Pattern ID = Pattern.compile("yt_\\d+");

    private static final ExecutorService POOL = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "YtNoteBlock-worker");
        t.setDaemon(true);
        return t;
    });
    private static final Map<String, YtSession> REGISTRY = new ConcurrentHashMap<>();

    private final String id, url;
    private final long elapsedMs;
    private final long receivedNs = System.nanoTime();
    private final LinkedBlockingQueue<byte[]> queue = new LinkedBlockingQueue<>(750); // ~15 с, дальше backpressure
    private Future<?> task;

    volatile boolean ready, failed, ended, closed, streamOpened, playedToEnd;
    volatile String title = "", error = "";

    private byte[] pending;   // только из потока звукового движка
    private int pendingPos;

    private YtSession(String id, String url, long elapsedMs) {
        this.id = id; this.url = url; this.elapsedMs = elapsedMs;
    }

    public static YtSession create(String id, String url, long elapsedMs) {
        YtSession s = new YtSession(id, url, elapsedMs);
        REGISTRY.put(id, s);
        s.task = POOL.submit(s::run);
        return s;
    }

    public static boolean isOurs(ResourceLocation loc) {
        return loc.getNamespace().equals(YoutubeNoteBlock.MOD_ID) && loc.getPath().contains("yt_");
    }

    /** Вызывается из миксина: поток открывается вне тика, в фоне. */
    public static CompletableFuture<AudioStream> open(ResourceLocation loc) {
        Matcher m = ID.matcher(loc.getPath());
        YtSession s = m.find() ? REGISTRY.get(m.group()) : null;
        return CompletableFuture.supplyAsync(() -> {
            if (s == null) throw new CompletionException(new IOException("Сессия закрыта"));
            try { return s.openStream(); }
            catch (IOException e) { throw new CompletionException(e); }
        }, POOL);
    }

    // ---------- фоновый воркер: ссылка -> прямой поток -> WebM -> Opus -> PCM ----------

    private void run() {
        try {
            YtResolver.Result r = YtResolver.resolve(url);
            title = r.title();
            try (RangedHttpStream http = new RangedHttpStream(r.streamUrl())) {
                WebmOpusReader webm = new WebmOpusReader(new BufferedInputStream(http, 1 << 16));
                OpusDecoder dec = new OpusDecoder(48000, 2);
                short[] pcm = new short[5760 * 2];
                byte[] frame;
                while (!closed && (frame = webm.nextFrame()) != null) {
                    int n;
                    try { n = dec.decode(frame, 0, frame.length, pcm, 0, 5760, false); }
                    catch (OpusException e) { continue; } // битый кадр пропускаем
                    byte[] out = new byte[n * 2];
                    for (int i = 0; i < n; i++) {
                        int m = (pcm[2 * i] + pcm[2 * i + 1]) / 2; // стерео -> моно
                        out[2 * i] = (byte) m;
                        out[2 * i + 1] = (byte) (m >> 8);
                    }
                    queue.put(out);
                    if (!ready && queue.size() >= READY_CHUNKS) ready = true;
                }
                ready = true;
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (Throwable t) {
            error = String.valueOf(t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName());
            LOG.error("Ошибка потока {}: {}", url, error, t);
            if (!ready) failed = true;
        } finally {
            ended = true;
            LOG.info("Поток {} завершён, closed={}, error='{}'", id, closed, error);
        }
    }

    // ---------- синхронизация и выдача PCM в OpenAL ----------

    private long targetBytes() {
        long ms = elapsedMs + (System.nanoTime() - receivedNs) / 1_000_000L;
        return ms * BYTES_PER_MS;
    }

    private AudioStream openStream() throws IOException {
        try {
            long deadline = System.nanoTime() + 40_000_000_000L;
            while (!ready && !failed && !closed) {
                if (System.nanoTime() > deadline) throw new IOException("Таймаут загрузки");
                Thread.sleep(50);
            }
            if (failed || closed) throw new IOException(failed ? error : "closed");
            streamOpened = true;

            // Догоняем «реальное время» трека: пропускаем PCM, пока не дойдём до текущей позиции.
            long skipped = 0;
            while (skipped < targetBytes()) {
                byte[] c = queue.poll(300, TimeUnit.MILLISECONDS);
                if (c == null) {
                    if (ended && queue.isEmpty()) break;
                    if (closed) throw new IOException("closed");
                    continue;
                }
                long need = targetBytes() - skipped;
                if (c.length <= need) {
                    skipped += c.length;
                } else {
                    pending = c;
                    pendingPos = (int) (need & ~1L);
                    break;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        }
        return new Stream();
    }

    private final class Stream implements AudioStream {
        @Override public AudioFormat getFormat() { return FORMAT; }

        @Override
        public ByteBuffer read(int size) throws IOException {
            ByteBuffer buf = BufferUtils.createByteBuffer(size);
            int filled = 0;
            boolean eof = false, natural = false;
            try {
                while (filled < size) {
                    if (pending == null || pendingPos >= pending.length) {
                        pending = queue.poll();
                        pendingPos = 0;
                        if (pending == null) {
                            if (ended && queue.isEmpty()) { eof = natural = true; break; }
                            if (closed) { eof = true; break; }
                            pending = queue.poll(200, TimeUnit.MILLISECONDS);
                            if (pending == null) {
                                if (ended && queue.isEmpty()) { eof = natural = true; }
                                break; // иначе недогруз: добьём тишиной
                            }
                        }
                    }
                    int n = Math.min(size - filled, pending.length - pendingPos);
                    buf.put(pending, pendingPos, n);
                    pendingPos += n;
                    filled += n;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                eof = true;
            }
            if (eof && filled == 0) {
                if (natural) playedToEnd = true;
                return null;
            }
            if (!eof && filled < size) buf.put(new byte[size - filled]); // тишина вместо обрыва источника
            if (natural) playedToEnd = true;
            buf.flip();
            return buf;
        }

        @Override public void close() { YtSession.this.close(); }
    }

    public void close() {
        if (closed) return;
        closed = true;
        if (task != null) task.cancel(true);
        queue.clear();
        REGISTRY.remove(id);
    }
}
