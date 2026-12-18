package io.codegraph.java.persistence;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the tables and procedures that one SQL text uses. Best effort, regex based. Same rules as the .NET SqlCatalog:
 * temp tables (#x, @x), CTE names, keywords (GROUP, WHERE ...), system schemas and functions are not tables.
 * A name in quotes is never a keyword. Dynamic SQL (EXEC of a string) is not read.
 * Names in the result have no schema for tables. Procedure names keep the schema.
 */
public final class SqlTables {
    /** Tables read, tables written and procedures run by one SQL text. */
    public record Result(Set<String> reads, Set<String> writes, Set<String> executes) {
        public boolean isEmpty() { return reads.isEmpty() && writes.isEmpty() && executes.isEmpty(); }
    }

    private static final int FLAGS = Pattern.CASE_INSENSITIVE;
    private static final String NAME_PART = "(?:\\[[^\\]\\r\\n]+\\]|\"[^\"\\r\\n]+\"|`[^`\\r\\n]+`|[A-Za-z_#@][\\w$#@]*)";
    private static final String FULL_NAME = "(?>" + NAME_PART + "(?:\\s*\\.\\s*" + NAME_PART + "){0,2})";

    private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);
    private static final Pattern LINE_COMMENT = Pattern.compile("--[^\\r\\n]*");
    private static final Pattern STRING_LITERAL = Pattern.compile("'[^']*+(?:''[^']*+)*+'", Pattern.DOTALL);
    private static final Pattern FROM_IN_FUNCTION = Pattern.compile("\\b(?:EXTRACT|TRIM|SUBSTRING|OVERLAY)\\s*\\([^()]*\\)", FLAGS);

    private static final Pattern WRITE_INSERT = Pattern.compile("\\bINSERT\\s+(?:(?:IGNORE|LOW_PRIORITY|HIGH_PRIORITY|DELAYED)\\s+)*(?:INTO\\s+)?(?<name>" + FULL_NAME + ")", FLAGS);
    private static final Pattern WRITE_UPDATE = Pattern.compile("(?<!\\bFOR\\s)(?<!\\bON\\s)(?<!\\bKEY\\s)\\bUPDATE\\s+(?:(?:ONLY|LOW_PRIORITY|IGNORE)\\s+)*(?<name>" + FULL_NAME + ")(?!\\s*\\()", FLAGS);
    private static final Pattern WRITE_DELETE = Pattern.compile("(?<!\\bON\\s)\\bDELETE\\s+(?:FROM\\s+)?(?:ONLY\\s+)?(?<name>" + FULL_NAME + ")", FLAGS);
    private static final Pattern WRITE_MERGE = Pattern.compile("\\bMERGE\\s+(?:INTO\\s+)?(?<name>" + FULL_NAME + ")", FLAGS);
    private static final Pattern WRITE_TRUNCATE = Pattern.compile("\\bTRUNCATE\\s+(?:TABLE\\s+)?(?<name>" + FULL_NAME + ")", FLAGS);
    private static final Pattern SOURCE = Pattern.compile("\\b(?:FROM|JOIN)\\s+(?:ONLY\\s+)?(?<name>" + FULL_NAME + ")(?!\\s*[\\(\\.])(?:(?=\\s+(?:AS\\s+)?(?<alias>" + NAME_PART + ")))?", FLAGS);
    private static final Pattern CTE_NAME = Pattern.compile("(?:\\bWITH(?:\\s+RECURSIVE)?|,)\\s*(?<name>" + NAME_PART + ")\\s*(?:\\([^)]*\\)\\s*)?AS\\s*(?:(?:NOT\\s+)?MATERIALIZED\\s*)?\\(", FLAGS);
    private static final Pattern EXEC_CALL = Pattern.compile("\\bEXEC(?:UTE)?\\s+(?:@\\w+\\s*=\\s*)?(?<name>" + FULL_NAME + ")(?!\\s*[\\(\\.])", FLAGS);
    private static final Pattern CALL_STMT = Pattern.compile("\\bCALL\\s+(?<name>" + FULL_NAME + ")(?!\\s*\\.)", FLAGS);

    /** Words that are not an alias and not a table when written without quotes. */
    static final Set<String> NOT_NAME = new LinkedHashSet<>();
    static {
        for (String w : ("WHERE ON INNER LEFT RIGHT FULL CROSS OUTER JOIN GROUP ORDER HAVING UNION SET WITH OUTPUT WHEN USING OPTION FOR "
                + "SELECT VALUES APPLY PIVOT UNPIVOT TABLESAMPLE INTO EXCEPT INTERSECT GO END BEGIN IF ELSE RETURN DECLARE EXEC EXECUTE "
                + "OFFSET FETCH AS NOLOCK READUNCOMMITTED UPDATE DELETE INSERT DUAL LATERAL LIMIT NATURAL IMMEDIATE PROCEDURE FUNCTION "
                + "RETURNING WINDOW QUALIFY MATCHED THEN").split(" ")) NOT_NAME.add(w);
    }

    private SqlTables() { }

    /** Blanks comments and string literals. Line breaks stay, so line numbers stay. */
    public static String clean(String text) {
        String noBlock = replaceKeepingBreaks(BLOCK_COMMENT, text, false);
        String noLine = LINE_COMMENT.matcher(noBlock).replaceAll(m -> " ".repeat(m.group().length()));
        String noString = replaceKeepingBreaks(STRING_LITERAL, noLine, true);
        return FROM_IN_FUNCTION.matcher(noString).replaceAll(m -> m.group().toUpperCase(Locale.ROOT).contains("SELECT") ? m.group() : " ".repeat(m.group().length()));
    }

    private static String replaceKeepingBreaks(Pattern p, String text, boolean quote) {
        return p.matcher(text).replaceAll(m -> {
            String s = m.group();
            String inner = quote ? s.substring(1, s.length() - 1) : s;
            String blank = inner.replaceAll("[^\\r\\n]", " ");
            return Matcher.quoteReplacement(quote ? "'" + blank + "'" : blank);
        });
    }

    /** Reads one SQL text. */
    public static Result parse(String sql) {
        String body = clean(sql == null ? "" : sql);
        return access(body);
    }

    /** Reads an already cleaned SQL text. */
    static Result access(String body) {
        Set<String> ctes = new LinkedHashSet<>();
        Matcher cm = CTE_NAME.matcher(body);
        while (cm.find()) {
            String n = TableNames.normalize(cm.group("name"));
            if (n != null) ctes.add(n.toLowerCase(Locale.ROOT));
        }
        Map<String, String> aliases = new LinkedHashMap<>();
        Matcher sm = SOURCE.matcher(body);
        while (sm.find()) {
            if (aliasQualified(sm.group("name"), aliases)) continue;
            String table = tableName(sm.group("name"), ctes);
            if (table == null) continue;
            String alias = sm.group("alias") == null ? null : TableNames.normalize(sm.group("alias"));
            if (alias != null && !NOT_NAME.contains(alias.toUpperCase(Locale.ROOT))) aliases.put(alias.toLowerCase(Locale.ROOT), table);
        }
        Set<String> writes = new LinkedHashSet<>();
        java.util.List<int[]> spans = new java.util.ArrayList<>();
        for (Pattern p : new Pattern[] {WRITE_INSERT, WRITE_UPDATE, WRITE_DELETE, WRITE_MERGE, WRITE_TRUNCATE}) {
            Matcher m = p.matcher(body);
            while (m.find()) {
                String raw = m.group("name");
                String alias = TableNames.normalize(raw);
                String real = alias == null ? null : aliases.get(alias.toLowerCase(Locale.ROOT));
                String table = real != null ? real : tableName(raw, ctes);
                if (table != null) {
                    writes.add(table);
                    spans.add(new int[] {m.start(), m.end()});
                }
            }
        }
        Set<String> reads = new LinkedHashSet<>();
        Matcher rm = SOURCE.matcher(body);
        while (rm.find()) {
            int at = rm.start();
            boolean inWrite = false;
            for (int[] s : spans) if (at >= s[0] && at < s[1]) { inWrite = true; break; }
            if (inWrite || aliasQualified(rm.group("name"), aliases)) continue;
            String table = tableName(rm.group("name"), ctes);
            if (table != null) reads.add(table);
        }
        Set<String> exec = new LinkedHashSet<>();
        for (Pattern p : new Pattern[] {EXEC_CALL, CALL_STMT}) {
            Matcher m = p.matcher(body);
            while (m.find()) {
                String name = procedureName(m.group("name"));
                if (name != null) exec.add(name);
            }
        }
        return new Result(reads, writes, exec);
    }

    /** Procedure name from SQL text. Null for a variable, temp name, keyword or system procedure. */
    static String procedureName(String raw) {
        String n = TableNames.normalize(raw);
        if (n == null) return null;
        String bare = TableNames.stripSchema(n);
        if (bare.startsWith("@") || bare.startsWith("#")) return null;
        if (!isQuoted(raw) && NOT_NAME.contains(bare.toUpperCase(Locale.ROOT))) return null;
        String lower = bare.toLowerCase(Locale.ROOT);
        if (lower.startsWith("sp_") || lower.startsWith("xp_") || n.toLowerCase(Locale.ROOT).startsWith("sys.")) return null;
        return n;
    }

    static boolean isQuoted(String raw) {
        String t = raw.stripTrailing();
        return t.endsWith("]") || t.endsWith("\"") || t.endsWith("`");
    }

    /**
     * True when the first part of a qualified name is an alias of this statement, as in "JOIN p.instances pinst" after
     * "FROM Product p". That is an entity path (JPQL text marked as a native query), not schema.table.
     */
    static boolean aliasQualified(String raw, Map<String, String> aliases) {
        String n = TableNames.normalize(raw);
        if (n == null) return false;
        int dot = n.indexOf('.');
        return dot > 0 && aliases.containsKey(n.substring(0, dot).trim().toLowerCase(Locale.ROOT));
    }

    /** Table name without schema, or null when the name is not a table. */
    static String tableName(String raw, Set<String> ctes) {
        String n = TableNames.normalize(raw);
        if (n == null) return null;
        String name = TableNames.stripSchema(n);
        String upper = n.toUpperCase(Locale.ROOT);
        if (name.startsWith("#") || name.startsWith("@") || ctes.contains(name.toLowerCase(Locale.ROOT))
                || upper.startsWith("SYS.") || upper.startsWith("INFORMATION_SCHEMA.") || upper.startsWith("PG_CATALOG.")
                || (!isQuoted(raw) && NOT_NAME.contains(name.toUpperCase(Locale.ROOT)))) return null;
        return name;
    }
}
