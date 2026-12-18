package io.codegraph.java.persistence;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.CallableDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.ArrayInitializerExpr;
import com.github.javaparser.ast.expr.AssignExpr;
import com.github.javaparser.ast.expr.BinaryExpr;
import com.github.javaparser.ast.expr.CastExpr;
import com.github.javaparser.ast.expr.ClassExpr;
import com.github.javaparser.ast.expr.EnclosedExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.MemberValuePair;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import com.github.javaparser.ast.expr.TextBlockLiteralExpr;
import com.github.javaparser.ast.expr.ThisExpr;
import com.github.javaparser.ast.nodeTypes.NodeWithAnnotations;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.ast.type.Type;
import io.codegraph.java.pipeline.ExtractionContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Name lookup over the parsed project: types by name, annotation values, constant strings, static types of simple expressions. */
final class Lookup {
    /** Marks a part of a string that is not known at extraction time. */
    static final char UNKNOWN = '\u0001';

    private static final Set<String> JAVA_LANG = Set.of("String", "Integer", "Long", "Short", "Byte", "Character", "Boolean", "Double", "Float", "Object", "Number");

    final ExtractionContext ctx;
    private final Map<String, List<String>> bySimple = new HashMap<>();
    private final IdentityHashMap<TypeDeclaration<?>, String> fqnByDecl = new IdentityHashMap<>();

    Lookup(ExtractionContext ctx) {
        this.ctx = ctx;
        for (Map.Entry<String, TypeDeclaration<?>> e : ctx.typesByFqn.entrySet()) {
            fqnByDecl.put(e.getValue(), e.getKey());
            bySimple.computeIfAbsent(e.getValue().getNameAsString(), k -> new ArrayList<>()).add(e.getKey());
        }
    }

    String fqnOf(TypeDeclaration<?> decl) { return fqnByDecl.get(decl); }

    TypeDeclaration<?> decl(String fqn) { return fqn == null ? null : ctx.typesByFqn.get(fqn); }

    // ---- annotations ----

    static AnnotationExpr annotation(NodeWithAnnotations<?> node, String... simpleNames) {
        for (AnnotationExpr a : node.getAnnotations()) {
            String n = a.getNameAsString();
            for (String s : simpleNames) if (n.equals(s) || n.endsWith("." + s)) return a;
        }
        return null;
    }

    static Expression attribute(AnnotationExpr a, String name) {
        if (a == null) return null;
        if (a.isSingleMemberAnnotationExpr()) return name.equals("value") ? a.asSingleMemberAnnotationExpr().getMemberValue() : null;
        if (a.isNormalAnnotationExpr()) {
            for (MemberValuePair p : a.asNormalAnnotationExpr().getPairs()) if (p.getNameAsString().equals(name)) return p.getValue();
        }
        return null;
    }

    /** Elements of an array-valued attribute, or the single value. */
    static List<Expression> elements(Expression e) {
        List<Expression> out = new ArrayList<>();
        if (e == null) return out;
        if (e instanceof ArrayInitializerExpr arr) out.addAll(arr.getValues());
        else out.add(e);
        return out;
    }

    /** Text of a string attribute, or null when absent, empty or not readable. */
    String stringAttribute(AnnotationExpr a, String name) {
        Expression e = attribute(a, name);
        if (e == null) return null;
        String s = evalString(e, a);
        if (s == null || s.indexOf(UNKNOWN) >= 0 || s.isBlank()) return null;
        return s;
    }

    /** True when an attribute is present but its string cannot be read. */
    boolean stringAttributeUnreadable(AnnotationExpr a, String name) {
        Expression e = attribute(a, name);
        if (e == null) return false;
        String s = evalString(e, a);
        return s == null || s.indexOf(UNKNOWN) >= 0;
    }

    static boolean boolAttribute(AnnotationExpr a, String name) {
        Expression e = attribute(a, name);
        return e != null && e.isBooleanLiteralExpr() && e.asBooleanLiteralExpr().getValue();
    }

    /** Last name part of an enum-like attribute value, for example InheritanceType.JOINED gives JOINED. */
    static String enumAttribute(AnnotationExpr a, String name) {
        Expression e = attribute(a, name);
        if (e == null) return null;
        if (e.isFieldAccessExpr()) return e.asFieldAccessExpr().getNameAsString();
        if (e.isNameExpr()) return e.asNameExpr().getNameAsString();
        return null;
    }

    // ---- types ----

    static CompilationUnit cuOf(Node n) { return n.findCompilationUnit().orElse(null); }

    /** Fully qualified name of a project type that a name means at a place in the source. Null when none or not sure. */
    String resolveType(String typeText, Node at) {
        if (typeText == null) return null;
        String name = typeText.replaceAll("<.*>", "").replace("[]", "").replace("...", "").trim();
        if (name.isEmpty()) return null;
        if (ctx.typesByFqn.containsKey(name)) return name;
        CompilationUnit cu = at == null ? null : cuOf(at);
        // Nested types of the enclosing types.
        if (at != null) {
            Optional<TypeDeclaration> enclosing = at instanceof TypeDeclaration ? Optional.of((TypeDeclaration) at) : at.findAncestor(TypeDeclaration.class);
            for (Node cur = enclosing.orElse(null); cur instanceof TypeDeclaration<?> td; cur = cur.findAncestor(TypeDeclaration.class).orElse(null)) {
                String outer = fqnByDecl.get(td);
                if (outer != null && ctx.typesByFqn.containsKey(outer + "." + name)) return outer + "." + name;
            }
        }
        if (cu != null) {
            String first = name.contains(".") ? name.substring(0, name.indexOf('.')) : name;
            for (ImportDeclaration imp : cu.getImports()) {
                if (imp.isAsterisk() || imp.isStatic()) continue;
                String in = imp.getNameAsString();
                if (in.endsWith("." + first) || in.equals(first)) {
                    String full = name.equals(first) ? in : in + name.substring(first.length());
                    if (ctx.typesByFqn.containsKey(full)) return full;
                }
            }
            String pkg = cu.getPackageDeclaration().map(p -> p.getNameAsString()).orElse("");
            String same = pkg.isEmpty() ? name : pkg + "." + name;
            if (ctx.typesByFqn.containsKey(same)) return same;
            for (ImportDeclaration imp : cu.getImports()) {
                if (!imp.isAsterisk() || imp.isStatic()) continue;
                String full = imp.getNameAsString() + "." + name;
                if (ctx.typesByFqn.containsKey(full)) return full;
            }
        }
        if (!name.contains(".")) {
            List<String> c = bySimple.get(name);
            if (c != null && c.size() == 1) return c.get(0);
        }
        return null;
    }

    /** Fully qualified text for a type that may be outside the project: a project type, java.lang type, import, or the source text. */
    String qualifiedText(String typeText, Node at) {
        String project = resolveType(typeText, at);
        if (project != null) return project;
        String name = typeText.replaceAll("<.*>", "").trim();
        if (name.contains(".")) return name;
        CompilationUnit cu = at == null ? null : cuOf(at);
        if (cu != null) {
            for (ImportDeclaration imp : cu.getImports()) {
                if (!imp.isAsterisk() && !imp.isStatic() && imp.getNameAsString().endsWith("." + name)) return imp.getNameAsString();
            }
        }
        if (JAVA_LANG.contains(name)) return "java.lang." + name;
        return name;
    }

    // ---- constant strings ----

    /**
     * Value of a string expression: literal, text block, concatenation, or a constant field of the project.
     * A part that cannot be read becomes the UNKNOWN mark. Returns null when nothing is readable.
     */
    String evalString(Expression e, Node at) { return eval(e, at, 0); }

    private String eval(Expression e, Node at, int depth) {
        if (e == null || depth > 8) return String.valueOf(UNKNOWN);
        if (e instanceof StringLiteralExpr s) return s.getValue();
        if (e instanceof TextBlockLiteralExpr t) return t.asString();
        if (e instanceof EnclosedExpr en) return eval(en.getInner(), at, depth + 1);
        if (e instanceof BinaryExpr b && b.getOperator() == BinaryExpr.Operator.PLUS) {
            return eval(b.getLeft(), at, depth + 1) + eval(b.getRight(), at, depth + 1);
        }
        if (e instanceof NameExpr n) {
            Expression init = constantInit(n.getNameAsString(), null, e);
            return init == null ? String.valueOf(UNKNOWN) : eval(init, init, depth + 1);
        }
        if (e instanceof FieldAccessExpr f) {
            Expression init = constantInit(f.getNameAsString(), f.getScope(), e);
            return init == null ? String.valueOf(UNKNOWN) : eval(init, init, depth + 1);
        }
        if (e.isCharLiteralExpr()) return e.asCharLiteralExpr().getValue();
        if (e.isIntegerLiteralExpr() || e.isLongLiteralExpr()) return e.toString();
        return String.valueOf(UNKNOWN);
    }

    /** Initializer of a final field (or of a local that is never reassigned) that a name means. Null when not sure. */
    private Expression constantInit(String name, Expression scope, Node at) {
        if (scope != null) {
            String typeName = scope.toString();
            String fqn = resolveType(typeName, at);
            if (fqn == null) return null;
            return fieldInit(ctx.typesByFqn.get(fqn), name);
        }
        Optional<CallableDeclaration> callable = at.findAncestor(CallableDeclaration.class);
        if (callable.isPresent()) {
            for (VariableDeclarator v : callable.get().findAll(VariableDeclarator.class)) {
                if (v.getNameAsString().equals(name) && v.getInitializer().isPresent() && !(v.getParentNode().orElse(null) instanceof FieldDeclaration)) {
                    boolean reassigned = callable.get().findAll(AssignExpr.class).stream()
                            .anyMatch(a -> a.getTarget().isNameExpr() && a.getTarget().asNameExpr().getNameAsString().equals(name));
                    return reassigned ? null : v.getInitializer().get();
                }
            }
        }
        for (Node cur = at.findAncestor(TypeDeclaration.class).orElse(null); cur instanceof TypeDeclaration<?> td; cur = cur.findAncestor(TypeDeclaration.class).orElse(null)) {
            Expression init = fieldInit(td, name);
            if (init != null) return init;
        }
        CompilationUnit cu = cuOf(at);
        if (cu != null) {
            for (ImportDeclaration imp : cu.getImports()) {
                if (!imp.isStatic()) continue;
                String full = imp.getNameAsString();
                String owner = imp.isAsterisk() ? full : full.contains(".") ? full.substring(0, full.lastIndexOf('.')) : full;
                String member = imp.isAsterisk() ? name : full.substring(full.lastIndexOf('.') + 1);
                if (!member.equals(name)) continue;
                Expression init = fieldInit(ctx.typesByFqn.get(owner), name);
                if (init != null) return init;
            }
        }
        return null;
    }

    private static Expression fieldInit(TypeDeclaration<?> td, String name) {
        if (td == null) return null;
        for (BodyDeclaration<?> m : td.getMembers()) {
            if (m instanceof FieldDeclaration f && (f.isFinal() || (td instanceof com.github.javaparser.ast.body.ClassOrInterfaceDeclaration c && c.isInterface()))) {
                for (VariableDeclarator v : f.getVariables()) {
                    if (v.getNameAsString().equals(name) && v.getInitializer().isPresent()) return v.getInitializer().get();
                }
            }
        }
        return null;
    }

    // ---- static type of simple expressions ----

    /**
     * Source text of the static type of an expression, from its declaration (parameter, local variable, field), a cast, or
     * "new X()". Null when not known. Tries the symbol solver first; a failure of the solver is not an error.
     */
    String typeTextOf(Expression e) {
        Expression x = e;
        while (x instanceof EnclosedExpr en) x = en.getInner();
        if (x instanceof CastExpr c) return c.getType().asString();
        if (x instanceof ObjectCreationExpr o) return o.getType().getNameWithScope();
        if (x instanceof NameExpr || x instanceof FieldAccessExpr) {
            String viaSolver = solverType(x);
            if (viaSolver != null) return viaSolver;
            String name = x instanceof NameExpr n ? n.getNameAsString() : ((FieldAccessExpr) x).getNameAsString();
            if (x instanceof FieldAccessExpr f && !(f.getScope() instanceof ThisExpr)) return null;
            return declaredType(name, x, x instanceof NameExpr);
        }
        return null;
    }

    private static String solverType(Expression x) {
        try {
            var t = x.calculateResolvedType();
            if (t.isReferenceType()) return t.asReferenceType().getQualifiedName();
        } catch (RuntimeException | StackOverflowError ex) {
            return null;
        }
        return null;
    }

    private String declaredType(String name, Node at, boolean allowLocal) {
        if (allowLocal) {
            Optional<CallableDeclaration> callable = at.findAncestor(CallableDeclaration.class);
            if (callable.isPresent()) {
                for (Object p : callable.get().getParameters()) {
                    Parameter par = (Parameter) p;
                    if (par.getNameAsString().equals(name)) return par.getType().asString();
                }
                String found = null;
                for (VariableDeclarator v : callable.get().findAll(VariableDeclarator.class)) {
                    if (!v.getNameAsString().equals(name) || v.getParentNode().orElse(null) instanceof FieldDeclaration) continue;
                    Type t = v.getType();
                    if (t.isVarType()) {
                        Expression init = v.getInitializer().orElse(null);
                        String guess = init instanceof ObjectCreationExpr o ? o.getType().getNameWithScope() : null;
                        if (guess == null) return null;
                        found = guess;
                    } else found = t.asString();
                }
                if (found != null) return found;
            }
        }
        for (Node cur = at.findAncestor(TypeDeclaration.class).orElse(null); cur instanceof TypeDeclaration<?> td; cur = cur.findAncestor(TypeDeclaration.class).orElse(null)) {
            for (BodyDeclaration<?> m : td.getMembers()) {
                if (m instanceof FieldDeclaration f) {
                    for (VariableDeclarator v : f.getVariables()) if (v.getNameAsString().equals(name)) return v.getType().asString();
                }
            }
        }
        return null;
    }

    /** Type argument text of a declared collection type: List&lt;Pet&gt; gives Pet. */
    static String firstTypeArgument(Type t) {
        if (t instanceof ClassOrInterfaceType c && c.getTypeArguments().isPresent() && !c.getTypeArguments().get().isEmpty()) {
            return c.getTypeArguments().get().get(0).asString();
        }
        return null;
    }

    /** The entity named by Entity.class, or null. */
    static String classLiteral(Expression e) {
        return e instanceof ClassExpr c ? c.getType().asString() : null;
    }
}
