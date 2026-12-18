package io.codegraph.java.spring;

import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.ArrayInitializerExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.MemberValuePair;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.NormalAnnotationExpr;
import com.github.javaparser.ast.expr.SingleMemberAnnotationExpr;
import com.github.javaparser.ast.nodeTypes.NodeWithAnnotations;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reads Spring MVC and JAX-RS mapping annotations by name. */
final class Mappings {
    /** path is null when the path is not a constant. verbs is empty when the mapping accepts any verb. */
    record Mapping(String path, Set<String> verbs, String why) {
        boolean resolved() { return path != null; }
    }

    private static final Map<String, String> SPRING_VERB = Map.of(
        "GetMapping", "GET", "PostMapping", "POST", "PutMapping", "PUT", "DeleteMapping", "DELETE", "PatchMapping", "PATCH");
    private static final Set<String> JAX_VERBS = Set.of("GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS");

    private final ConstEval eval;
    /** Reason of the last unresolved path (kind: expression text), or null. Read right after a path call. */
    private String why;

    Mappings(ConstEval eval) { this.eval = eval; }

    private static String abbreviate(String s) { return s.length() > 60 ? s.substring(0, 60) : s; }

    static String simple(AnnotationExpr a) { return a.getName().getIdentifier(); }

    static AnnotationExpr find(NodeWithAnnotations<?> n, String name) {
        for (AnnotationExpr a : n.getAnnotations()) if (simple(a).equals(name)) return a;
        return null;
    }

    /** Value of an annotation attribute. A single member annotation counts as {@code value}. */
    static Expression attr(AnnotationExpr a, String... names) {
        if (a instanceof SingleMemberAnnotationExpr s) {
            for (String n : names) if (n.equals("value")) return s.getMemberValue();
            return null;
        }
        if (a instanceof NormalAnnotationExpr nx) {
            for (MemberValuePair p : nx.getPairs()) {
                for (String n : names) if (p.getNameAsString().equals(n)) return p.getValue();
            }
        }
        return null;
    }

    /** Path attribute. No attribute or an empty array gives "". A value that is not a constant gives null. */
    private String path(AnnotationExpr a, TypeDeclaration<?> ctx, String... names) {
        why = null;
        Expression e = attr(a, names);
        if (e == null) return "";
        if (e instanceof ArrayInitializerExpr arr) {
            if (arr.getValues().isEmpty()) return "";
            e = arr.getValues().get(0);
        }
        String v = eval.eval(e, ctx, false);
        if (v == null) { why = "notConstant: " + abbreviate(e.toString()); return null; }
        if (v.contains("${") || v.contains("#{")) { why = "placeholder: " + abbreviate(v); return null; }
        return v;
    }

    private static Set<String> springVerbs(AnnotationExpr a) {
        Set<String> out = new LinkedHashSet<>();
        String v = SPRING_VERB.get(simple(a));
        if (v != null) { out.add(v); return out; }
        Expression m = attr(a, "method");
        if (m == null) return out;
        List<Expression> items = m instanceof ArrayInitializerExpr arr ? arr.getValues() : List.of(m);
        for (Expression x : items) {
            if (x instanceof FieldAccessExpr f) out.add(f.getNameAsString());
            else if (x instanceof NameExpr n) out.add(n.getNameAsString());
        }
        return out;
    }

    /** Method level Spring mapping, or null when the method has none. */
    Mapping springMethod(MethodDeclaration m, TypeDeclaration<?> ctx) {
        for (AnnotationExpr a : m.getAnnotations()) {
            String n = simple(a);
            if (n.equals("RequestMapping") || SPRING_VERB.containsKey(n)) {
                return new Mapping(path(a, ctx, "value", "path"), springVerbs(a), why);
            }
        }
        return null;
    }

    private static final Map<String, String> MICRONAUT_VERB = Map.of(
        "Get", "GET", "Post", "POST", "Put", "PUT", "Delete", "DELETE", "Patch", "PATCH", "Head", "HEAD", "Options", "OPTIONS");

    /** Micronaut method mapping (@Get, @Post ... with value or uri), or null when the method has none. */
    Mapping micronautMethod(MethodDeclaration m, TypeDeclaration<?> ctx) {
        for (AnnotationExpr a : m.getAnnotations()) {
            String verb = MICRONAUT_VERB.get(simple(a));
            if (verb == null) continue;
            Set<String> verbs = new LinkedHashSet<>();
            verbs.add(verb);
            String p = attr(a, "value") != null ? path(a, ctx, "value") : path(a, ctx, "uri");
            return new Mapping(p, verbs, why);
        }
        return null;
    }

    /** Micronaut class path: the value of {@code @Controller("/path")}. Null when the class has no @Controller. */
    Mapping micronautClass(TypeDeclaration<?> t) {
        AnnotationExpr a = find(t, "Controller");
        return a == null ? null : new Mapping(path(a, t, "value"), Set.of(), why);
    }

    /** Class level {@code @RequestMapping}, or null. */
    Mapping springClass(TypeDeclaration<?> t) {
        AnnotationExpr a = find(t, "RequestMapping");
        return a == null ? null : new Mapping(path(a, t, "value", "path"), springVerbs(a), why);
    }

    /** JAX-RS method: needs a verb annotation. {@code @Path} is optional. */
    Mapping jaxMethod(MethodDeclaration m, TypeDeclaration<?> ctx) {
        Set<String> verbs = new LinkedHashSet<>();
        for (AnnotationExpr a : m.getAnnotations()) if (JAX_VERBS.contains(simple(a))) verbs.add(simple(a));
        if (verbs.isEmpty()) return null;
        AnnotationExpr p = find(m, "Path");
        return new Mapping(p == null ? "" : path(p, ctx, "value"), verbs, why);
    }

    /** JAX-RS sub-resource locator: a method with {@code @Path} and no verb annotation. Null for other methods. */
    Mapping jaxLocator(MethodDeclaration m, TypeDeclaration<?> ctx) {
        AnnotationExpr p = find(m, "Path");
        if (p == null) return null;
        for (AnnotationExpr a : m.getAnnotations()) if (JAX_VERBS.contains(simple(a))) return null;
        return new Mapping(path(p, ctx, "value"), Set.of(), why);
    }

    Mapping jaxClass(TypeDeclaration<?> t) {
        AnnotationExpr p = find(t, "Path");
        return p == null ? null : new Mapping(path(p, t, "value"), Set.of(), why);
    }

    /** Spring Cloud OpenFeign: the {@code path} attribute of {@code @FeignClient}. */
    String feignPath(TypeDeclaration<?> t) {
        AnnotationExpr a = find(t, "FeignClient");
        return a == null ? "" : path(a, t, "path");
    }

    /** Joins two path parts. Result starts with "/", has no double slash and no trailing slash (except the root). */
    static String join(String a, String b) {
        return normalize((a == null ? "" : a) + "/" + (b == null ? "" : b));
    }

    static String normalize(String p) {
        String v = p.trim().replace('\\', '/');
        if (!v.startsWith("/")) v = "/" + v;
        while (v.contains("//")) v = v.replace("//", "/");
        return v.length() > 1 && v.endsWith("/") ? v.substring(0, v.length() - 1) : v;
    }
}
