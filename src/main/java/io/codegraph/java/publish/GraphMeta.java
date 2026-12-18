package io.codegraph.java.publish;

/** The meta block of the graph file and of upload chunk 0. */
public record GraphMeta(String productId, String sourceId, String solution, String ref, String generatedAt,
                        String tool, String language, int nodes, int edges, int commits) { }
