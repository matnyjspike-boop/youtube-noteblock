package com.example.jukebox.client;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;

public final class YtDownloader extends Downloader {
    public static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0";
    public static final HttpClient HTTP = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private static final Set<String> SKIP = Set.of("connection", "content-length", "expect", "host", "upgrade", "accept-encoding");

    @Override
    public Response execute(Request request) throws IOException, ReCaptchaException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(request.url())).timeout(Duration.ofSeconds(20));
        boolean hasUa = false;
        for (Map.Entry<String, List<String>> e : request.headers().entrySet()) {
            String k = e.getKey();
            String lk = k.toLowerCase(Locale.ROOT);
            if (SKIP.contains(lk)) continue;
            if (lk.equals("user-agent")) hasUa = true;
            for (String v : e.getValue()) b.header(k, v);
        }
        if (!hasUa) b.header("User-Agent", UA);

        byte[] data = request.dataToSend();
        b.method(request.httpMethod(), data == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofByteArray(data));

        try {
            HttpResponse<String> r = HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (r.statusCode() == 429) throw new ReCaptchaException("Слишком много запросов", request.url());
            return new Response(r.statusCode(), "", r.headers().map(), r.body(), r.uri().toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
    }
}
