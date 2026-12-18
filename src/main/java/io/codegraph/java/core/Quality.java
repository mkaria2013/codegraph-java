package io.codegraph.java.core;

import io.codegraph.java.model.GraphEdge;
import io.codegraph.java.pipeline.ExtractionContext;

/** The one-line quality report of a run. */
public final class Quality {
    private Quality() { }

    public static String line(ExtractionContext ctx) {
        long calls = 0, impl = 0;
        for (GraphEdge e : ctx.graph.edges()) {
            if (e.type().equals("calls")) calls++;
            else if (e.type().equals("implements")) impl++;
        }
        return "Quality: files " + g(ctx, "filesParsed") + " parsed, " + g(ctx, "filesFailed") + " failed; calls "
                + g(ctx, "callsResolved") + " resolved, " + g(ctx, "callsHeuristic") + " heuristic, " + g(ctx, "callsLombok") + " lombok, "
                + g(ctx, "callsExternal") + " external, " + g(ctx, "callsUnresolved") + " unresolved; local " + g(ctx, "callsLocal")
                + ", implicit " + g(ctx, "callsImplicit") + ", skipped " + g(ctx, "callsSkipped") + "; nodes " + ctx.graph.nodeCount()
                + ", calls edges " + calls + ", implements edges " + impl;
    }

    private static long g(ExtractionContext ctx, String k) { return ctx.stats.getOrDefault(k, 0L); }
}
