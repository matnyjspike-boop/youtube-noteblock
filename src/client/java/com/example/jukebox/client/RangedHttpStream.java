package com.example.jukebox.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

final class RangedHttpStream extends InputStream {
    private static final int CHUNK = 512 * 1024;

    private final String url;
    private long pos;
    private byte[] buf = new byte[0];
    private int bp;
    private boolean eof;

    RangedHttpStream(String url) { this.url = url; }

    private void fill() throws IOException {
        if (eof) return;
        long end = pos + CHUNK - 1;
        String u = url.contains("range=") ? url
                : url + (url.contains("?") ? "&" : "?") + "range=" + pos + "-" + end; // googlevideo понимает и параметр, и заголовок
        HttpRequest req = HttpRequest.newBuilder(URI.create(u))
                .header("User-Agent", YtDownloader.UA)
                .header("Range", "bytes=" + pos + "-" + end)
                .timeout(Duration.ofSeconds(20))
                .GET().build();
        HttpResponse<byte[]> r;
        try {
            r = YtDownloader.HTTP.send(req, HttpResponse.BodyHandlers.ofByteArray());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        }
        int code = r.statusCode();
        if (code == 416) { eof = true; buf = new byte[0]; bp = 0; return; }
        if (code != 200 && code != 206) throw new IOException("HTTP " + code);
        buf = r.body();
        bp = 0;
        pos += buf.length;
        if (buf.length < CHUNK) eof = true;
    }

    @Override public int read() throws IOException {
        if (bp >= buf.length) { fill(); if (bp >= buf.length) return -1; }
        return buf[bp++] & 0xFF;
    }

    @Override public int read(byte[] b, int off, int len) throws IOException {
        if (len == 0) return 0;
        if (bp >= buf.length) { fill(); if (bp >= buf.length) return -1; }
        int n = Math.min(len, buf.length - bp);
        System.arraycopy(buf, bp, b, off, n);
        bp += n;
        return n;
    }
}
