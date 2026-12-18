package io.codegraph.java.publish;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntFunction;

/**
 * Sends chunks to the Forge web trigger. Signs each body, retries on 429, 5xx and network errors (3 retries, waits 2, 4, 8 s).
 * Port of the .NET ChunkUploader. The URL and the secret are never logged and never put in an exception message.
 */
public final class ChunkUploader {
    public static final String SIGNATURE_HEADER = "x-codegraph-signature";
    private static final int MAX_RETRIES = 3;

    private final HttpClient client;
    private final URI uri;
    private final byte[] secret;
    private final Consumer<String> log;
    private final IntFunction<Duration> wait;

    public ChunkUploader(HttpClient client, String url, String secret, Consumer<String> log, IntFunction<Duration> wait) throws UploadRejectedException {
        try {
            this.uri = URI.create(url.trim());
            if (uri.getScheme() == null || !(uri.getScheme().equalsIgnoreCase("https") || uri.getScheme().equalsIgnoreCase("http"))) {
                throw new IllegalArgumentException();
            }
        } catch (RuntimeException e) {
            throw new UploadRejectedException("The upload URL is not a valid http or https URL.");
        }
        this.client = client;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.log = log;
        this.wait = wait != null ? wait : retry -> Duration.ofSeconds(1L << retry);
    }

    public static HttpClient defaultClient() {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build();
    }

    /** Returns "sha256=" + lower-case hex of HMAC-SHA256(secret, body). */
    public static String sign(byte[] secret, byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.length == 0 ? new byte[1] : secret, "HmacSHA256"));
            byte[] h = mac.doFinal(body);
            StringBuilder sb = new StringBuilder("sha256=");
            for (byte x : h) sb.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 is not available.");
        }
    }

    /** Uploads all chunks in order. Returns the body of the last server response. */
    public String upload(List<byte[]> bodies) throws UploadRejectedException {
        String last = "";
        for (int i = 0; i < bodies.size(); i++) last = sendWithRetry(bodies.get(i), i, bodies.size());
        return last;
    }

    private String sendWithRetry(byte[] body, int index, int total) throws UploadRejectedException {
        String signature = sign(secret, body);
        for (int attempt = 0; ; attempt++) {
            String failure;
            try {
                HttpRequest request = HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(120))
                        .header("Content-Type", "application/json")
                        .header(SIGNATURE_HEADER, signature)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                int code = response.statusCode();
                String text = response.body() == null ? "" : response.body();
                if (code >= 200 && code < 300) {
                    log.accept("Chunk " + (index + 1) + "/" + total + " sent (" + body.length + " bytes): " + shorten(text));
                    return text;
                }
                failure = "HTTP " + code + ": " + shorten(text);
                if (!(code == 429 || code >= 500)) {
                    throw new UploadRejectedException("Chunk " + (index + 1) + "/" + total + " was rejected. " + failure);
                }
            } catch (IOException e) {
                failure = e.getClass().getSimpleName() + " (network error)";
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new UploadRejectedException("The upload was interrupted.");
            }
            if (attempt >= MAX_RETRIES) {
                throw new UploadRejectedException("Chunk " + (index + 1) + "/" + total + " failed after " + MAX_RETRIES + " retries. " + failure);
            }
            Duration delay = wait.apply(attempt + 1);
            log.accept("Chunk " + (index + 1) + "/" + total + " failed (" + failure + "). Retry " + (attempt + 1) + " of " + MAX_RETRIES + " in " + delay.toSeconds() + " s.");
            try {
                Thread.sleep(delay.toMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new UploadRejectedException("The upload was interrupted.");
            }
        }
    }

    private static String shorten(String s) {
        return s.length() <= 300 ? s : s.substring(0, 300) + "...";
    }
}
