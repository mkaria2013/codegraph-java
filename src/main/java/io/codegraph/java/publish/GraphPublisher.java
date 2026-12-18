package io.codegraph.java.publish;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.codegraph.java.model.Graph;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntFunction;

/** Splits the graph into chunks and uploads them. Success = HTTP 2xx on every chunk and "activated":true in the last answer. */
public final class GraphPublisher {
    private GraphPublisher() { }

    /** Environment variable names. */
    public static final String SECRET_ENV = "CODEGRAPH_UPLOAD_SECRET";
    public static final String URL_ENV = "CODEGRAPH_UPLOAD_URL";

    public static String publish(GraphMeta meta, Graph graph, String url, String secret, int chunkBytes,
                                 Consumer<String> log, IntFunction<Duration> wait, HttpClient client) throws UploadRejectedException {
        String uploadId = UUID.randomUUID().toString();
        List<byte[]> bodies;
        try {
            bodies = ChunkBuilder.build(meta, graph, uploadId, chunkBytes);
        } catch (IllegalStateException e) {
            throw new UploadRejectedException(e.getMessage());
        }
        log.accept("Uploading " + bodies.size() + " chunks. Upload id " + uploadId + ".");
        ChunkUploader uploader = new ChunkUploader(client, url, secret, log, wait);
        String last = uploader.upload(bodies);
        boolean activated = false;
        try {
            JsonNode n = new ObjectMapper().readTree(last);
            activated = n != null && n.path("activated").asBoolean(false);
        } catch (Exception ignored) {
            // Handled below: the answer is not the expected JSON.
        }
        if (!activated) throw new UploadRejectedException("The server accepted all chunks but did not activate the upload. Last answer: " + (last.length() > 200 ? last.substring(0, 200) : last));
        return last;
    }
}
