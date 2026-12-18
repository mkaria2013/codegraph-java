package io.codegraph.java.spring;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.EnumDeclaration;
import com.github.javaparser.ast.body.RecordDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import io.codegraph.java.pipeline.SourceUnit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Index of all project types. It finds a type by its name as written in source. It never guesses between two types. */
final class TypeIndex {
    /** All types, outer types before nested types. */
    final List<TypeDeclaration<?>> types = new ArrayList<>();
    private final Map<TypeDeclaration<?>, String> fqn = new IdentityHashMap<>();
    private final Map<TypeDeclaration<?>, Boolean> test = new IdentityHashMap<>();
    private final Map<String, TypeDeclaration<?>> byFqn = new HashMap<>();
    private final Map<String, List<TypeDeclaration<?>>> bySimple = new HashMap<>();

    TypeIndex(List<SourceUnit> units) {
        for (SourceUnit u : units) {
            CompilationUnit cu = u.cu();
            String pkg = cu.getPackageDeclaration().map(p -> p.getNameAsString()).orElse("");
            for (TypeDeclaration<?> t : cu.getTypes()) add(t, pkg.isEmpty() ? "" : pkg + ".", u.isTest());
        }
    }

    private void add(TypeDeclaration<?> t, String prefix, boolean isTest) {
        String name = prefix + t.getNameAsString();
        types.add(t);
        fqn.put(t, name);
        test.put(t, isTest);
        byFqn.putIfAbsent(name, t);
        bySimple.computeIfAbsent(t.getNameAsString(), k -> new ArrayList<>()).add(t);
        for (BodyDeclaration<?> m : t.getMembers()) {
            if (m instanceof TypeDeclaration<?> n) add(n, name + ".", isTest);
        }
    }

    String fqn(TypeDeclaration<?> t) { return fqn.get(t); }

    boolean isTestFile(TypeDeclaration<?> t) { return Boolean.TRUE.equals(test.get(t)); }

    String pkg(TypeDeclaration<?> t) {
        return t.findCompilationUnit().flatMap(c -> c.getPackageDeclaration()).map(p -> p.getNameAsString()).orElse("");
    }

    TypeDeclaration<?> outer(TypeDeclaration<?> t) {
        return t.getParentNode().filter(p -> p instanceof TypeDeclaration<?>).map(p -> (TypeDeclaration<?>) p).orElse(null);
    }

    static boolean isInterface(TypeDeclaration<?> t) {
        return t instanceof ClassOrInterfaceDeclaration c && c.isInterface();
    }

    /** Removes type arguments and spaces: {@code Map<String, List<X>>} gives {@code Map}. */
    static String erasure(String s) {
        StringBuilder b = new StringBuilder();
        int depth = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '<') depth++;
            else if (c == '>') depth--;
            else if (depth == 0 && !Character.isWhitespace(c)) b.append(c);
        }
        return b.toString();
    }

    static String lastSegment(String s) {
        String e = erasure(s);
        int i = e.lastIndexOf('.');
        return i < 0 ? e : e.substring(i + 1);
    }

    /** Names of the direct super types, as written in source (qualified when written qualified). */
    static List<String> superNames(TypeDeclaration<?> t) {
        List<String> out = new ArrayList<>();
        if (t instanceof ClassOrInterfaceDeclaration c) {
            for (ClassOrInterfaceType x : c.getExtendedTypes()) out.add(x.getNameWithScope());
            for (ClassOrInterfaceType x : c.getImplementedTypes()) out.add(x.getNameWithScope());
        } else if (t instanceof EnumDeclaration e) {
            for (ClassOrInterfaceType x : e.getImplementedTypes()) out.add(x.getNameWithScope());
        } else if (t instanceof RecordDeclaration r) {
            for (ClassOrInterfaceType x : r.getImplementedTypes()) out.add(x.getNameWithScope());
        }
        return out;
    }

    /** Direct super types that are project types. */
    List<TypeDeclaration<?>> supers(TypeDeclaration<?> t) {
        List<TypeDeclaration<?>> out = new ArrayList<>();
        for (String n : superNames(t)) {
            TypeDeclaration<?> r = resolve(n, t);
            if (r != null && r != t && !out.contains(r)) out.add(r);
        }
        return out;
    }

    /** All project super types, nearest first, each once. */
    List<TypeDeclaration<?>> allSupers(TypeDeclaration<?> t) {
        List<TypeDeclaration<?>> out = new ArrayList<>();
        Set<TypeDeclaration<?>> seen = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        seen.add(t);
        List<TypeDeclaration<?>> queue = new ArrayList<>(supers(t));
        for (int i = 0; i < queue.size() && i < 200; i++) {
            TypeDeclaration<?> s = queue.get(i);
            if (!seen.add(s)) continue;
            out.add(s);
            queue.addAll(supers(s));
        }
        return out;
    }

    /** Simple names of all super types (project or not), through project types. */
    Set<String> allSuperSimpleNames(TypeDeclaration<?> t) {
        Set<String> out = new LinkedHashSet<>();
        for (String n : superNames(t)) out.add(lastSegment(n));
        for (TypeDeclaration<?> s : allSupers(t)) for (String n : superNames(s)) out.add(lastSegment(n));
        return out;
    }

    /** Finds a project type by the name used inside {@code from}. Returns null when not found or not unique. */
    TypeDeclaration<?> resolve(String rawName, TypeDeclaration<?> from) {
        String name = erasure(rawName);
        if (name.isEmpty()) return null;
        TypeDeclaration<?> exact = byFqn.get(name);
        if (name.indexOf('.') >= 0) {
            if (exact != null) return exact;
            int i = name.indexOf('.');
            TypeDeclaration<?> head = resolve(name.substring(0, i), from);
            String rest = name.substring(i + 1);
            while (head != null && !rest.isEmpty()) {
                int j = rest.indexOf('.');
                String part = j < 0 ? rest : rest.substring(0, j);
                rest = j < 0 ? "" : rest.substring(j + 1);
                TypeDeclaration<?> next = null;
                for (BodyDeclaration<?> m : head.getMembers()) {
                    if (m instanceof TypeDeclaration<?> n && n.getNameAsString().equals(part)) next = n;
                }
                head = next;
            }
            return head;
        }
        for (TypeDeclaration<?> o = from; o != null; o = outer(o)) {
            if (o.getNameAsString().equals(name)) return o;
            for (BodyDeclaration<?> m : o.getMembers()) {
                if (m instanceof TypeDeclaration<?> n && n.getNameAsString().equals(name)) return n;
            }
        }
        List<TypeDeclaration<?>> cands = bySimple.get(name);
        if (cands == null) return null;
        String pkg = pkg(from);
        TypeDeclaration<?> samePkg = byFqn.get(pkg.isEmpty() ? name : pkg + "." + name);
        if (samePkg != null) return samePkg;
        CompilationUnit cu = from.findCompilationUnit().orElse(null);
        if (cu != null) {
            for (ImportDeclaration im : cu.getImports()) {
                if (im.isStatic()) continue;
                if (!im.isAsterisk() && lastSegment(im.getNameAsString()).equals(name)) {
                    TypeDeclaration<?> t = byFqn.get(im.getNameAsString());
                    if (t != null) return t;
                }
                if (im.isAsterisk()) {
                    TypeDeclaration<?> t = byFqn.get(im.getNameAsString() + "." + name);
                    if (t != null) return t;
                }
            }
        }
        // Several candidates and no import points to one: the name is not unique.
        return cands.size() == 1 ? cands.get(0) : null;
    }
}
