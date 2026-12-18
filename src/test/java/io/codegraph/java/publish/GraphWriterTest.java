package io.codegraph.java.publish;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.codegraph.java.model.Graph;
import io.codegraph.java.model.GraphNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GraphWriterTest {
    @Test void shapeAndFieldOrder() throws Exception {
        Graph g = TestGraphs.small();
        String json = GraphWriter.toJson(TestGraphs.meta(g), g);
        JsonNode root = new ObjectMapper().readTree(json);
        List<String> top = new ArrayList<>();
        root.fieldNames().forEachRemaining(top::add);
        assertEquals(List.of("meta", "nodes", "edges", "commits"), top);
        List<String> meta = new ArrayList<>();
        root.get("meta").fieldNames().forEachRemaining(meta::add);
        assertEquals(List.of("productId", "sourceId", "solution", "ref", "generatedAt", "tool", "language", "counts"), meta);
        assertEquals("java", root.get("meta").get("language").asText());
        assertEquals(3, root.get("meta").get("counts").get("nodes").asInt());
        List<String> node = new ArrayList<>();
        root.get("nodes").get(0).fieldNames().forEachRemaining(node::add);
        assertEquals(List.of("id", "name", "cls", "ns", "layer", "kind", "file", "line", "lineEnd", "route", "role", "summary", "hash"), node);
        assertTrue(root.get("nodes").get(0).get("route").isNull());
        assertTrue(json.contains("\"route\":null"));
        assertFalse(json.contains("\n"));
    }

    @Test void sameInputSameOutputAndSorted() {
        Graph a = TestGraphs.small();
        Graph b = new Graph();
        List<GraphNode> nodes = new ArrayList<>();
        a.nodes().forEach(nodes::add);
        java.util.Collections.reverse(nodes);
        nodes.forEach(b::addNode);
        a.edges().forEach(e -> b.addEdge(e.from(), e.to(), e.type()));
        b.commits.addAll(a.commits);
        assertEquals(GraphWriter.toJson(TestGraphs.meta(a), a), GraphWriter.toJson(TestGraphs.meta(b), b));
    }

    @Test void emptyGraphIsValid() {
        Graph g = new Graph();
        String json = GraphWriter.toJson(TestGraphs.meta(g), g);
        assertTrue(json.contains("\"nodes\":[],\"edges\":[],\"commits\":[]"));
    }

    @Test void everyChunkPassesServerValidation() throws Exception {
        Graph g = TestGraphs.big(300);
        g.commits.addAll(TestGraphs.small().commits);
        List<byte[]> chunks = ChunkBuilder.build(TestGraphs.meta(g), g, "upload-0001-abcd", 12 * 1024);
        assertTrue(chunks.size() > 3);
        int nodes = 0, edges = 0, commits = 0;
        ObjectMapper m = new ObjectMapper();
        for (int i = 0; i < chunks.size(); i++) {
            assertNull(ChunkValidator.validate(chunks.get(i)), "chunk " + i);
            assertTrue(chunks.get(i).length <= 12 * 1024);
            JsonNode c = m.readTree(chunks.get(i));
            assertEquals(i, c.get("index").asInt());
            assertEquals(i == 0, c.has("meta"));
            nodes += c.path("nodes").size();
            edges += c.path("edges").size();
            commits += c.path("commits").size();
        }
        assertEquals(300, nodes);
        assertEquals(299, edges);
        assertEquals(1, commits);
    }

    @Test void validatorRejectsBadChunks() throws Exception {
        ObjectMapper m = new ObjectMapper();
        assertNotNull(ChunkValidator.validate(m.readTree("{\"protocol\":2}")));
        assertNotNull(ChunkValidator.validate(m.readTree("{\"protocol\":1,\"uploadId\":\"short\"}")));
        assertNotNull(ChunkValidator.validate(m.readTree("{\"protocol\":1,\"uploadId\":\"abcdefgh12\",\"sourceId\":\"s\",\"total\":1,\"index\":0}")));
        assertNotNull(ChunkValidator.validate(m.readTree("{\"protocol\":1,\"uploadId\":\"abcdefgh12\",\"sourceId\":\"s\",\"total\":1,\"index\":0,\"meta\":{\"productId\":\"p\"},\"edges\":[{\"from\":\"a\",\"to\":\"b\",\"type\":\"bad\"}]}")));
        assertNull(ChunkValidator.validate(m.readTree("{\"protocol\":1,\"uploadId\":\"abcdefgh12\",\"sourceId\":\"s\",\"total\":1,\"index\":0,\"meta\":{\"productId\":\"p\"}}")));
    }

    @Test void writeFile(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        Graph g = TestGraphs.small();
        long n = GraphWriter.write(dir.resolve("x/out.json"), TestGraphs.meta(g), g);
        assertEquals(n, java.nio.file.Files.size(dir.resolve("x/out.json")));
    }
}
