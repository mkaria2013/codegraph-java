package io.codegraph.java.core;

import io.codegraph.java.core.Info.MethodInfo;
import io.codegraph.java.core.Info.SuperRef;
import io.codegraph.java.core.Info.TypeInfo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Method matching in the project type hierarchy. */
final class Match {
    private static final Set<String> PRIMITIVES = Set.of("int", "long", "short", "byte", "char", "boolean", "float", "double");

    private Match() { }

    /**
     * Does sub override sup (same hierarchy assumed)? Returns -1 for no, else the number of exactly equal parameter types.
     * When the direct super reference gives type arguments, they are checked.
     */
    static int overrides(MethodInfo sub, MethodInfo sup, SuperRef direct) {
        if (!sub.name.equals(sup.name) || sub.n != sup.n) return -1;
        int exact = 0;
        for (int i = 0; i < sub.n; i++) {
            if (sup.tv[i]) {
                if (sub.dims[i] < sup.dims[i]) return -1;
                if (sup.dims[i] == 0 && sub.dims[i] == 0 && PRIMITIVES.contains(sub.base[i])) return -1;
                if (direct != null && direct.args != null && sup.dims[i] == sub.dims[i]) {
                    int k = sup.owner.typeParams.indexOf(sup.base[i]);
                    if (k >= 0 && k < direct.args.size()) {
                        String arg = direct.args.get(k);
                        if (!sub.tv[i] && !arg.equals(sub.base[i]) && !arg.startsWith("?")) return -1;
                        if (arg.equals(sub.base[i])) exact++;
                    }
                }
            } else {
                if (sub.dims[i] != sup.dims[i] || !sub.base[i].equals(sup.base[i])) return -1;
                exact++;
            }
        }
        return exact;
    }

    /** Methods with this name that accept argc arguments, in the type and its project ancestors, nearest first, overridden ones removed. */
    static List<MethodInfo> find(Map<String, TypeInfo> byFqn, TypeInfo ti, String name, int argc, boolean skipSelf) {
        List<MethodInfo> out = new ArrayList<>();
        walk(byFqn, ti, t -> {
            if (skipSelf && t == ti) return;
            for (MethodInfo m : t.methods.getOrDefault(name, List.of())) if (m.accepts(argc)) out.add(m);
        });
        List<MethodInfo> res = new ArrayList<>();
        for (int i = 0; i < out.size(); i++) {
            boolean dropped = false;
            for (int j = 0; j < i && !dropped; j++) if (out.get(j).owner != out.get(i).owner && overrides(out.get(j), out.get(i), null) >= 0) dropped = true;
            if (!dropped) res.add(out.get(i));
        }
        return res;
    }

    static boolean hasName(Map<String, TypeInfo> byFqn, TypeInfo ti, String name) {
        boolean[] f = {false};
        walk(byFqn, ti, t -> { if (t.methods.containsKey(name)) f[0] = true; });
        return f[0];
    }

    static boolean externalSuperAnywhere(Map<String, TypeInfo> byFqn, TypeInfo ti) {
        boolean[] f = {false};
        walk(byFqn, ti, t -> { if (t.externalSuper) f[0] = true; });
        return f[0];
    }

    interface Visit { void at(TypeInfo t); }

    /** Breadth first over the type and its project ancestors. */
    static void walk(Map<String, TypeInfo> byFqn, TypeInfo start, Visit v) {
        Set<TypeInfo> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayDeque<TypeInfo> q = new ArrayDeque<>();
        q.add(start);
        seen.add(start);
        while (!q.isEmpty()) {
            TypeInfo t = q.poll();
            v.at(t);
            for (String s : t.projectSupers) {
                TypeInfo st = byFqn.get(s);
                if (st != null && seen.add(st)) q.add(st);
            }
        }
    }
}
