package io.codegraph.java.core;

import io.codegraph.java.core.Info.MethodInfo;
import io.codegraph.java.core.Info.SuperRef;
import io.codegraph.java.core.Info.TypeInfo;
import io.codegraph.java.model.Graph;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Adds implements edges: implementing or overriding method to the nearest interface or super class method. */
final class ImplementsLinker {
    private ImplementsLinker() { }

    static int link(Graph graph, Map<String, TypeInfo> byFqn) {
        int added = 0;
        for (TypeInfo ti : byFqn.values()) {
            for (MethodInfo m : ti.allMethods) {
                if (m.isStatic || m.isPrivate) continue;
                for (SuperRef sr : ti.supers) {
                    List<MethodInfo> found = new ArrayList<>();
                    nearest(byFqn, sr, m, ti, found, new HashSet<>(), 0);
                    for (MethodInfo f : found) if (graph.addEdge(m.id, f.id, "implements")) added++;
                }
            }
        }
        return added;
    }

    private static void nearest(Map<String, TypeInfo> byFqn, SuperRef sr, MethodInfo m, TypeInfo sub, List<MethodInfo> out, Set<String> seen, int depth) {
        TypeInfo st = byFqn.get(sr.fqn);
        if (st == null || depth > 12 || !seen.add(sr.fqn)) return;
        MethodInfo best = null;
        int bestExact = -1;
        boolean tie = false;
        for (MethodInfo c : st.methods.getOrDefault(m.name, List.of())) {
            if (c.isStatic || c.isPrivate) continue;
            int e = Match.overrides(m, c, depth == 0 ? sr : null);
            if (e < 0) continue;
            if (e > bestExact) { best = c; bestExact = e; tie = false; }
            else if (e == bestExact) tie = true;
        }
        if (best != null && !tie) {
            // Two methods of the same type must not both claim one inexact super method.
            if (bestExact < best.n || depth > 0) {
                int rivals = 0;
                for (MethodInfo o : sub.methods.getOrDefault(m.name, List.of())) {
                    if (!o.isStatic && !o.isPrivate && Match.overrides(o, best, depth == 0 ? sr : null) >= 0) rivals++;
                }
                if (rivals > 1 && depth > 0) return;
                if (rivals > 1 && Match.overrides(m, best, depth == 0 ? sr : null) < best.n) return;
            }
            out.add(best);
            return;
        }
        if (tie) return;
        for (SuperRef next : st.supers) nearest(byFqn, next, m, sub, out, seen, depth + 1);
    }
}
