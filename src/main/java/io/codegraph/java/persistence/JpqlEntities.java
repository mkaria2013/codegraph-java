package io.codegraph.java.persistence;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the entity names of a JPQL or HQL text: after FROM (also a comma list), JOIN, UPDATE, DELETE FROM and INSERT INTO.
 * A path join (JOIN o.pets p) is not an entity name. It is listed in bindings, so the caller can follow the relation.
 */
public final class JpqlEntities {
    /** An alias and what it names: an entity name, or a path alias.property (a name with a dot). */
    public record Binding(String alias, String name) { }

    /** Entity names read, entity names written, and all alias bindings in text order. Reads have no dotted names. */
    public record Result(Set<String> reads, Set<String> writes, List<Binding> bindings) { }

    private static final String IDENT = "[A-Za-z_][\\w$]*";
    private static final String NAME = "(?!(?:ORDER|GROUP)\\s+BY\\b)" + IDENT + "(?:\\s*\\.\\s*" + IDENT + ")*";
    private static final Pattern FROM = Pattern.compile("\\bFROM\\s+(?<list>" + NAME + "(?:\\s+(?:AS\\s+)?" + IDENT + ")?(?:\\s*,\\s*" + NAME + "(?:\\s+(?:AS\\s+)?" + IDENT + ")?)*)", Pattern.CASE_INSENSITIVE);
    private static final Pattern ITEM = Pattern.compile("(?<name>" + NAME + ")(?:\\s+(?:AS\\s+)?(?<alias>" + IDENT + "))?", Pattern.CASE_INSENSITIVE);
    private static final Pattern JOIN = Pattern.compile("\\bJOIN\\s+(?:FETCH\\s+)?(?<name>" + NAME + ")(?:\\s+(?:AS\\s+)?(?<alias>" + IDENT + "))?", Pattern.CASE_INSENSITIVE);
    private static final Pattern UPDATE = Pattern.compile("(?<!\\bFOR\\s)(?<!\\bON\\s)\\bUPDATE\\s+(?:VERSIONED\\s+)?(?<name>" + NAME + ")(?:\\s+(?:AS\\s+)?(?<alias>" + IDENT + "))?", Pattern.CASE_INSENSITIVE);
    private static final Pattern DELETE = Pattern.compile("(?<!\\bON\\s)\\bDELETE\\s+(?:FROM\\s+)?(?<name>" + NAME + ")(?:\\s+(?:AS\\s+)?(?<alias>" + IDENT + "))?", Pattern.CASE_INSENSITIVE);
    private static final Pattern INSERT = Pattern.compile("\\bINSERT\\s+INTO\\s+(?<name>" + NAME + ")", Pattern.CASE_INSENSITIVE);
    private static final Set<String> KEYWORDS = Set.of("WHERE", "JOIN", "LEFT", "RIGHT", "INNER", "OUTER", "FULL", "CROSS", "ORDER", "GROUP", "HAVING",
            "UNION", "SET", "ON", "SELECT", "FETCH", "AS", "WITH", "FROM", "AND", "OR", "NOT", "IN", "LIMIT", "OFFSET", "VALUES", "DISTINCT", "FOR", "USING");

    private JpqlEntities() { }

    public static Result parse(String jpql) {
        String text = SqlTables.clean(jpql == null ? "" : jpql);
        Set<String> reads = new LinkedHashSet<>();
        Set<String> writes = new LinkedHashSet<>();
        List<Binding> bindings = new ArrayList<>();
        for (Pattern p : new Pattern[] {UPDATE, DELETE, INSERT}) {
            Matcher m = p.matcher(text);
            while (m.find()) {
                String name = clean(m.group("name"));
                if (name == null) continue;
                writes.add(name);
                if (p != INSERT) bind(bindings, m.group("alias"), name);
            }
        }
        Matcher f = FROM.matcher(text);
        while (f.find()) {
            Matcher item = ITEM.matcher(f.group("list"));
            while (item.find()) {
                String name = clean(item.group("name"));
                if (name == null) continue;
                reads.add(name);
                bind(bindings, item.group("alias"), name);
            }
        }
        Matcher j = JOIN.matcher(text);
        while (j.find()) {
            String name = clean(j.group("name"));
            if (name == null) continue;
            reads.add(name);
            bind(bindings, j.group("alias"), name);
        }
        reads.removeAll(writes);
        return new Result(reads, writes, bindings);
    }

    private static void bind(List<Binding> out, String alias, String name) {
        if (alias == null || KEYWORDS.contains(alias.toUpperCase(Locale.ROOT))) return;
        out.add(new Binding(alias, name));
    }

    private static String clean(String raw) {
        String name = raw.replaceAll("\\s+", "");
        String up = name.toUpperCase(Locale.ROOT);
        return KEYWORDS.contains(up) && !up.equals("ORDER") && !up.equals("GROUP") ? null : name;
    }
}
