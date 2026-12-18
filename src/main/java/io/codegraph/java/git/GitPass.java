package io.codegraph.java.git;

import io.codegraph.java.model.Graph;
import io.codegraph.java.model.GraphCommit;
import io.codegraph.java.model.GraphNode;
import io.codegraph.java.pipeline.ExtractionContext;
import io.codegraph.java.pipeline.Pass;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the last commits with the git program. Port of the .NET GitHistory.
 * No git, or no repository: no commits and one warning. The pass never fails the run.
 */
public final class GitPass implements Pass {
    public static final int MAX_MESSAGE_LENGTH = 200;
    public static final int MAX_FILES_PER_COMMIT = 500;
    public static final int MAX_METHODS_PER_COMMIT = 500;
    private static final long LOG_TIMEOUT_SECONDS = 180;
    private static final long SINGLE_TIMEOUT_SECONDS = 30;

    private static final Pattern ISSUE_KEY = Pattern.compile("\\b[A-Z][A-Z0-9_]+-\\d+\\b");
    private static final Pattern DIFF_HEADER = Pattern.compile("^diff --git a/(.+?) b/(.+)$");
    private static final Pattern HUNK_HEADER = Pattern.compile("^@@ -\\d+(?:,\\d+)? \\+(\\d+)(?:,(\\d+))? @@");
    /** Kinds that hold other members. A hunk in a type does not mean the type "changed". Table and Procedure are not code members. */
    private static final Set<String> SKIP_KINDS = Set.of("Type", "Enum", "Delegate", "Project", "Table", "Procedure");

    /** One member that can overlap a hunk. */
    record Span(String id, int start, int end) { }

    @Override public String name() { return "git"; }

    @Override public void run(ExtractionContext ctx) {
        if (!ctx.options.git || ctx.options.maxCommits <= 0) return;
        try {
            List<GraphCommit> commits = readCommits(ctx.options.root, ctx.options.maxCommits, ctx.graph, ctx::warn);
            ctx.graph.commits.addAll(commits);
        } catch (RuntimeException e) {
            ctx.warn("Git history was not read: " + e.getClass().getSimpleName());
        }
    }

    /** Returns the commits, newest first. Empty when git is missing or the folder is not a repository. */
    public static List<GraphCommit> readCommits(Path root, int maxCommits, Graph graph, Consumer<String> warn) {
        String inside = runSingle(root, "rev-parse", "--is-inside-work-tree");
        if (inside == null || !inside.trim().equals("true")) {
            warn.accept("Git history was not read: the folder is not a git repository, or git is not available.");
            return List.of();
        }
        String prefix = String.valueOf(runSingle(root, "rev-parse", "--show-prefix")).trim().replace('\\', '/');
        if (prefix.equals("null")) prefix = "";
        Map<String, List<Span>> spans = buildSpans(graph, prefix);
        List<GraphCommit> commits = new ArrayList<>();
        List<String> cmd = List.of("git", "-c", "core.quotepath=false", "log", "-n", Integer.toString(maxCommits),
                "--no-merges", "--no-color", "--no-ext-diff", "--no-textconv", "-M", "-p", "--unified=0",
                "--format=%x1e%H%x1f%an%x1f%aI%x1f%s%x1f%b%x1d");
        Process process;
        try {
            process = start(root, cmd);
        } catch (IOException e) {
            warn.accept("Git history was not read: git could not be started.");
            return List.of();
        }
        Thread watchdog = new Thread(() -> {
            try {
                if (!process.waitFor(LOG_TIMEOUT_SECONDS, TimeUnit.SECONDS)) process.destroyForcibly();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
        watchdog.setDaemon(true);
        watchdog.start();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            Builder current = null;
            StringBuilder header = null;
            String line;
            while ((line = reader.readLine()) != null) {
                if (header != null) {
                    header.append('\n').append(line);
                    if (line.indexOf('\u001d') >= 0) {
                        current = Builder.fromHeader(header.toString());
                        header = null;
                    }
                    continue;
                }
                int marker = line.indexOf('\u001e');
                if (marker >= 0) {
                    if (current != null) {
                        commits.add(current.build(prefix, spans));
                        current = null;
                    }
                    header = new StringBuilder(line.substring(marker + 1));
                    if (line.indexOf('\u001d') >= 0) {
                        current = Builder.fromHeader(header.toString());
                        header = null;
                    }
                    continue;
                }
                if (current == null) continue;
                Matcher d = DIFF_HEADER.matcher(line);
                if (d.find()) {
                    current.startFile(d.group(2));
                    continue;
                }
                Matcher h = HUNK_HEADER.matcher(line);
                if (h.find()) {
                    int first = Integer.parseInt(h.group(1));
                    int count = h.group(2) != null ? Integer.parseInt(h.group(2)) : 1;
                    current.addHunk(first, count == 0 ? first : first + count - 1);
                }
            }
            if (current != null) commits.add(current.build(prefix, spans));
            process.waitFor(5, TimeUnit.SECONDS);
        } catch (IOException e) {
            warn.accept("Git history was read in part: " + e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            process.destroyForcibly();
        }
        return commits;
    }

    /** Branch name, or the commit sha when HEAD is detached. Null without git or without a commit. */
    public static String currentRef(Path root) {
        String branch = runSingle(root, "rev-parse", "--abbrev-ref", "HEAD");
        if (branch != null && !branch.isBlank() && !branch.trim().equals("HEAD")) return branch.trim();
        String sha = runSingle(root, "rev-parse", "HEAD");
        return sha == null || sha.isBlank() ? null : sha.trim();
    }

    public static List<String> findIssueKeys(String text) {
        Set<String> keys = new LinkedHashSet<>();
        Matcher m = ISSUE_KEY.matcher(text);
        while (m.find()) keys.add(m.group());
        return new ArrayList<>(keys);
    }

    static Map<String, List<Span>> buildSpans(Graph graph, String prefix) {
        Map<String, List<Span>> spans = new HashMap<>();
        for (GraphNode n : graph.nodes()) {
            if (n.file == null || n.file.isEmpty() || n.line == null || n.lineEnd == null || SKIP_KINDS.contains(n.kind)) continue;
            spans.computeIfAbsent((prefix + n.file).toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(new Span(n.id, n.line, n.lineEnd));
        }
        return spans;
    }

    static List<String> overlapping(List<Span> members, List<int[]> hunks) {
        List<String> ids = new ArrayList<>();
        for (Span m : members) {
            for (int[] h : hunks) {
                if (h[0] <= m.end() && h[1] >= m.start()) {
                    ids.add(m.id());
                    break;
                }
            }
        }
        return ids;
    }

    private static Process start(Path dir, List<String> cmd) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(dir.toFile());
        pb.redirectError(ProcessBuilder.Redirect.DISCARD);
        pb.environment().put("GIT_TERMINAL_PROMPT", "0");
        pb.environment().put("GIT_OPTIONAL_LOCKS", "0");
        return pb.start();
    }

    private static String runSingle(Path dir, String... args) {
        List<String> cmd = new ArrayList<>();
        cmd.add("git");
        cmd.addAll(List.of(args));
        Process p = null;
        try {
            p = start(dir, cmd);
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!p.waitFor(SINGLE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return null;
            }
            return p.exitValue() == 0 ? out : null;
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            if (p != null) p.destroyForcibly();
        }
    }

    private static final class Builder {
        final String sha, author, date, subject, body;
        final Map<String, List<int[]>> hunksByFile = new LinkedHashMap<>();
        final List<String> files = new ArrayList<>();
        String currentFile;

        Builder(String sha, String author, String date, String subject, String body) {
            this.sha = sha; this.author = author; this.date = date; this.subject = subject; this.body = body;
        }

        static Builder fromHeader(String text) {
            int end = text.indexOf('\u001d');
            String[] p = (end >= 0 ? text.substring(0, end) : text).split("\u001f", -1);
            return new Builder(part(p, 0).trim(), part(p, 1).trim(), part(p, 2).trim(), part(p, 3).trim(), part(p, 4));
        }

        private static String part(String[] p, int i) { return i < p.length ? p[i] : ""; }

        void startFile(String path) {
            currentFile = path;
            if (!hunksByFile.containsKey(path)) {
                hunksByFile.put(path, new ArrayList<>());
                files.add(path);
            }
        }

        void addHunk(int start, int end) {
            if (currentFile != null) hunksByFile.get(currentFile).add(new int[] {start, end});
        }

        GraphCommit build(String prefix, Map<String, List<Span>> spans) {
            GraphCommit c = new GraphCommit();
            c.sha = sha;
            c.author = author;
            c.date = date;
            c.message = subject.length() <= MAX_MESSAGE_LENGTH ? subject : subject.substring(0, MAX_MESSAGE_LENGTH);
            c.issueKeys = findIssueKeys(subject + "\n" + body);
            Set<String> methods = new LinkedHashSet<>();
            for (String file : files) {
                List<Span> members = spans.get(file.toLowerCase(Locale.ROOT));
                List<int[]> hunks = hunksByFile.get(file);
                if (members != null && !hunks.isEmpty()) methods.addAll(overlapping(members, hunks));
            }
            Set<String> rel = new LinkedHashSet<>();
            for (String f : files) {
                String r = !prefix.isEmpty() && f.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT)) ? f.substring(prefix.length()) : f;
                rel.add(r);
                if (rel.size() >= MAX_FILES_PER_COMMIT) break;
            }
            c.files = new ArrayList<>(rel);
            List<String> m = new ArrayList<>(methods);
            c.methods = m.size() > MAX_METHODS_PER_COMMIT ? new ArrayList<>(m.subList(0, MAX_METHODS_PER_COMMIT)) : m;
            return c;
        }
    }
}
