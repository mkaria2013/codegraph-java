package io.codegraph.java.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The graph in memory. Insertion order is kept, so the output is stable. */
public final class Graph {
    public static final List<String> EDGE_TYPES = List.of("calls", "implements", "http", "route", "renders", "contains", "references", "executes", "reads", "writes", "joins");
    public static final List<String> LAYERS = List.of("Script", "Route", "View", "Page", "Controller", "Api", "Service", "Manager", "Repository", "Procedure", "Table", "Model", "Other", "Test");

    private final Map<String, GraphNode> nodes = new LinkedHashMap<>();
    private final Set<GraphEdge> edges = new LinkedHashSet<>();
    public final List<GraphCommit> commits = new ArrayList<>();

    /** Adds a node. If the id exists, the first node stays and is returned. */
    public GraphNode addNode(GraphNode n) {
        GraphNode old = nodes.putIfAbsent(n.id, n);
        return old != null ? old : n;
    }

    public GraphNode node(String id) { return nodes.get(id); }

    public boolean hasNode(String id) { return nodes.containsKey(id); }

    /** Adds an edge once. Returns false for a duplicate, a self edge, or an unknown type. */
    public boolean addEdge(String from, String to, String type) {
        if (from == null || to == null || from.equals(to) || !EDGE_TYPES.contains(type)) return false;
        return edges.add(new GraphEdge(from, to, type));
    }

    public Iterable<GraphNode> nodes() { return nodes.values(); }

    public Set<GraphEdge> edges() { return edges; }

    public int nodeCount() { return nodes.size(); }

    public int edgeCount() { return edges.size(); }

    /** Removes edges that point to or from a node that does not exist. Returns the number removed. */
    public int dropDanglingEdges() {
        int before = edges.size();
        edges.removeIf(e -> !nodes.containsKey(e.from()) || !nodes.containsKey(e.to()));
        return before - edges.size();
    }
}
