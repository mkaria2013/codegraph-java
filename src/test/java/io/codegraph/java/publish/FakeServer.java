package io.codegraph.java.publish;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** A local fake of the Forge upload web trigger. It checks the signature and the chunk rules. */
final class FakeServer implements AutoCloseable {
    static final String SECRET = "fake-test-secret-not-real";
    private final HttpServer server;
    final List<Integer> receivedIndexes = Collections.synchronizedList(new ArrayList<>());
    final List<String> problems = Collections.synchronizedList(new ArrayList<>());
    final AtomicInteger requests = new AtomicInteger();
    volatile int failFirstWith = 0;     // status for the first request of chunk 1, then success
    volatile boolean neverActivate = false;
    private boolean failedOnce = false;

    FakeServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/hook", ex -> {
            byte[] body = ex.getRequestBody().readAllBytes();
            requests.incrementAndGet();
            int status = 200;
            String answer = "{\"ok\":true,\"activated\":false}";
            String sig = ex.getRequestHeaders().getFirst(ChunkUploader.SIGNATURE_HEADER);
            if (!ChunkUploader.sign(SECRET.getBytes(StandardCharsets.UTF_8), body).equals(sig)) {
                status = 401;
                answer = "{\"ok\":false,\"error\":\"unauthorized\"}";
            } else if (!"application/json".equals(ex.getRequestHeaders().getFirst("Content-Type"))) {
                status = 400;
                answer = "{\"ok\":false,\"error\":\"content type\"}";
            } else {
                String problem = ChunkValidator.validate(body);
                if (problem != null) {
                    problems.add(problem);
                    status = 400;
                    answer = "{\"ok\":false,\"error\":\"invalid-chunk\"}";
                } else {
                    try {
                        JsonNode c = new ObjectMapper().readTree(body);
                        int index = c.get("index").asInt();
                        if (failFirstWith != 0 && index == 1 && !failedOnce) {
                            failedOnce = true;
                            status = failFirstWith;
                            answer = "{\"ok\":false,\"error\":\"server-error\"}";
                        } else {
                            receivedIndexes.add(index);
                            boolean last = index == c.get("total").asInt() - 1;
                            answer = "{\"ok\":true,\"activated\":" + (last && !neverActivate) + "}";
                        }
                    } catch (Exception e) {
                        status = 500;
                    }
                }
            }
            byte[] out = answer.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
    }

    String url() { return "http://127.0.0.1:" + server.getAddress().getPort() + "/hook"; }

    @Override public void close() { server.stop(0); }
}
