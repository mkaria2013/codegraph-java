package io.codegraph.java.model;

/** One code member. JSON names are the CodeGraph graph v2 contract. Do not rename fields. */
public final class GraphNode {
    public String id;
    public String name;
    public String cls;
    public String ns;
    public String layer = "Other";
    public String kind;
    public String file;
    public Integer line;
    public Integer lineEnd;
    public String route;
    public String role;
    public String summary;
    public String hash = "";

    public GraphNode() { }

    public GraphNode(String id, String name, String cls, String ns, String layer, String kind, String file, Integer line, Integer lineEnd) {
        this.id = id; this.name = name; this.cls = cls; this.ns = ns; this.layer = layer; this.kind = kind;
        this.file = file; this.line = line; this.lineEnd = lineEnd;
    }
}
