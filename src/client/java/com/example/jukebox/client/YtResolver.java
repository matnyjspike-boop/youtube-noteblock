package com.example.jukebox.client;

import java.io.IOException;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.StreamInfo;

public final class YtResolver {
    private YtResolver() {}

    public record Result(String title, String streamUrl) {}

    private static boolean init;

    private static synchronized void ensureInit() {
        if (!init) { NewPipe.init(new YtDownloader()); init = true; }
    }

    /** Блокирующий вызов: только из фонового потока. */
    public static Result resolve(String url) throws Exception {
        ensureInit();
        StreamInfo info = StreamInfo.getInfo(url);
        AudioStream best = null;
        int bestScore = Integer.MAX_VALUE;
        for (AudioStream s : info.getAudioStreams()) {
            if (s.getFormat() != MediaFormat.WEBMA_OPUS) continue;
            if (s.getDeliveryMethod() != DeliveryMethod.PROGRESSIVE_HTTP || !s.isUrl()) continue;
            int br = s.getAverageBitrate() > 0 ? s.getAverageBitrate() : 128;
            int score = Math.abs(br - 128); // ~128 кбит/с: хватает для музыки и мало трафика
            if (score < bestScore) { bestScore = score; best = s; }
        }
        if (best == null) throw new IOException("Нет Opus-потока (трансляция или видео недоступно)");
        return new Result(info.getName(), best.getContent());
    }
}
