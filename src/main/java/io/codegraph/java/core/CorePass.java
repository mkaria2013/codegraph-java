package io.codegraph.java.core;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import io.codegraph.java.pipeline.ExtractionContext;
import io.codegraph.java.pipeline.Pass;
import io.codegraph.java.pipeline.SourceUnit;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/** Scans and parses the Java sources. Builds nodes, contains, calls and implements edges. */
public final class CorePass implements Pass {
    @Override public String name() { return "core"; }

    private record Parsed(SourceScanner.Found file, CompilationUnit cu, String text, String error) { }

    @Override public void run(ExtractionContext ctx) throws Exception {
        long t0 = System.nanoTime();
        Path root = ctx.options.root.toAbsolutePath().normalize();
        List<SourceScanner.Found> files = SourceScanner.scan(root, ctx.options.includeTests);
        ctx.count("filesScanned", files.size());
        int threads = threads();
        ExecutorService pool = Executors.newFixedThreadPool(threads, factory());
        try {
            // 1. Parse in parallel. Each thread has its own parser.
            ThreadLocal<JavaParser> parser = ThreadLocal.withInitial(() -> {
                ParserConfiguration cfg = new ParserConfiguration();
                cfg.setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
                cfg.setStoreTokens(true);
                return new JavaParser(cfg);
            });
            List<Future<Parsed>> pf = new ArrayList<>();
            for (SourceScanner.Found f : files) pf.add(pool.submit((Callable<Parsed>) () -> parse(parser.get(), f)));
            List<SourceUnit> units = new ArrayList<>();
            Indexer idx = new Indexer(ctx);
            List<Parsed> ok = new ArrayList<>();
            for (Future<Parsed> fu : pf) {
                Parsed p = fu.get();
                if (p.cu() == null) {
                    ctx.count("filesFailed", 1);
                    ctx.warn("Cannot parse " + p.file().rel() + ": " + p.error());
                } else {
                    ctx.count("filesParsed", 1);
                    ok.add(p);
                }
            }
            long t1 = System.nanoTime();
            // 2. Index on one thread.
            for (Parsed p : ok) {
                SourceUnit u = new SourceUnit(p.file().rel(), p.cu(), p.file().test());
                ctx.units.add(u);
                units.add(u);
                idx.registerTypes(u, p.text());
            }
            idx.resolveSupers();
            idx.indexMembers();
            long t2 = System.nanoTime();
            // 3. Resolve calls in parallel. Each thread has its own symbol solver. Results merge in file order.
            boolean debug = System.getProperty("codegraph.core.debug") != null;
            ThreadLocal<CallResolver> resolver = ThreadLocal.withInitial(() -> new CallResolver(idx, ctx.options.classpathJars, debug));
            List<Future<CallResolver.Result>> rf = new ArrayList<>();
            for (SourceUnit u : units) rf.add(pool.submit((Callable<CallResolver.Result>) () -> resolver.get().process(u)));
            List<String> debugLines = new ArrayList<>();
            CallResolver.Cat[] cats = CallResolver.Cat.values();
            long[] total = new long[cats.length];
            for (int i = 0; i < rf.size(); i++) {
                CallResolver.Result r = rf.get(i).get();
                for (String[] e : r.edges) ctx.graph.addEdge(e[0], e[1], "calls");
                ctx.externalCalls.addAll(r.external);
                for (int k = 0; k < total.length; k++) total[k] += r.counts[k];
                for (String d : r.debug) debugLines.add(units.get(i).relPath() + "\t" + d);
            }
            ctx.count("callsResolved", total[CallResolver.Cat.RESOLVED.ordinal()]);
            ctx.count("callsHeuristic", total[CallResolver.Cat.HEURISTIC.ordinal()]);
            ctx.count("callsLombok", total[CallResolver.Cat.LOMBOK.ordinal()]);
            ctx.count("callsExternal", total[CallResolver.Cat.EXTERNAL.ordinal()]);
            ctx.count("callsUnresolved", total[CallResolver.Cat.UNRESOLVED.ordinal()]);
            ctx.count("callsLocal", total[CallResolver.Cat.LOCAL.ordinal()]);
            ctx.count("callsImplicit", total[CallResolver.Cat.IMPLICIT.ordinal()]);
            ctx.count("callsSkipped", total[CallResolver.Cat.SKIPPED.ordinal()]);
            long t3 = System.nanoTime();
            // 4. implements edges.
            ImplementsLinker.link(ctx.graph, idx.byFqn);
            long t4 = System.nanoTime();
            ctx.count("coreParseMs", (t1 - t0) / 1_000_000);
            ctx.count("coreIndexMs", (t2 - t1) / 1_000_000);
            ctx.count("coreCallsMs", (t3 - t2) / 1_000_000);
            ctx.count("coreImplementsMs", (t4 - t3) / 1_000_000);
            String dbgFile = System.getProperty("codegraph.core.debug");
            if (dbgFile != null) Files.write(Path.of(dbgFile), debugLines, StandardCharsets.UTF_8);
        } finally {
            pool.shutdownNow();
        }
    }

    private static final java.util.regex.Pattern UNNAMED = java.util.regex.Pattern.compile("(?<![\\w$])_(?![\\w$])");

    /**
     * True when the tree can be used. The parser's validator reports "var" inside a record pattern
     * ({@code case Point(var x, var y)}) as an error, but that is correct Java 21 and the tree is complete.
     * A file with only this report is accepted.
     */
    private static boolean usable(ParseResult<CompilationUnit> r) {
        if (r.getResult().isEmpty()) return false;
        if (r.isSuccessful()) return true;
        if (r.getProblems().isEmpty()) return false;
        for (com.github.javaparser.Problem p : r.getProblems()) {
            if (!p.getMessage().startsWith("\"var\" is not allowed here")) return false;
        }
        return true;
    }

    private static Parsed parse(JavaParser parser, SourceScanner.Found f) {
        try {
            String text = new String(Files.readAllBytes(f.path()), StandardCharsets.UTF_8);
            ParseResult<CompilationUnit> r = parser.parse(text);
            if (usable(r)) return new Parsed(f, r.getResult().get(), text, null);
            // Java 22 permits "_" as an unnamed variable or lambda parameter. This parser does not read it.
            // Retry with "$" in its place: one character for one character, so lines and columns do not change.
            if (UNNAMED.matcher(text).find()) {
                ParseResult<CompilationUnit> r2 = parser.parse(UNNAMED.matcher(text).replaceAll("\\$"));
                if (usable(r2)) return new Parsed(f, r2.getResult().get(), text, null);
            }
            String where = r.getProblems().isEmpty() ? "" : r.getProblems().get(0).getLocation().flatMap(l -> l.getBegin().getRange()).map(x -> " at line " + x.begin.line).orElse("");
            return new Parsed(f, null, null, "syntax error" + where);
        } catch (Throwable e) {
            return new Parsed(f, null, null, e.getClass().getSimpleName());
        }
    }

    private static int threads() {
        String p = System.getProperty("codegraph.threads");
        if (p != null) try { return Math.max(1, Integer.parseInt(p)); } catch (NumberFormatException e) { /* use default */ }
        return Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors()));
    }

    private static java.util.concurrent.ThreadFactory factory() {
        AtomicInteger n = new AtomicInteger();
        return r -> {
            Thread t = new Thread(null, r, "core-" + n.incrementAndGet(), 256L * 1024 * 1024);
            t.setDaemon(true);
            return t;
        };
    }
}
