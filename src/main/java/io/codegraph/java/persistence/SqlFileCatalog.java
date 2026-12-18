package io.codegraph.java.persistence;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tables, procedures, functions, views and foreign keys found in .sql files (schema.sql, Flyway, Liquibase SQL change sets).
 * Best effort, regex based. Same rules as the .NET SqlCatalog. Dynamic SQL is not read.
 */
public final class SqlFileCatalog {
    /** One stored procedure. Name has a schema only when the script gives one. */
    public record Proc(String name, String file, int line, Set<String> reads, Set<String> writes, Set<String> calls) { }

    /** One table of a CREATE TABLE statement. */
    public record Table(String name, String file, int line) { }

    /** A foreign key from table "from" to table "to". */
    public record ForeignKey(String from, String to) { }

    private static final int FLAGS = Pattern.CASE_INSENSITIVE;
    private static final String NAME_PART = "(?:\\[[^\\]\\r\\n]+\\]|\"[^\"\\r\\n]+\"|`[^`\\r\\n]+`|[A-Za-z_#@][\\w$#@]*)";
    private static final String FULL_NAME = "(?>" + NAME_PART + "(?:\\s*\\.\\s*" + NAME_PART + "){0,2})";
    private static final Pattern CREATE_PROC = Pattern.compile("\\bCREATE\\s+(?:OR\\s+(?:ALTER|REPLACE)\\s+)?(?:DEFINER\\s*=\\s*\\S+\\s+)?PROC(?:EDURE)?\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?(?<name>" + FULL_NAME + ")", FLAGS);
    private static final Pattern CREATE_VIEW = Pattern.compile("\\bCREATE\\s+(?:OR\\s+(?:ALTER|REPLACE)\\s+)?(?:(?:MATERIALIZED|TEMP|TEMPORARY|RECURSIVE)\\s+)*VIEW\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?(?<name>" + FULL_NAME + ")", FLAGS);
    private static final Pattern CREATE_FUNCTION = Pattern.compile("\\bCREATE\\s+(?:OR\\s+(?:ALTER|REPLACE)\\s+)?(?:DEFINER\\s*=\\s*\\S+\\s+)?FUNCTION\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?(?<name>" + FULL_NAME + ")", FLAGS);
    private static final Pattern CREATE_TABLE = Pattern.compile("\\bCREATE\\s+(?:(?:UNLOGGED|GLOBAL|LOCAL)\\s+)?TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?(?<name>" + FULL_NAME + ")", FLAGS);
    private static final Pattern ANY_CREATE = Pattern.compile("\\bCREATE\\s+(?:OR\\s+(?:ALTER|REPLACE)\\s+)?(?:(?:UNIQUE|MATERIALIZED|UNLOGGED)\\s+)?(?:PROC(?:EDURE)?|VIEW|FUNCTION|TRIGGER|INDEX|SEQUENCE|TYPE|SCHEMA|EXTENSION|TABLE(?!\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?[\\[\"`]?[#@]))\\b", FLAGS);
    private static final Pattern REFERENCES = Pattern.compile("\\bREFERENCES\\s+(?<name>" + FULL_NAME + ")", FLAGS);
    private static final Pattern ALTER_FK = Pattern.compile("\\bALTER\\s+TABLE\\s+(?:ONLY\\s+)?(?:IF\\s+EXISTS\\s+)?(?<from>" + FULL_NAME + ")(?<rest>(?:(?!\\bALTER\\b|\\bCREATE\\b)[^;])*?)\\bREFERENCES\\s+(?<to>" + FULL_NAME + ")", FLAGS | Pattern.DOTALL);
    private static final Pattern FUNCTION_SOURCE = Pattern.compile("\\b(?:FROM|JOIN|APPLY)\\s+(?<name>" + FULL_NAME + ")\\s*\\(", FLAGS);
    private static final Pattern DOLLAR_QUOTE = Pattern.compile("\\$(?<tag>[A-Za-z_]*)\\$");
    private static final String FN = "fn:";
    private static final long MAX_BYTES = 4L * 1024 * 1024;
    private static final Set<String> SKIPPED = Set.of("bin", "obj", "node_modules", ".git", "target", "build", "out", ".gradle", ".idea", "packages");

    private final Map<String, Proc> procedures = new LinkedHashMap<>();
    private final Map<String, Table> tables = new LinkedHashMap<>();
    private final Set<ForeignKey> foreignKeys = new LinkedHashSet<>();
    private int fileCount;

    public static SqlFileCatalog empty() { return new SqlFileCatalog(); }

    public List<Proc> procedures() { return new ArrayList<>(procedures.values()); }

    public List<Table> tables() { return new ArrayList<>(tables.values()); }

    public Set<ForeignKey> foreignKeys() { return foreignKeys; }

    public int fileCount() { return fileCount; }

    /** True when a script defines the table, or when no script defines any table. */
    public boolean isKnownTable(String name) {
        return tables.isEmpty() || tables.containsKey(name.toLowerCase(Locale.ROOT));
    }

    public Table findTable(String name) { return tables.get(name.toLowerCase(Locale.ROOT)); }

    /** Canonical name of a procedure that a script defines, or null. A name without schema matches any schema. Case is ignored. */
    public String resolveProcedure(String name) {
        String n = TableNames.normalize(name);
        if (n == null) return null;
        Proc exact = procedures.get(n.toLowerCase(Locale.ROOT));
        if (exact != null) return exact.name();
        if (!n.contains(".")) {
            String found = null;
            for (Proc p : procedures.values()) {
                if (TableNames.stripSchema(p.name()).equalsIgnoreCase(n)) {
                    if (found != null) return null;
                    found = p.name();
                }
            }
            return found;
        }
        String bare = TableNames.stripSchema(n);
        Proc plain = procedures.get(bare.toLowerCase(Locale.ROOT));
        return plain == null ? null : plain.name();
    }

    /** Scans every .sql file below a folder. Skips build, VCS and dependency folders. */
    public static SqlFileCatalog scan(Path root) {
        List<String[]> files = new ArrayList<>();
        if (root == null || !Files.isDirectory(root)) return new SqlFileCatalog();
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes a) {
                    Path name = dir.getFileName();
                    if (!dir.equals(root) && name != null && SKIPPED.contains(name.toString().toLowerCase(Locale.ROOT))) return FileVisitResult.SKIP_SUBTREE;
                    return FileVisitResult.CONTINUE;
                }

                @Override public FileVisitResult visitFile(Path file, BasicFileAttributes a) {
                    if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".sql") && a.size() <= MAX_BYTES) {
                        try {
                            files.add(new String[] {root.relativize(file).toString().replace('\\', '/'), new String(Files.readAllBytes(file), StandardCharsets.UTF_8)});
                        } catch (IOException e) { /* A file that cannot be read is skipped. */ }
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override public FileVisitResult visitFileFailed(Path file, IOException e) { return FileVisitResult.CONTINUE; }
            });
        } catch (IOException e) { /* A folder that cannot be read is skipped. */ }
        List<Map.Entry<String, String>> pairs = new ArrayList<>();
        for (String[] f : files) pairs.add(Map.entry(f[0], f[1]));
        return parse(pairs);
    }

    private record Start(int at, String kind, String name) { }

    private record ParsedProc(String name, String file, int line, Set<String> reads, Set<String> writes, Set<String> calls) { }

    /** Builds a catalog from SQL texts (path, text). Used by scan and by tests. */
    public static SqlFileCatalog parse(List<Map.Entry<String, String>> files) {
        SqlFileCatalog catalog = new SqlFileCatalog();
        List<ParsedProc> parsed = new ArrayList<>();
        Map<String, Set<String>> views = new LinkedHashMap<>();
        List<Map.Entry<String, String>> ordered = new ArrayList<>(files);
        ordered.sort(Comparator.<Map.Entry<String, String>>comparingInt(e -> rank(e.getKey())).thenComparing(e -> e.getKey().toLowerCase(Locale.ROOT)));
        for (Map.Entry<String, String> file : ordered) {
            catalog.fileCount++;
            String path = file.getKey();
            String text = SqlTables.clean(file.getValue());
            List<Start> starts = new ArrayList<>();
            addStarts(starts, CREATE_PROC, text, "proc");
            addStarts(starts, CREATE_VIEW, text, "view");
            addStarts(starts, CREATE_FUNCTION, text, "view");
            Matcher any = ANY_CREATE.matcher(text);
            while (any.find()) {
                int at = any.start();
                if (starts.stream().noneMatch(s -> s.at() == at)) starts.add(new Start(at, "other", ""));
            }
            starts.sort(Comparator.comparingInt(Start::at));
            catalog.readTables(path, text, starts);
            catalog.readAlterKeys(text);
            for (int i = 0; i < starts.size(); i++) {
                Start s = starts.get(i);
                if (s.kind().equals("other")) continue;
                int end = i + 1 < starts.size() ? starts.get(i + 1).at() : text.length();
                end = Math.min(end, dollarEnd(text, s.at(), end));
                String body = text.substring(s.at(), end);
                int line = lines(text, s.at()) + 1;
                String canonical = TableNames.normalize(s.name());
                if (canonical == null) continue;
                Set<String> reads = new LinkedHashSet<>();
                Set<String> writes = new LinkedHashSet<>();
                readAccess(body, reads, writes);
                if (s.kind().equals("proc")) {
                    parsed.add(new ParsedProc(canonical, path, line, reads, writes, readCalls(body, canonical)));
                } else {
                    views.putIfAbsent(canonical.toLowerCase(Locale.ROOT), reads);
                    views.putIfAbsent(TableNames.stripSchema(canonical).toLowerCase(Locale.ROOT), reads);
                }
            }
        }
        for (ParsedProc p : parsed) {
            String key = p.name().toLowerCase(Locale.ROOT);
            if (catalog.procedures.containsKey(key)) continue;
            catalog.procedures.put(key, new Proc(p.name(), p.file(), p.line(), expand(p.reads(), views), expand(p.writes(), views), p.calls()));
        }
        return catalog;
    }

    private static int rank(String path) {
        String lower = path.replace('\\', '/').toLowerCase(Locale.ROOT);
        return lower.contains("migrat") || lower.contains("dbscripts") || lower.contains("upgrade") ? 1 : 0;
    }

    private static void addStarts(List<Start> starts, Pattern p, String text, String kind) {
        Matcher m = p.matcher(text);
        while (m.find()) starts.add(new Start(m.start(), kind, m.group("name")));
    }

    private static int lines(String text, int upTo) {
        int n = 0;
        for (int i = 0; i < upTo && i < text.length(); i++) if (text.charAt(i) == '\n') n++;
        return n;
    }

    /** When a body uses $$ ... $$ quoting, the statement ends at the closing quote. Returns the end, or Integer.MAX_VALUE. */
    private static int dollarEnd(String text, int from, int limit) {
        Matcher m = DOLLAR_QUOTE.matcher(text);
        m.region(from, text.length());
        if (!m.find()) return Integer.MAX_VALUE;
        String quote = m.group();
        int close = text.indexOf(quote, m.end());
        return close < 0 ? Integer.MAX_VALUE : close + quote.length();
    }

    private void readTables(String path, String text, List<Start> starts) {
        Matcher m = CREATE_TABLE.matcher(text);
        while (m.find()) {
            String canonical = TableNames.normalize(m.group("name"));
            if (canonical == null) continue;
            String name = TableNames.stripSchema(canonical);
            if (name.startsWith("#") || name.startsWith("@")) continue;
            tables.putIfAbsent(name.toLowerCase(Locale.ROOT), new Table(name, path, lines(text, m.start()) + 1));
            int end = text.length();
            for (Start s : starts) if (s.at() > m.start()) { end = Math.min(end, s.at()); break; }
            int semi = text.indexOf(';', m.end());
            if (semi >= 0) end = Math.min(end, semi);
            Matcher r = REFERENCES.matcher(text.substring(m.end(), end));
            while (r.find()) {
                String to = TableNames.normalize(r.group("name"));
                if (to != null) foreignKeys.add(new ForeignKey(name, TableNames.stripSchema(to)));
            }
        }
    }

    private void readAlterKeys(String text) {
        Matcher m = ALTER_FK.matcher(text);
        while (m.find()) {
            String from = TableNames.normalize(m.group("from"));
            String to = TableNames.normalize(m.group("to"));
            if (from != null && to != null) foreignKeys.add(new ForeignKey(TableNames.stripSchema(from), TableNames.stripSchema(to)));
        }
    }

    private static Set<String> readCalls(String body, String self) {
        Set<String> calls = new LinkedHashSet<>();
        for (String c : SqlTables.access(body).executes()) {
            if (!c.equalsIgnoreCase(self)) calls.add(c);
        }
        return calls;
    }

    private static void readAccess(String body, Set<String> reads, Set<String> writes) {
        SqlTables.Result r = SqlTables.access(body);
        reads.addAll(r.reads());
        writes.addAll(r.writes());
        Matcher f = FUNCTION_SOURCE.matcher(body);
        while (f.find()) {
            String fn = SqlTables.tableName(f.group("name"), Set.of());
            if (fn != null) reads.add(FN + fn);
        }
    }

    private static Set<String> expand(Set<String> names, Map<String, Set<String>> views) {
        Set<String> out = new LinkedHashSet<>();
        for (String n : names) expandOne(n, views, out, 0);
        return out;
    }

    private static void expandOne(String name, Map<String, Set<String>> views, Set<String> out, int depth) {
        if (name.startsWith(FN)) {
            Set<String> inner = depth < 4 ? views.get(name.substring(FN.length()).toLowerCase(Locale.ROOT)) : null;
            if (inner != null) for (String i : inner) expandOne(i, views, out, depth + 1);
            return;
        }
        Set<String> view = depth < 4 ? views.get(name.toLowerCase(Locale.ROOT)) : null;
        if (view != null) {
            for (String i : view) expandOne(i, views, out, depth + 1);
            return;
        }
        out.add(name);
    }
}
