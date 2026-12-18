package io.codegraph.java.core;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.CallableDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.nodeTypes.NodeWithTypeParameters;
import com.github.javaparser.ast.type.ArrayType;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.ast.type.IntersectionType;
import com.github.javaparser.ast.type.PrimitiveType;
import com.github.javaparser.ast.type.Type;
import com.github.javaparser.ast.type.TypeParameter;
import com.github.javaparser.ast.type.UnionType;
import com.github.javaparser.ast.type.VarType;
import com.github.javaparser.ast.type.VoidType;
import com.github.javaparser.ast.type.WildcardType;
import io.codegraph.java.core.Info.TypeInfo;
import io.codegraph.java.core.Info.UnitInfo;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** Resolves type names by Java scope rules (nested types, imports, package, java.lang) and renders types for node ids. */
final class Names {
    private static final String NONE = "\0";

    final Map<String, TypeInfo> byFqn;
    final IdentityHashMap<TypeDeclaration<?>, TypeInfo> byDecl;
    final IdentityHashMap<CompilationUnit, UnitInfo> units;
    private final ConcurrentHashMap<String, Boolean> jdk = new ConcurrentHashMap<>();
    /** False while the super types are not known. Results are not cached then. */
    volatile boolean complete;

    Names(Map<String, TypeInfo> byFqn, IdentityHashMap<TypeDeclaration<?>, TypeInfo> byDecl, IdentityHashMap<CompilationUnit, UnitInfo> units) {
        this.byFqn = byFqn; this.byDecl = byDecl; this.units = units;
    }

    /** Fully qualified name for a simple or dotted name seen at ctx, or null when the type is unknown. */
    String resolve(String name, Node ctx) {
        int dot = name.indexOf('.');
        String first = dot < 0 ? name : name.substring(0, dot);
        String rest = dot < 0 ? "" : name.substring(dot);
        String base = resolveSimple(first, ctx);
        if (base != null) return base + rest;
        if (dot > 0 && Character.isLowerCase(first.charAt(0))) return name;
        return null;
    }

    private String resolveSimple(String first, Node ctx) {
        Node n = ctx;
        CompilationUnit cu = null;
        while (n != null) {
            if (n instanceof TypeDeclaration<?> td) {
                TypeInfo ti = byDecl.get(td);
                if (ti != null) {
                    if (ti.decl.getNameAsString().equals(first)) return ti.fqn;
                    String m = memberType(ti, first, 0);
                    if (m != null) return m;
                }
            }
            if (n instanceof CompilationUnit c) { cu = c; break; }
            n = n.getParentNode().orElse(null);
        }
        if (cu == null) return null;
        UnitInfo ui = units.get(cu);
        return ui == null ? null : inUnit(ui, first);
    }

    private String memberType(TypeInfo ti, String name, int depth) {
        String m = ti.memberTypes.get(name);
        if (m != null || depth > 6 || !complete) return m;
        for (String s : ti.projectSupers) {
            TypeInfo st = byFqn.get(s);
            if (st != null && st != ti) {
                String r = memberType(st, name, depth + 1);
                if (r != null) return r;
            }
        }
        return null;
    }

    private String inUnit(UnitInfo ui, String name) {
        String c = ui.cache.get(name);
        if (c != null) return c == NONE ? null : c;
        String r = computeInUnit(ui, name);
        if (complete) ui.cache.put(name, r == null ? NONE : r);
        return r;
    }

    private String computeInUnit(UnitInfo ui, String name) {
        String s = ui.singles.get(name);
        if (s != null) return s;
        String same = ui.pkg.isEmpty() ? name : ui.pkg + "." + name;
        if (byFqn.containsKey(same)) return same;
        for (String w : ui.wildcards) {
            String cand = w + "." + name;
            if (byFqn.containsKey(cand)) return cand;
        }
        if (Character.isUpperCase(name.charAt(0))) {
            for (String w : ui.wildcards) {
                if ((w.startsWith("java.") || w.startsWith("javax.")) && jdkClass(w + "." + name)) return w + "." + name;
            }
            if (jdkClass("java.lang." + name)) return "java.lang." + name;
        }
        return null;
    }

    boolean jdkClass(String fqn) {
        return jdk.computeIfAbsent(fqn, f -> {
            try {
                Class.forName(f, false, ClassLoader.getPlatformClassLoader());
                return true;
            } catch (Throwable e) {
                return false;
            }
        });
    }

    /** True when name is a type variable of a method or type around ctx. */
    boolean isTypeVar(String name, Node ctx) {
        Node n = ctx;
        while (n != null) {
            if (n instanceof CallableDeclaration<?> cd) {
                for (TypeParameter tp : cd.getTypeParameters()) if (tp.getNameAsString().equals(name)) return true;
            }
            if (n instanceof NodeWithTypeParameters<?> nt && !(n instanceof CallableDeclaration)) {
                for (TypeParameter tp : nt.getTypeParameters()) if (tp.getNameAsString().equals(name)) return true;
            }
            n = n.getParentNode().orElse(null);
        }
        return false;
    }

    /** Type text for node ids. Fully qualified when known, else source text. No spaces. */
    String render(Type t, Node ctx) { return render(t, ctx, true); }

    /** Same as render, without type arguments. */
    String erased(Type t, Node ctx) { return render(t, ctx, false); }

    private String render(Type t, Node ctx, boolean args) {
        if (t instanceof PrimitiveType p) return p.getType().asString();
        if (t instanceof VoidType) return "void";
        if (t instanceof ArrayType a) return render(a.getComponentType(), ctx, args) + "[]";
        if (t instanceof ClassOrInterfaceType c) {
            String nm = c.getNameWithScope();
            String base;
            if (c.getScope().isEmpty() && isTypeVar(nm, ctx)) base = nm;
            else {
                base = resolve(nm, ctx);
                if (base == null) base = nm;
            }
            if (args && c.getTypeArguments().isPresent()) {
                List<Type> ta = c.getTypeArguments().get();
                if (!ta.isEmpty()) base += "<" + ta.stream().map(x -> render(x, ctx, true)).collect(Collectors.joining(",")) + ">";
            }
            return base;
        }
        if (t instanceof WildcardType w) {
            if (w.getExtendedType().isPresent()) return "?extends:" + render(w.getExtendedType().get(), ctx, args);
            if (w.getSuperType().isPresent()) return "?super:" + render(w.getSuperType().get(), ctx, args);
            return "?";
        }
        if (t instanceof IntersectionType it) return it.getElements().stream().map(x -> render(x, ctx, args)).collect(Collectors.joining("&"));
        if (t instanceof UnionType ut) return ut.getElements().stream().map(x -> render(x, ctx, args)).collect(Collectors.joining("|"));
        if (t instanceof VarType) return "var";
        return t.asString().replace(" ", "");
    }
}
