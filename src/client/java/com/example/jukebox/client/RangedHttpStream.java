package com.example.jukebox.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Скачивает поток кусками по 512 КБ. Конец определяется по Content-Range, а не по размеру куска. */
final class RangedHttpStream extends InputStream {
    private static final int CHUNK = 512 * 1024;
    private static final int RETRIES = 5;

    private final String url;
    private long pos;
    private long total = -1;
    private byte[] buf = new byte[0];
    private int bp;
    private boolean eof;

    RangedHttpStream(String url) { this.url = url; }

    private void fill() throws IOException {
        if (eof) return;
        IOException last = null;
        for (int attempt = 0; attempt < RETRIES; attempt++) {
            try {
                fetch();
                return;
            } catch (InterruptedIOException e) {
                throw e;
            } catch (IOException e) {
                last = e;
                try {
                    Thread.sleep(400L * (attempt + 1));
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new InterruptedIOException();
                }
            }
        }
        throw last;
    }

    private void fetch() throws IOException {
        long end = pos + CHUNK - 1;
        if (total > 0 && end >= total) end = total - 1;
        String u = url.contains("range=") ? url
                : url + (url.contains("?") ? "&" : "?") + "range=" + pos + "-" + end;
        HttpRequest req = HttpRequest.newBuilder(URI.create(u))
                .header("User-Agent", YtDownloader.UA)
                .header("Range", "bytes=" + pos + "-" + end)
                .timeout(Duration.ofSeconds(30))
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

        byte[] body = r.body();
        if (code == 200) {
            // Сервер проигнорировал Range и отдал файл целиком
            if (pos != 0) throw new IOException("Сервер не поддерживает Range");
            total = body.length;
        } else {
            String cr = r.headers().firstValue("Content-Range").orElse(null); // bytes 0-524287/1234567
            if (cr != null && cr.indexOf('/') > 0) {
                try { total = Long.parseLong(cr.substring(cr.indexOf('/') + 1).trim()); }
                catch (NumberFormatException ignored) {}
            }
        }
        buf = body;
        bp = 0;
        pos += body.length;
        if (body.length == 0 || (total > 0 && pos >= total)) eof = true;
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
