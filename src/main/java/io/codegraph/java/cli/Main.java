package io.codegraph.java.cli;

import io.codegraph.java.model.GraphNode;
import io.codegraph.java.pipeline.ExtractionContext;
import io.codegraph.java.pipeline.Extractor;
import io.codegraph.java.pipeline.Options;
import io.codegraph.java.publish.ChunkBuilder;
import io.codegraph.java.publish.ChunkUploader;
import io.codegraph.java.publish.GraphMeta;
import io.codegraph.java.publish.GraphPublisher;
import io.codegraph.java.publish.GraphWriter;
import io.codegraph.java.publish.ProjectNodes;
import io.codegraph.java.publish.ToolVersion;
import io.codegraph.java.publish.UploadRejectedException;

import java.io.Console;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Command line. Exit codes (same as the .NET tool): 0 ok, 1 extraction or upload failure, 2 bad arguments.
 * The upload secret and the upload URL are never printed.
 */
public final class Main {
    public static final int OK = 0;
    public static final int FAILED = 1;
    public static final int BAD_ARGS = 2;

    private Main() { }

    private static final String HELP = String.join(System.lineSeparator(),
            "codegraph-java " + ToolVersion.get(),
            "Usage: java -jar codegraph-java.jar <projectRoot> [options]",
            "  --out FILE         write the graph JSON file",
            "  --product ID       product id (needed with --publish)",
            "  --source ID        source id (needed with --publish)",
            "  --publish          upload the graph to the Forge app",
            "  --url-file FILE    file with the upload URL (default: %TEMP%\\cg-upload-url.txt; or env CODEGRAPH_UPLOAD_URL)",
            "  --classpath LIST   jar files, separated by ';' (better symbol resolution)",
            "  --no-git           do not read git commits",
            "  --no-tests         do not read test sources (smaller graph; test coverage is then not shown)",
            "  --max-commits N    number of commits to read (default 300)",
            "  --verbose          more output",
            "  --version          print the version",
            "  --help             print this text",
            "The upload secret comes from env CODEGRAPH_UPLOAD_SECRET, or a hidden prompt.");

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    /** Parses the arguments. Returns null and prints the reason when they are bad. */
    static Options parse(String[] args, PrintStream err) {
        Options o = new Options();
        String rootArg = null;
        try {
            for (int i = 0; i < args.length; i++) {
                String a = args[i];
                switch (a) {
                    case "--out" -> o.out = Paths.get(value(args, ++i, a));
                    case "--product" -> o.productId = value(args, ++i, a);
                    case "--source" -> o.sourceId = value(args, ++i, a);
                    case "--publish" -> o.publish = true;
                    case "--url-file" -> o.urlFile = Paths.get(value(args, ++i, a));
                    case "--classpath" -> {
                        for (String p : value(args, ++i, a).split("[;" + java.util.regex.Pattern.quote(File.pathSeparator) + "]")) {
                            if (!p.isBlank()) o.classpathJars.add(Paths.get(p.trim()));
                        }
                    }
                    case "--no-git" -> o.git = false;
                    case "--no-tests" -> o.includeTests = false;
                    case "--max-commits" -> {
                        o.maxCommits = Integer.parseInt(value(args, ++i, a));
                        if (o.maxCommits < 0) throw new IllegalArgumentException("--max-commits must not be negative.");
                    }
                    case "--verbose" -> o.verbose = true;
                    default -> {
                        if (a.startsWith("--")) throw new IllegalArgumentException("Unknown option " + a + ".");
                        if (rootArg != null) throw new IllegalArgumentException("Only one project folder is allowed.");
                        rootArg = a;
                    }
                }
            }
        } catch (NumberFormatException e) {
            err.println("--max-commits needs a number.");
            return null;
        } catch (IllegalArgumentException e) {
            err.println(e.getMessage());
            return null;
        }
        if (rootArg == null) {
            err.println("The project folder is missing. Use --help.");
            return null;
        }
        Path root = Paths.get(rootArg).toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) {
            err.println("The project folder does not exist: " + rootArg);
            return null;
        }
        o.root = root;
        if (o.publish && (isBlank(o.productId) || isBlank(o.sourceId))) {
            err.println("--publish requires --product and --source.");
            return null;
        }
        return o;
    }

    private static String value(String[] args, int i, String name) {
        if (i >= args.length) throw new IllegalArgumentException(name + " needs a value.");
        return args[i];
    }

    private static boolean isBlank(String s) { return s == null || s.isBlank(); }

    public static int run(String[] args, PrintStream out, PrintStream err) {
        for (String a : args) {
            if (a.equals("--help") || a.equals("-h")) {
                out.println(HELP);
                return OK;
            }
            if (a.equals("--version")) {
                out.println("codegraph-java " + ToolVersion.get());
                return OK;
            }
        }
        if (args.length == 0) {
            err.println(HELP);
            return BAD_ARGS;
        }
        Options o = parse(args, err);
        if (o == null) return BAD_ARGS;

        // Read the upload settings first, so that a missing secret fails before the long extraction.
        String secret = null;
        if (o.publish) {
            o.uploadUrl = readUploadUrl(o, err);
            if (o.uploadUrl == null) return BAD_ARGS;
            secret = readSecret(err);
            if (secret == null) return BAD_ARGS;
        }

        long t0 = System.nanoTime();
        ExtractionContext ctx;
        try {
            ctx = Extractor.run(o);
            ProjectNodes.add(ctx);
            ctx.graph.dropDanglingEdges();
        } catch (Throwable e) {
            err.println("Extraction failed: " + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage()));
            if (o.verbose) e.printStackTrace(err);
            return FAILED;
        }
        double seconds = (System.nanoTime() - t0) / 1e9;
        out.printf(Locale.ROOT, "Graph ready: %d nodes, %d edges, %d commits in %.1f s.%n",
                ctx.graph.nodeCount(), ctx.graph.edgeCount(), ctx.graph.commits.size(), seconds);
        int shown = Math.min(20, ctx.warnings.size());
        for (int i = 0; i < shown; i++) err.println("Warning: " + ctx.warnings.get(i));
        if (ctx.warnings.size() > shown) err.println("... " + (ctx.warnings.size() - shown) + " more warnings.");
        String quality = qualityLine(ctx);
        if (quality != null) err.println(quality);
        out.println(summary(ctx));

        if (ctx.graph.nodeCount() == 0 && o.publish) {
            err.println("The extraction found no code members. Nothing is uploaded.");
            return FAILED;
        }
        GraphMeta meta = GraphWriter.buildMeta(o, ctx.graph);
        try {
            if (o.out != null) {
                long bytes = GraphWriter.write(o.out, meta, ctx.graph);
                out.println("Wrote " + o.out.toAbsolutePath() + " (" + bytes + " bytes).");
            }
        } catch (IOException e) {
            err.println("The graph file could not be written: " + e.getClass().getSimpleName());
            return FAILED;
        }
        if (o.publish) {
            try {
                String response = GraphPublisher.publish(meta, ctx.graph, o.uploadUrl, secret, ChunkBuilder.clamp(o.chunkBytes),
                        out::println, null, ChunkUploader.defaultClient());
                out.println("Server response: " + response);
                out.printf(Locale.ROOT, "Upload finished in %.1f s.%n", (System.nanoTime() - t0) / 1e9);
            } catch (UploadRejectedException e) {
                err.println(e.getMessage());
                return FAILED;
            } catch (RuntimeException e) {
                err.println("The upload failed: " + e.getClass().getSimpleName());
                return FAILED;
            }
        }
        return OK;
    }

    /** URL from --url-file, else env CODEGRAPH_UPLOAD_URL, else %TEMP%\cg-upload-url.txt. Null (and a message) when none works. */
    private static String readUploadUrl(Options o, PrintStream err) {
        Path file = o.urlFile;
        if (file == null) {
            String env = System.getenv(GraphPublisher.URL_ENV);
            if (!isBlank(env)) return env.trim();
            String temp = System.getenv("TEMP");
            file = Paths.get(isBlank(temp) ? System.getProperty("java.io.tmpdir") : temp, "cg-upload-url.txt");
        }
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8).trim();
            if (!text.isEmpty()) return text;
        } catch (IOException e) {
            // Falls through to the message below.
        }
        err.println("The upload URL is missing. Use --url-file, or set the env var " + GraphPublisher.URL_ENV + ".");
        return null;
    }

    /** Secret from env CODEGRAPH_UPLOAD_SECRET, else a hidden prompt. Null (and a message) when none is available. */
    private static String readSecret(PrintStream err) {
        String env = System.getenv(GraphPublisher.SECRET_ENV);
        if (!isBlank(env)) return env;
        Console console = System.console();
        if (console != null) {
            char[] chars = console.readPassword("Paste the upload secret (input is hidden): ");
            if (chars != null && chars.length > 0) {
                String s = new String(chars);
                java.util.Arrays.fill(chars, ' ');
                return s;
            }
        }
        err.println("The upload secret is missing. Set the env var " + GraphPublisher.SECRET_ENV + ".");
        return null;
    }

    /** One line with the numbers a reader checks first (same idea as the .NET Quality line). */
    static String summary(ExtractionContext ctx) {
        int routes = 0, tables = 0, procedures = 0, projects = 0;
        for (GraphNode n : ctx.graph.nodes()) {
            if (n.route != null && !n.route.isEmpty()) routes++;
            if ("Table".equals(n.layer)) tables++;
            if ("Procedure".equals(n.kind)) procedures++;
            if ("Project".equals(n.kind)) projects++;
        }
        long executes = 0, reads = 0, writes = 0;
        for (var e : ctx.graph.edges()) {
            switch (e.type()) {
                case "executes" -> executes++;
                case "reads" -> reads++;
                case "writes" -> writes++;
                default -> { }
            }
        }
        return "Summary: " + projects + " projects, " + routes + " routes, " + tables + " tables, " + procedures + " procedures, "
                + executes + " executes edges, " + reads + " reads edges, " + writes + " writes edges.";
    }

    /**
     * The Quality line of the core pass, found by reflection (the class may not exist). It tries a public static method
     * that takes an ExtractionContext and returns a String. Returns null when there is none.
     */
    static String qualityLine(ExtractionContext ctx) {
        try {
            Class<?> c = Class.forName("io.codegraph.java.core.Quality");
            for (String name : new String[] {"line", "summary", "format", "toLine", "render"}) {
                try {
                    Object r = c.getMethod(name, ExtractionContext.class).invoke(null, ctx);
                    if (r instanceof String s) return s;
                } catch (NoSuchMethodException ignored) {
                    // Try the next name.
                }
            }
            for (var m : c.getMethods()) {
                if (java.lang.reflect.Modifier.isStatic(m.getModifiers()) && m.getReturnType() == String.class
                        && m.getParameterCount() == 1 && m.getParameterTypes()[0] == ExtractionContext.class) {
                    return (String) m.invoke(null, ctx);
                }
            }
        } catch (ClassNotFoundException e) {
            return null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
        return null;
    }
}
