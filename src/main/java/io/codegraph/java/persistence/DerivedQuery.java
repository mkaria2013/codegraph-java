package io.codegraph.java.persistence;

import java.util.regex.Pattern;

/** Spring Data derived query rule: the method name tells if the method reads or writes. */
public final class DerivedQuery {
    public enum Kind { READ, WRITE, NONE }

    private static final Pattern DERIVED = Pattern.compile(
            "^(find|read|get|query|search|stream|count|exists|delete|remove)(\\p{Lu}[A-Za-z0-9_$]*?)?By(\\p{Lu}.*)?$");
    private static final Pattern PLAIN = Pattern.compile("^(find|read|get|query|search|stream|count|exists|delete|remove)(All)?$");

    private DerivedQuery() { }

    /** READ, WRITE, or NONE when the name is not a derived query name. */
    public static Kind classify(String method) {
        if (method == null) return Kind.NONE;
        var d = DERIVED.matcher(method);
        String prefix = null;
        if (d.matches()) prefix = d.group(1);
        else {
            var p = PLAIN.matcher(method);
            if (p.matches()) prefix = p.group(1);
        }
        if (prefix == null) return Kind.NONE;
        return prefix.equals("delete") || prefix.equals("remove") ? Kind.WRITE : Kind.READ;
    }
}
