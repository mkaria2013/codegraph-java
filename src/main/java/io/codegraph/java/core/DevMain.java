package io.codegraph.java.core;

import io.codegraph.java.model.GraphEdge;
import io.codegraph.java.pipeline.ExtractionContext;
import io.codegraph.java.pipeline.Options;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Developer tool: run CorePass only. Usage: DevMain ROOT [DUMPFILE]. */
public final class DevMain {
    private DevMain() { }

    public static void main(String[] args) throws Exception {
        Options o = new Options();
        o.root = Path.of(args[0]);
        ExtractionContext ctx = new ExtractionContext(o);
        long t0 = System.nanoTime();
        new CorePass().run(ctx);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.err.println(Quality.line(ctx));
        System.err.println("time " + ms + " ms; " + ctx.stats);
        System.err.println("external calls " + ctx.externalCalls.size() + "; warnings " + ctx.warnings.size());
        if (args.length > 1) {
            List<String> lines = new ArrayList<>();
            ctx.graph.nodes().forEach(n -> lines.add("N\t" + n.kind + "\t" + n.id + "\t" + n.file + ":" + n.line + "-" + n.lineEnd));
            for (GraphEdge e : ctx.graph.edges()) lines.add("E\t" + e.type() + "\t" + e.from() + "\t" + e.to());
            Files.write(Path.of(args[1]), lines);
        }
    }
}
