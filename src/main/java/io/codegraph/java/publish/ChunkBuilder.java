package io.codegraph.java.publish;

import io.codegraph.java.model.Graph;
import io.codegraph.java.model.GraphCommit;
import io.codegraph.java.model.GraphEdge;
import io.codegraph.java.model.GraphNode;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Splits a graph into upload chunks. Port of the .NET ChunkBuilder. Each chunk body is UTF-8 JSON. */
public final class ChunkBuilder {
    public static final int PROTOCOL_VERSION = 1;
    public static final int MAX_CHUNK_BYTES = 2 * 1024 * 1024;
    public static final int MIN_CHUNK_BYTES = 16 * 1024;
    public static final int MAX_CHUNKS = 500;
    private static final int ENVELOPE_RESERVE = 4 * 1024;

    private static final class Group {
        final List<String> nodes = new ArrayList<>();
        final List<String> edges = new ArrayList<>();
        final List<String> commits = new ArrayList<>();
        long bytes;
    }

    private ChunkBuilder() { }

    public static int clamp(int chunkBytes) {
        return Math.max(MIN_CHUNK_BYTES, Math.min(MAX_CHUNK_BYTES, chunkBytes));
    }

    /** Returns the raw body of each chunk. Chunk 0 has the meta. */
    public static List<byte[]> build(GraphMeta meta, Graph graph, String uploadId, int maxBytes) {
        String metaJson = GraphWriter.json(GraphWriter.metaMap(meta));
        long budget = (long) maxBytes - ENVELOPE_RESERVE - metaJson.getBytes(StandardCharsets.UTF_8).length;
        if (budget < 1024) throw new IllegalStateException("The chunk size limit is too small.");

        List<Group> groups = new ArrayList<>();
        groups.add(new Group());
        for (GraphNode n : GraphWriter.sortedNodes(graph)) add(groups, GraphWriter.json(GraphWriter.nodeMap(n)), budget, 0);
        for (GraphEdge e : GraphWriter.sortedEdges(graph)) add(groups, GraphWriter.json(GraphWriter.edgeMap(e)), budget, 1);
        for (GraphCommit c : graph.commits) add(groups, GraphWriter.json(GraphWriter.commitMap(c)), budget, 2);

        int total = groups.size();
        if (total > MAX_CHUNKS) throw new IllegalStateException("The graph needs " + total + " chunks. The limit is " + MAX_CHUNKS + ".");
        List<byte[]> bodies = new ArrayList<>();
        for (int index = 0; index < total; index++) {
            Group g = groups.get(index);
            StringBuilder b = new StringBuilder();
            b.append("{\"protocol\":").append(PROTOCOL_VERSION);
            b.append(",\"uploadId\":").append(GraphWriter.json(uploadId));
            b.append(",\"sourceId\":").append(GraphWriter.json(meta.sourceId()));
            b.append(",\"index\":").append(index);
            b.append(",\"total\":").append(total);
            if (index == 0) b.append(",\"meta\":").append(metaJson);
            append(b, "nodes", g.nodes);
            append(b, "edges", g.edges);
            append(b, "commits", g.commits);
            b.append('}');
            byte[] bytes = b.toString().getBytes(StandardCharsets.UTF_8);
            if (bytes.length > maxBytes) throw new IllegalStateException("Chunk " + index + " is " + bytes.length + " bytes. The limit is " + maxBytes + ".");
            bodies.add(bytes);
        }
        return bodies;
    }

    private static void add(List<Group> groups, String json, long budget, int target) {
        long size = json.getBytes(StandardCharsets.UTF_8).length + 1L;
        if (size > budget) throw new IllegalStateException("One item is larger than a chunk.");
        if (groups.get(groups.size() - 1).bytes + size > budget) groups.add(new Group());
        Group g = groups.get(groups.size() - 1);
        g.bytes += size;
        (target == 0 ? g.nodes : target == 1 ? g.edges : g.commits).add(json);
    }

    private static void append(StringBuilder b, String name, List<String> items) {
        if (items.isEmpty()) return;
        b.append(",\"").append(name).append("\":[").append(String.join(",", items)).append(']');
    }
}
