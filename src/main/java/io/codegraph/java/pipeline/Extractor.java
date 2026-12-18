package io.codegraph.java.pipeline;

import io.codegraph.java.core.CorePass;
import io.codegraph.java.git.GitPass;
import io.codegraph.java.persistence.PersistencePass;
import io.codegraph.java.spring.SpringPass;

import java.util.List;

/** Runs the passes in order. */
public final class Extractor {
    public static final List<Pass> PASSES = List.of(new CorePass(), new SpringPass(), new PersistencePass(), new GitPass());

    private Extractor() { }

    public static ExtractionContext run(Options options) throws Exception {
        ExtractionContext ctx = new ExtractionContext(options);
        for (Pass p : PASSES) {
            long t0 = System.nanoTime();
            p.run(ctx);
            if (options.verbose) System.err.printf("pass %s: %d ms%n", p.name(), (System.nanoTime() - t0) / 1_000_000);
        }
        int dropped = ctx.graph.dropDanglingEdges();
        if (dropped > 0) ctx.count("edgesDropped", dropped);
        return ctx;
    }
}
