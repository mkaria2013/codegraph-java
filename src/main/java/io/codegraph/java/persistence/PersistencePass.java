package io.codegraph.java.persistence;

import io.codegraph.java.pipeline.ExtractionContext;
import io.codegraph.java.pipeline.Pass;

/**
 * Adds Table and Procedure nodes and the edges reads, writes, executes, references and joins.
 * Works on annotations and type names by name, because the JPA and Spring jars are not on the class path.
 * Runs after CorePass and SpringPass. See DESIGN.md sections 4 and 7.
 */
public final class PersistencePass implements Pass {
    @Override public String name() { return "persistence"; }

    @Override public void run(ExtractionContext ctx) throws Exception {
        // SQL text can be very long (sample data scripts of several megabytes). The pass runs in a thread
        // with a large stack, and a stack overflow in a text pattern stops only this pass, not the extraction.
        Throwable[] failure = new Throwable[1];
        Thread t = new Thread(null, () -> {
            try {
                new PersistenceWorker(ctx).execute();
            } catch (Throwable e) {
                failure[0] = e;
            }
        }, "persistence-pass", 256L * 1024 * 1024);
        t.start();
        t.join();
        if (failure[0] instanceof StackOverflowError) {
            ctx.count("persistenceStackOverflow", 1);
            ctx.warn("persistence pass stopped: a SQL text was too deep for the pattern matcher; database facts can be incomplete");
        } else if (failure[0] instanceof Exception e) {
            throw e;
        } else if (failure[0] instanceof Error e) {
            throw e;
        }
    }
}
