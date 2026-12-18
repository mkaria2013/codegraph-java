package io.codegraph.java.fixture;

import static org.junit.jupiter.api.Assertions.fail;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.codegraph.java.model.GraphEdge;
import io.codegraph.java.model.GraphNode;
import io.codegraph.java.pipeline.ExtractionContext;
import io.codegraph.java.pipeline.Extractor;
import io.codegraph.java.pipeline.Options;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Golden test of the Java extractor. The expected facts are written by hand from DESIGN.md and from the fixture source.
 * They are never copied from extractor output.
 *
 * <p>Run the extractor check with: mvn -q -B test -Dgolden=true. Add -Dgolden.open=true to fail on open points too.
 * An expected item with an "open" tag tests a point that DESIGN.md does not define. It is reported in its own group.
 * A node field that is absent in the expected file is not checked. A field with the value null must be null.
 */
class FixtureGoldenTest {
    private static final Path FIXTURES = Path.of("fixtures");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String[] FIELDS = {"kind", "layer", "name", "cls", "ns", "file", "line", "route", "role", "summary"};

    // ------------------------------------------------------------------ extractor tests

    @Test
    @EnabledIfSystemProperty(named = "golden", matches = "true")
    void shopAppMatchesGolden() throws Exception {
        runGolden("shop-app");
    }

    @Test
    @EnabledIfSystemProperty(named = "golden", matches = "true")
    void javaVersionsMatchGolden() throws Exception {
        runGolden("java-versions");
    }

    private void runGolden(String project) throws Exception {
        JsonNode exp = JSON.readTree(Files.readString(FIXTURES.resolve(project + ".expected.json")));
        Options options = new Options();
        options.root = FIXTURES.resolve(project).toAbsolutePath().normalize();
        options.git = false;
        options.includeTests = true;
        ExtractionContext ctx = Extractor.run(options);

        Map<String, GraphNode> actual = new HashMap<>();
        for (GraphNode n : ctx.graph.nodes()) actual.put(n.id, n);
        Set<String> actualEdges = new HashSet<>();
        for (GraphEdge e : ctx.graph.edges()) actualEdges.add(key(e.from(), e.to(), e.type()));

        List<String> missingNodes = new ArrayList<>(), wrongFields = new ArrayList<>(), missingEdges = new ArrayList<>();
        List<String> forbiddenEdges = new ArrayList<>(), forbiddenNodes = new ArrayList<>(), parse = new ArrayList<>();
        List<String> open = new ArrayList<>();

        Number failed = ctx.stats.get("filesFailed");
        if (failed != null && failed.longValue() > 0) parse.add(failed + " file(s) failed to parse. Warnings: " + ctx.warnings);

        for (JsonNode e : exp.get("nodes")) {
            String id = e.get("id").asText();
            boolean isOpen = e.has("open");
            GraphNode a = actual.get(id);
            if (a == null) {
                (isOpen ? open : missingNodes).add("[" + tag(e) + "] missing node " + id);
                continue;
            }
            for (String f : FIELDS) {
                if (!e.has(f)) continue;
                String want = e.get(f).isNull() ? null : e.get(f).asText();
                String got = field(a, f);
                if (!java.util.Objects.equals(want, got))
                    (isOpen ? open : wrongFields).add("[" + tag(e) + "] " + id + " field " + f + ": expected " + want + " but was " + got);
            }
        }
        for (JsonNode e : exp.get("edges")) {
            boolean isOpen = e.has("open");
            String k = key(e.get("from").asText(), e.get("to").asText(), e.get("type").asText());
            if (!actualEdges.contains(k)) (isOpen ? open : missingEdges).add("[" + tag(e) + "] missing edge " + k);
        }
        for (JsonNode e : exp.get("forbiddenEdges")) {
            boolean isOpen = e.has("open");
            String k = key(e.get("from").asText(), e.get("to").asText(), e.get("type").asText());
            if (actualEdges.contains(k)) (isOpen ? open : forbiddenEdges).add("[" + tag(e) + "] forbidden edge present " + k + "  (" + e.get("why").asText() + ")");
        }
        for (JsonNode e : exp.get("forbiddenNodes")) {
            boolean isOpen = e.has("open");
            String id = e.get("id").asText();
            if (actual.containsKey(id)) (isOpen ? open : forbiddenNodes).add("[" + tag(e) + "] forbidden node present " + id + "  (" + e.get("why").asText() + ")");
        }
        if (exp.has("forbiddenNodePrefixes")) {
            for (JsonNode p : exp.get("forbiddenNodePrefixes"))
                for (String id : actual.keySet())
                    if (id.startsWith(p.asText())) forbiddenNodes.add("forbidden node prefix '" + p.asText() + "': " + id);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Golden test ").append(project).append(": graph has ").append(actual.size()).append(" nodes, ").append(actualEdges.size())
            .append(" edges. Stats: ").append(ctx.stats).append('\n');
        int hard = section(sb, "Parse failures", parse) + section(sb, "Missing nodes", missingNodes) + section(sb, "Wrong field values", wrongFields)
            + section(sb, "Missing edges", missingEdges) + section(sb, "Forbidden edges present", forbiddenEdges)
            + section(sb, "Forbidden nodes present", forbiddenNodes);
        int openCount = section(sb, "Open points (DESIGN.md is silent; see README)", open);
        boolean strictOpen = Boolean.getBoolean("golden.open");
        if (hard > 0 || (strictOpen && openCount > 0)) fail(sb.toString());
        if (openCount > 0) System.err.println(sb);
    }

    // ------------------------------------------------------------------ source consistency test (no extractor)

    @Test
    void expectedFilesAgreeWithFixtureSource() throws Exception {
        List<String> problems = new ArrayList<>();
        for (String project : new String[] {"shop-app", "java-versions"}) checkExpectedAgainstSource(project, problems);
        if (!problems.isEmpty()) fail(problems.size() + " problem(s) in the expected files:\n" + String.join("\n", problems));
    }

    private void checkExpectedAgainstSource(String project, List<String> problems) throws Exception {
        JsonNode exp = JSON.readTree(Files.readString(FIXTURES.resolve(project + ".expected.json")));
        Path root = FIXTURES.resolve(project);
        Set<String> ids = new HashSet<>();
        Map<String, List<String>> cache = new HashMap<>();
        for (JsonNode n : exp.get("nodes")) {
            String id = n.get("id").asText();
            String where = project + ": " + id;
            if (!ids.add(id)) problems.add(where + ": duplicate id");
            if (id.startsWith("db:proc:")) continue;
            String file = n.get("file").asText();
            Path p = root.resolve(file);
            if (!Files.isRegularFile(p)) { problems.add(where + ": file does not exist: " + file); continue; }
            List<String> src = cache.computeIfAbsent(file, f -> readLines(p));
            int line = n.get("line").asInt();
            if (line < 1 || line > src.size()) { problems.add(where + ": line out of range " + line); continue; }
            String text = src.get(line - 1);
            String kind = n.get("kind").asText();
            String name = n.get("name").asText();
            String cls = n.has("cls") ? n.get("cls").asText() : null;
            boolean table = id.startsWith("table:"), proc = id.startsWith("db:proc:");
            if (proc) continue;
            if (table) {
                if (cls != null && !word(text, cls)) problems.add(where + ": entity " + cls + " not on line " + line);
                if (cls == null && !text.toLowerCase().contains(name)) problems.add(where + ": table name not on line " + line);
                continue;
            }
            boolean closed = n.has("role") && "closed-generic".equals(n.get("role").asText());
            if (closed) {
                if (!word(text, simple(cls))) problems.add(where + ": repository " + simple(cls) + " not on line " + line);
                continue;
            }
            if (kind.equals("Method")) {
                String call = name.equals(".ctor") ? simple(cls) : name;
                int at = indexOfCall(text, call);
                if (at < 0) { problems.add(where + ": '" + call + "(' not on line " + line + ": " + text.trim()); }
                else {
                    int open = text.indexOf('(', at);
                    int want = countParams(text, open);
                    String idParams = id.substring(id.indexOf('(') + 1, id.length() - 1);
                    List<String> types = splitTop(idParams);
                    if (want >= 0 && types.size() != want) problems.add(where + ": id has " + types.size() + " parameter(s), source has " + want);
                    for (String t : types) {
                        if (!t.matches("\\S+")) problems.add(where + ": space in parameter type '" + t + "'");
                        else if (!t.matches("(boolean|byte|short|int|long|char|float|double)(\\[\\])*|[a-z][\\w]*(\\.[\\w$]+)+(<.*>)?(\\[\\])*"))
                            problems.add(where + ": parameter type is not fully qualified or primitive: " + t);
                    }
                    String expectId = cls + (name.equals(".ctor") ? "..ctor" : "." + name) + "(" + idParams + ")";
                    if (!id.equals(expectId)) problems.add(where + ": id does not match cls and name: " + expectId);
                }
            } else {
                if (!word(text, name)) problems.add(where + ": name '" + name + "' not on line " + line + ": " + text.trim());
                if (!id.equals(cls + "." + name) && !kind.equals("Type") && !kind.equals("Enum")) problems.add(where + ": id is not cls.name");
                if ((kind.equals("Type") || kind.equals("Enum")) && !id.equals(cls)) problems.add(where + ": Type id must equal cls");
                if (id.contains("<") || id.contains(" ")) problems.add(where + ": id has type parameters or spaces");
            }
            if (n.has("ns") && file.contains("/java/")) {
                String pkg = src.stream().filter(l -> l.startsWith("package ")).findFirst().orElse("").replaceAll("^package\\s+|;.*$", "");
                if (!pkg.equals(n.get("ns").asText())) problems.add(where + ": ns " + n.get("ns").asText() + " differs from package " + pkg);
            }
        }
        for (JsonNode e : exp.get("edges")) {
            for (String end : new String[] {"from", "to"}) {
                String v = e.get(end).asText();
                if (!ids.contains(v) && !v.startsWith("table:") && !v.startsWith("db:proc:"))
                    problems.add(project + ": edge " + key(e.get("from").asText(), e.get("to").asText(), e.get("type").asText()) + " has unknown " + end);
            }
        }
        for (JsonNode e : exp.get("forbiddenEdges")) {
            if (!e.has("why")) problems.add(project + ": forbidden edge without reason: " + e);
        }
    }

    // ------------------------------------------------------------------ helpers

    private static String tag(JsonNode e) { return e.has("open") ? e.get("open").asText() : "hard"; }

    private static String key(String from, String to, String type) { return from + " --" + type + "--> " + to; }

    private static String simple(String fqn) { return fqn.substring(fqn.lastIndexOf('.') + 1); }

    private static int section(StringBuilder sb, String title, List<String> items) {
        if (items.isEmpty()) return 0;
        sb.append("\n== ").append(title).append(" (").append(items.size()).append(") ==\n");
        for (String s : items) sb.append("  ").append(s).append('\n');
        return items.size();
    }

    private static String field(GraphNode n, String f) {
        switch (f) {
            case "kind": return n.kind;
            case "layer": return n.layer;
            case "name": return n.name;
            case "cls": return n.cls;
            case "ns": return n.ns;
            case "file": return n.file;
            case "line": return n.line == null ? null : String.valueOf(n.line);
            case "route": return n.route;
            case "role": return n.role;
            case "summary": return n.summary;
            default: throw new IllegalArgumentException(f);
        }
    }

    private static List<String> readLines(Path p) {
        try { return Files.readAllLines(p); } catch (Exception ex) { throw new IllegalStateException(ex); }
    }

    private static boolean word(String text, String w) {
        return Pattern.compile("(?<![\\w$])" + Pattern.quote(w) + "(?![\\w$])").matcher(text).find();
    }

    private static int indexOfCall(String text, String name) {
        Matcher m = Pattern.compile("(?<![\\w$])" + Pattern.quote(name) + "\\s*\\(").matcher(text);
        return m.find() ? m.start() : -1;
    }

    /** Counts the parameters of the declaration whose '(' is at index open. Returns -1 when the line ends inside the list. */
    private static int countParams(String text, int open) {
        int depth = 0;
        for (int i = open; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '(') depth++;
            if (c == ')' && --depth == 0) return splitTop(text.substring(open + 1, i)).size();
        }
        return -1;
    }

    /** Splits on top-level commas (outside angle brackets and parentheses). Blank input gives no items. */
    private static List<String> splitTop(String s) {
        List<String> out = new ArrayList<>();
        if (s.isBlank()) return out;
        int depth = 0, start = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '<' || c == '(') depth++;
            else if (c == '>' || c == ')') depth--;
            else if (c == ',' && depth == 0) { out.add(s.substring(start, i).trim()); start = i + 1; }
        }
        out.add(s.substring(start).trim());
        return out;
    }
}
