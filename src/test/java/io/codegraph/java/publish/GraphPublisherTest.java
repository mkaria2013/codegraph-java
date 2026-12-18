package io.codegraph.java.publish;

import io.codegraph.java.model.Graph;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GraphPublisherTest {
    private static String run(FakeServer s, Graph g, String secret, List<String> log) throws Exception {
        return GraphPublisher.publish(TestGraphs.meta(g), g, s.url(), secret, 12 * 1024, log::add, retry -> Duration.ZERO, ChunkUploader.defaultClient());
    }

    @Test void uploadsChunksInOrderAndActivates() throws Exception {
        Graph g = TestGraphs.big(300);
        List<String> log = new ArrayList<>();
        try (FakeServer s = new FakeServer()) {
            String last = run(s, g, FakeServer.SECRET, log);
            assertTrue(last.contains("\"activated\":true"));
            assertTrue(s.receivedIndexes.size() > 3);
            for (int i = 0; i < s.receivedIndexes.size(); i++) assertEquals(i, s.receivedIndexes.get(i));
            assertTrue(s.problems.isEmpty());
            assertTrue(log.stream().anyMatch(l -> l.startsWith("Chunk 1/")));
            for (String l : log) {
                assertFalse(l.contains("127.0.0.1"));
                assertFalse(l.contains(FakeServer.SECRET));
            }
        }
    }

    @Test void retriesAfter500() throws Exception {
        Graph g = TestGraphs.big(300);
        List<String> log = new ArrayList<>();
        try (FakeServer s = new FakeServer()) {
            s.failFirstWith = 500;
            String last = run(s, g, FakeServer.SECRET, log);
            assertTrue(last.contains("\"activated\":true"));
            assertTrue(log.stream().anyMatch(l -> l.contains("Retry 1 of 3")));
            assertEquals(s.receivedIndexes.size() + 1, s.requests.get());
            for (String l : log) assertFalse(l.contains("127.0.0.1"));
        }
    }

    @Test void retriesAfter429() throws Exception {
        Graph g = TestGraphs.big(300);
        try (FakeServer s = new FakeServer()) {
            s.failFirstWith = 429;
            assertTrue(run(s, g, FakeServer.SECRET, new ArrayList<>()).contains("\"activated\":true"));
        }
    }

    @Test void wrongSecretStopsAtFirstChunkWithoutRetry() throws Exception {
        Graph g = TestGraphs.big(300);
        try (FakeServer s = new FakeServer()) {
            UploadRejectedException e = assertThrows(UploadRejectedException.class, () -> run(s, g, "another-fake-secret", new ArrayList<>()));
            assertEquals(1, s.requests.get());
            assertTrue(e.getMessage().contains("HTTP 401"));
            assertFalse(e.getMessage().contains("127.0.0.1"));
            assertFalse(e.getMessage().contains("another-fake-secret"));
        }
    }

    @Test void networkErrorGivesUpAfterThreeRetries() throws Exception {
        Graph g = TestGraphs.small();
        String url;
        try (FakeServer s = new FakeServer()) {
            url = s.url();
        }
        List<String> log = new ArrayList<>();
        UploadRejectedException e = assertThrows(UploadRejectedException.class, () -> GraphPublisher.publish(TestGraphs.meta(g), g, url,
                "x", 12 * 1024, log::add, r -> Duration.ZERO, ChunkUploader.defaultClient()));
        assertTrue(e.getMessage().contains("failed after 3 retries"));
        assertFalse(e.getMessage().contains("127.0.0.1"));
        for (String l : log) assertFalse(l.contains("127.0.0.1"));
    }

    @Test void notActivatedIsAFailure() throws Exception {
        Graph g = TestGraphs.small();
        try (FakeServer s = new FakeServer()) {
            s.neverActivate = true;
            assertThrows(UploadRejectedException.class, () -> run(s, g, FakeServer.SECRET, new ArrayList<>()));
        }
    }

    @Test void badUrlMessageHasNoUrl() {
        UploadRejectedException e = assertThrows(UploadRejectedException.class, () -> new ChunkUploader(ChunkUploader.defaultClient(), "not a url secret-path", "s", m -> { }, null));
        assertFalse(e.getMessage().contains("secret-path"));
    }

    @Test void signatureIsHmacSha256Hex() {
        assertEquals("sha256=f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8",
                ChunkUploader.sign("key".getBytes(), "The quick brown fox jumps over the lazy dog".getBytes()));
    }
}
