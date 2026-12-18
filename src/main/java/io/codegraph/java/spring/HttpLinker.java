package io.codegraph.java.spring;

import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.NameExpr;
import io.codegraph.java.model.GraphEdge;
import io.codegraph.java.pipeline.ExternalCall;
import io.codegraph.java.pipeline.ExtractionContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Adds {@code http} edges from HTTP client calls (Feign, RestTemplate, WebClient, RestClient) to controller methods.
 * An edge needs a constant path and exactly one matching route. In every other case the linker adds no edge.
 */
final class HttpLinker {
    /** One controller method with a route. verbs is empty when any verb is accepted. */
    record RouteEntry(String path, Set<String> verbs, String methodId) { }

    private static final Map<String, String> TEMPLATE_VERB = Map.ofEntries(
        Map.entry("getForObject", "GET"), Map.entry("getForEntity", "GET"),
        Map.entry("postForObject", "POST"), Map.entry("postForEntity", "POST"), Map.entry("postForLocation", "POST"),
        Map.entry("put", "PUT"), Map.entry("delete", "DELETE"), Map.entry("patchForObject", "PATCH"));
    private static final Map<String, String> FLUENT_VERB = Map.of(
        "get", "GET", "post", "POST", "put", "PUT", "delete", "DELETE", "patch", "PATCH");

    private final ExtractionContext ctx;
    private final TypeIndex idx;
    private final ConstEval eval;
    private final Mappings maps;
    private final List<RouteEntry> routes;

    HttpLinker(ExtractionContext ctx, TypeIndex idx, ConstEval eval, Mappings maps, List<RouteEntry> routes) {
        this.ctx = ctx; this.idx = idx; this.eval = eval; this.maps = maps; this.routes = routes;
    }

    void run() {
        if (routes.isEmpty()) return;
        linkFeign();
        linkExternalCalls();
    }

    // ---- Feign ----

    private void linkFeign() {
        Map<String, List<String>> callers = new HashMap<>();
        for (GraphEdge e : ctx.graph.edges()) {
            if (e.type().equals("calls")) callers.computeIfAbsent(e.to(), k -> new ArrayList<>()).add(e.from());
        }
        for (TypeDeclaration<?> t : idx.types) {
            if (!TypeIndex.isInterface(t) || Mappings.find(t, "FeignClient") == null) continue;
            String base = maps.feignPath(t);
            Mappings.Mapping classMap = maps.springClass(t);
            for (var member : t.getMembers()) {
                if (!(member instanceof MethodDeclaration m)) continue;
                Mappings.Mapping mm = maps.springMethod(m, t);
                String methodId = ctx.idOf(m);
                if (mm == null || methodId == null) continue;
                if (base == null || !mm.resolved() || (classMap != null && !classMap.resolved())) { ctx.count("httpUnresolvedPath", 1); continue; }
                String path = Mappings.join(Mappings.join(base, classMap == null ? "" : classMap.path()), mm.path());
                String verb = mm.verbs().size() == 1 ? mm.verbs().iterator().next() : null;
                RouteEntry target = match(path, verb);
                if (target == null) continue;
                add(methodId, target);
                for (String caller : callers.getOrDefault(methodId, List.of())) add(caller, target);
            }
        }
    }

    // ---- RestTemplate, WebClient, RestClient ----

    private void linkExternalCalls() {
        for (ExternalCall ec : ctx.externalCalls) {
            if (ec.callerId() == null || ec.receiverType() == null) continue;
            String recv = TypeIndex.lastSegment(ec.receiverType());
            MethodCallExpr call = ec.expr();
            Expression url = null;
            String verb = null;
            if (recv.equals("RestTemplate")) {
                if (ec.method().equals("exchange") || ec.method().equals("execute")) {
                    if (call.getArguments().size() < 2) continue;
                    Expression v = call.getArgument(1);
                    verb = v instanceof FieldAccessExpr f ? f.getNameAsString() : v instanceof NameExpr n ? n.getNameAsString() : null;
                    if (verb == null || !Set.of("GET", "POST", "PUT", "DELETE", "PATCH").contains(verb)) verb = null;
                } else if (TEMPLATE_VERB.containsKey(ec.method())) {
                    verb = TEMPLATE_VERB.get(ec.method());
                } else continue;
                if (call.getArguments().isEmpty()) continue;
                url = call.getArgument(0);
            } else if ((recv.equals("WebClient") || recv.equals("RestClient")) && FLUENT_VERB.containsKey(ec.method())) {
                verb = FLUENT_VERB.get(ec.method());
                var parent = call.getParentNode().orElse(null);
                if (!(parent instanceof MethodCallExpr uri) || !uri.getNameAsString().equals("uri")
                    || uri.getScope().orElse(null) != call || uri.getArguments().isEmpty()) continue;
                url = uri.getArgument(0);
            } else continue;
            TypeDeclaration<?> from = call.findAncestor(TypeDeclaration.class).map(x -> (TypeDeclaration<?>) x).orElse(null);
            if (from == null) continue;
            String raw = eval.eval(url, from, true);
            String path = raw == null ? null : toPath(raw);
            if (path == null) continue;
            RouteEntry target = match(path, verb);
            if (target != null) add(ec.callerId(), target);
        }
    }

    /**
     * Turns a URL text into a path. Returns null when the text has no usable constant start or the host is not the
     * same application (a host with a dot, except localhost).
     */
    private String toPath(String raw) {
        String s = raw.trim();
        if (s.startsWith(ConstEval.UNKNOWN)) return null;
        if (s.startsWith("http://") || s.startsWith("https://")) {
            int start = s.indexOf("//") + 2;
            int slash = s.indexOf('/', start);
            String host = slash < 0 ? s.substring(start) : s.substring(start, slash);
            int colon = host.indexOf(':');
            if (colon >= 0) host = host.substring(0, colon);
            if (host.isEmpty() || host.contains(ConstEval.UNKNOWN)) return null;
            if (host.contains(".") && !host.equals("localhost")) { ctx.count("httpExternalHost", 1); return null; }
            s = slash < 0 ? "/" : s.substring(slash);
        }
        if (!s.startsWith("/")) return null;
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        int h = s.indexOf('#');
        if (h >= 0) s = s.substring(0, h);
        return Mappings.normalize(s);
    }

    // ---- matching ----

    private static boolean isVar(String seg) { return seg.startsWith("{") && seg.endsWith("}"); }

    /** Returns the one route that matches, or null. Counts a call with no match and a call with several matches. */
    private RouteEntry match(String path, String verb) {
        String[] cs = path.substring(1).split("/", -1);
        List<RouteEntry> hits = new ArrayList<>();
        List<RouteEntry> exact = new ArrayList<>();
        for (RouteEntry r : routes) {
            if (verb != null && !r.verbs().isEmpty() && !r.verbs().contains(verb)) continue;
            String[] rs = r.path().substring(1).split("/", -1);
            if (rs.length != cs.length) continue;
            boolean ok = true;
            boolean same = true;
            for (int i = 0; i < cs.length && ok; i++) {
                boolean cv = isVar(cs[i]);
                boolean rv = isVar(rs[i]);
                if (cs[i].equals(rs[i])) continue;
                same = false;
                if (!rv) ok = false;                // literal route part needs the same literal
                else if (!cv && cs[i].isEmpty()) ok = false;
            }
            if (ok) { hits.add(r); if (same) exact.add(r); }
        }
        if (hits.size() == 1) return hits.get(0);
        if (hits.isEmpty()) { ctx.count("httpUnmatched", 1); return null; }
        if (exact.size() == 1) return exact.get(0);
        ctx.count("httpAmbiguous", 1);
        return null;
    }

    private void add(String from, RouteEntry target) {
        if (ctx.graph.hasNode(from) && ctx.graph.addEdge(from, target.methodId(), "http")) ctx.count("httpEdges", 1);
    }
}
