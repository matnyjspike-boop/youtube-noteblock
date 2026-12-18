package com.example.jukebox.client;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

final class WebmOpusReader {
    private static final long SEGMENT = 0x18538067L, CLUSTER = 0x1F43B675L, BLOCK_GROUP = 0xA0L;
    private static final long SIMPLE_BLOCK = 0xA3L, BLOCK = 0xA1L;

    private final DataInputStream in;

    WebmOpusReader(InputStream raw) { this.in = new DataInputStream(raw); }

    /** Следующий кадр Opus или null в конце потока. */
    byte[] nextFrame() throws IOException {
        try {
            while (true) {
                long id = readId();
                if (id < 0) return null;
                long size = readSize();
                if (id == SEGMENT || id == CLUSTER || id == BLOCK_GROUP) continue; // контейнеры: заходим внутрь
                if (size < 0) throw new IOException("Элемент неизвестного размера: " + Long.toHexString(id));
                if (id == SIMPLE_BLOCK || id == BLOCK) {
                    if (size > (1 << 20)) throw new IOException("Слишком большой блок");
                    byte[] d = new byte[(int) size];
                    in.readFully(d);
                    int trackLen = Integer.numberOfLeadingZeros(d[0] & 0xFF) - 23; // длина vint номера дорожки
                    int off = trackLen + 2;                                         // + 2 байта таймкода
                    int flags = d[off] & 0xFF;
                    off += 1;
                    if ((flags & 0x06) != 0) throw new IOException("Lacing не поддерживается");
                    if (off >= d.length) continue;
                    return Arrays.copyOfRange(d, off, d.length);
                }
                skip(size);
            }
        } catch (EOFException e) {
            return null;
        }
    }

    private long readId() throws IOException {
        int b = in.read();
        if (b < 0) return -1;
        int len = Integer.numberOfLeadingZeros(b) - 23;
        if (len < 1 || len > 4) throw new IOException("Некорректный EBML ID");
        long v = b;
        for (int i = 1; i < len; i++) {
            int n = in.read();
            if (n < 0) throw new EOFException();
            v = (v << 8) | n;
        }
        return v;
    }

    private long readSize() throws IOException {
        int b = in.read();
        if (b < 0) throw new EOFException();
        int len = Integer.numberOfLeadingZeros(b) - 23;
        if (len < 1 || len > 8) throw new IOException("Некорректный EBML размер");
        int mask = 0xFF >> len;
        long v = b & mask;
        boolean allOnes = (b & mask) == mask;
        for (int i = 1; i < len; i++) {
            int n = in.read();
            if (n < 0) throw new EOFException();
            v = (v << 8) | n;
            if (n != 0xFF) allOnes = false;
        }
        return allOnes ? -1 : v;
    }

    private void skip(long n) throws IOException {
        while (n > 0) {
            long s = in.skip(n);
            if (s <= 0) {
                if (in.read() < 0) throw new EOFException();
                s = 1;
            }
            n -= s;
        }
    }
}
