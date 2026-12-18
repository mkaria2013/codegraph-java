package io.codegraph.java.core;

import io.codegraph.java.model.GraphEdge;
import io.codegraph.java.pipeline.ExtractionContext;
import io.codegraph.java.pipeline.Options;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Helper: writes Java sources to a temp folder and runs CorePass. */
abstract class CoreTestBase {
    static ExtractionContext run(Map<String, String> files) throws Exception {
        Path root = Files.createTempDirectory("cgcore");
        for (var e : files.entrySet()) {
            Path p = root.resolve(e.getKey());
            Files.createDirectories(p.getParent());
            Files.writeString(p, e.getValue());
        }
        Options o = new Options();
        o.root = root;
        ExtractionContext ctx = new ExtractionContext(o);
        new CorePass().run(ctx);
        return ctx;
    }

    static ExtractionContext run(String path, String src) throws Exception { return run(Map.of(path, src)); }

    static boolean edge(ExtractionContext c, String type, String from, String to) {
        return c.graph.edges().contains(new GraphEdge(from, to, type));
    }

    static long edgesOf(ExtractionContext c, String type, String from) {
        return c.graph.edges().stream().filter(e -> e.type().equals(type) && e.from().equals(from)).count();
    }

    static void dump(ExtractionContext c) throws IOException {
        c.graph.nodes().forEach(n -> System.out.println("N " + n.id));
        c.graph.edges().forEach(e -> System.out.println("E " + e));
    }
}
