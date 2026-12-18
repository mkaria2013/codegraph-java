package io.codegraph.java.publish;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.codegraph.java.git.GitPass;
import io.codegraph.java.model.Graph;
import io.codegraph.java.model.GraphCommit;
import io.codegraph.java.model.GraphEdge;
import io.codegraph.java.model.GraphNode;
import io.codegraph.java.pipeline.Options;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes the graph in the CodeGraph graph v2 shape: {meta, nodes, edges, commits}, one line, null fields kept.
 * Nodes are sorted by id and edges by (from, to, type), so the output is the same for the same input.
 */
public final class GraphWriter {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private GraphWriter() { }

    /** Builds the meta block. generatedAt is the only field that changes between runs. */
    public static GraphMeta buildMeta(Options options, Graph graph) {
        String solution = options.root.toAbsolutePath().normalize().getFileName() == null
                ? "project" : options.root.toAbsolutePath().normalize().getFileName().toString();
        String ref = options.git ? GitPass.currentRef(options.root) : null;
        return new GraphMeta(options.productId == null ? "" : options.productId, options.sourceId == null ? "" : options.sourceId,
                solution, ref == null ? "unknown" : ref, Instant.now().toString(), "codegraph-java " + ToolVersion.get(),
                "java", graph.nodeCount(), graph.edgeCount(), graph.commits.size());
    }

    public static Map<String, Object> metaMap(GraphMeta m) {
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("nodes", m.nodes());
        counts.put("edges", m.edges());
        counts.put("commits", m.commits());
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("productId", m.productId());
        o.put("sourceId", m.sourceId());
        o.put("solution", m.solution());
        o.put("ref", m.ref());
        o.put("generatedAt", m.generatedAt());
        o.put("tool", m.tool());
        o.put("language", m.language());
        o.put("counts", counts);
        return o;
    }

    public static Map<String, Object> nodeMap(GraphNode n) {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("id", n.id);
        o.put("name", n.name);
        o.put("cls", n.cls);
        o.put("ns", n.ns);
        o.put("layer", n.layer);
        o.put("kind", n.kind);
        o.put("file", n.file);
        o.put("line", n.line);
        o.put("lineEnd", n.lineEnd);
        o.put("route", n.route);
        o.put("role", n.role);
        o.put("summary", n.summary);
        o.put("hash", n.hash == null ? "" : n.hash);
        return o;
    }

    public static Map<String, Object> edgeMap(GraphEdge e) {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("from", e.from());
        o.put("to", e.to());
        o.put("type", e.type());
        return o;
    }

    public static Map<String, Object> commitMap(GraphCommit c) {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("sha", c.sha);
        o.put("author", c.author);
        o.put("date", c.date);
        o.put("message", c.message);
        o.put("issueKeys", c.issueKeys);
        o.put("files", c.files);
        o.put("methods", c.methods);
        return o;
    }

    /** Nodes in output order. */
    public static List<GraphNode> sortedNodes(Graph graph) {
        List<GraphNode> list = new ArrayList<>();
        for (GraphNode n : graph.nodes()) list.add(n);
        list.sort(Comparator.comparing((GraphNode n) -> n.id));
        return list;
    }

    /** Edges in output order. */
    public static List<GraphEdge> sortedEdges(Graph graph) {
        List<GraphEdge> list = new ArrayList<>(graph.edges());
        list.sort(Comparator.comparing(GraphEdge::from).thenComparing(GraphEdge::to).thenComparing(GraphEdge::type));
        return list;
    }

    /** The whole graph file as one JSON text. */
    public static String toJson(GraphMeta meta, Graph graph) {
        try {
            StringBuilder sb = new StringBuilder(1 << 16);
            sb.append("{\"meta\":").append(MAPPER.writeValueAsString(metaMap(meta)));
            sb.append(",\"nodes\":[");
            boolean first = true;
            for (GraphNode n : sortedNodes(graph)) {
                if (!first) sb.append(',');
                first = false;
                sb.append(MAPPER.writeValueAsString(nodeMap(n)));
            }
            sb.append("],\"edges\":[");
            first = true;
            for (GraphEdge e : sortedEdges(graph)) {
                if (!first) sb.append(',');
                first = false;
                sb.append(MAPPER.writeValueAsString(edgeMap(e)));
            }
            sb.append("],\"commits\":[");
            first = true;
            for (GraphCommit c : graph.commits) {
                if (!first) sb.append(',');
                first = false;
                sb.append(MAPPER.writeValueAsString(commitMap(c)));
            }
            sb.append("]}");
            return sb.toString();
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("The graph cannot be written as JSON.", ex);
        }
    }

    /** Writes the graph file (UTF-8, no BOM). Returns the number of bytes written. */
    public static long write(Path file, GraphMeta meta, Graph graph) throws IOException {
        Path abs = file.toAbsolutePath();
        if (abs.getParent() != null) Files.createDirectories(abs.getParent());
        byte[] bytes = toJson(meta, graph).getBytes(StandardCharsets.UTF_8);
        Files.write(abs, bytes);
        return bytes.length;
    }

    static String json(Object o) {
        try {
            return MAPPER.writeValueAsString(o);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("The value cannot be written as JSON.", ex);
        }
    }
}
