package io.codegraph.java.publish;

/** The tool version that goes into the graph meta. */
public final class ToolVersion {
    public static final String FALLBACK = "0.1.0";

    private ToolVersion() { }

    public static String get() {
        String v = ToolVersion.class.getPackage() == null ? null : ToolVersion.class.getPackage().getImplementationVersion();
        return v == null || v.isBlank() ? FALLBACK : v;
    }
}
