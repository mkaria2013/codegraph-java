package io.codegraph.java.model;

/** One edge. type is one of Graph.EDGE_TYPES. */
public record GraphEdge(String from, String to, String type) { }
