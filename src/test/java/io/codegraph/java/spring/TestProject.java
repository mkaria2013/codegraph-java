package io.codegraph.java.spring;

import io.codegraph.java.core.CorePass;
import io.codegraph.java.model.GraphNode;
import io.codegraph.java.pipeline.ExtractionContext;
import io.codegraph.java.pipeline.Options;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.List;

/** Writes Java text to a temp folder and runs the real CorePass. */
final class TestProject {
    final ExtractionContext ctx;

    private TestProject(ExtractionContext ctx) { this.ctx = ctx; }

    /** files: relative path -> Java source. */
    static TestProject of(Map<String, String> files) {
        try {
            Path root = Files.createTempDirectory("cgspring");
            for (var e : files.entrySet()) {
                Path p = root.resolve(e.getKey());
                Files.createDirectories(p.getParent());
                Files.writeString(p, e.getValue());
            }
            Options o = new Options();
            o.root = root;
            ExtractionContext ctx = new ExtractionContext(o);
            new CorePass().run(ctx);
            return new TestProject(ctx);
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }

    GraphNode byId(String id) {
        GraphNode n = ctx.graph.node(id);
        if (n == null) throw new AssertionError("no node " + id + " in " + ctx.graph.nodes().iterator().next().id + "...");
        return n;
    }

    List<String> http() {
        List<String> out = new ArrayList<>();
        ctx.graph.edges().stream().filter(e -> e.type().equals("http")).forEach(e -> out.add(e.from() + " -> " + e.to()));
        return out;
    }
}
