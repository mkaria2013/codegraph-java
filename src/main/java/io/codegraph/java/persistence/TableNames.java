package io.codegraph.java.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Name rules for tables and procedures. SQL text matches a table without case and without underscore.
 * A name that differs only in singular or plural form is the same table, as in the .NET extractor.
 */
public final class TableNames {
    private static final Pattern PART = Pattern.compile("^[A-Za-z_][\\w$#@]*$");

    private TableNames() { }

    /**
     * Removes brackets, double quotes and back quotes. Removes blanks around dots. Returns null when the text is not a name
     * with one to three parts. A three-part name loses the first part (database). Variable and temp names are valid here.
     */
    public static String normalize(String raw) {
        if (raw == null) return null;
        String text = raw.trim().replace("[", "").replace("]", "").replace("\"", "").replace("`", "");
        if (text.isEmpty()) return null;
        text = text.replaceAll("\\s*\\.\\s*", ".");
        String[] parts = text.split("\\.", -1);
        if (parts.length < 1 || parts.length > 3) return null;
        for (String part : parts) if (!PART.matcher(part).matches()) return null;
        if (parts.length == 3) return parts[1] + "." + parts[2];
        return text;
    }

    /** The name without schema. */
    public static String stripSchema(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(dot + 1);
    }

    /** The schema of a name, or null. */
    public static String schemaOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? null : name.substring(0, dot);
    }

    /** Match key: no schema, lower case, no underscore. */
    public static String key(String name) {
        if (name == null) return "";
        String n = normalize(name);
        return stripSchema(n == null ? name : n).toLowerCase(Locale.ROOT).replace("_", "");
    }

    /** The key, and its singular and plural forms. */
    public static List<String> stems(String name) {
        String lower = key(name);
        List<String> out = new ArrayList<>();
        out.add(lower);
        if (lower.endsWith("ies") && lower.length() > 3) {
            out.add(lower.substring(0, lower.length() - 3) + "y");
        } else if (lower.endsWith("es") && lower.length() > 2) {
            out.add(lower.substring(0, lower.length() - 2));
            out.add(lower.substring(0, lower.length() - 1));
        } else if (lower.endsWith("s") && lower.length() > 1) {
            out.add(lower.substring(0, lower.length() - 1));
        } else {
            out.add(lower + "s");
            out.add(lower + "es");
            if (lower.endsWith("y") && lower.length() > 1) out.add(lower.substring(0, lower.length() - 1) + "ies");
        }
        return out;
    }
}
