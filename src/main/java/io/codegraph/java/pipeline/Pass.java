package io.codegraph.java.pipeline;

/** One extraction step. Passes run in the order of Extractor.PASSES. A pass reads and writes ExtractionContext. */
public interface Pass {
    String name();

    void run(ExtractionContext ctx) throws Exception;
}
