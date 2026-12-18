package io.codegraph.java.core;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.type.Type;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Plain data holders for the core pass. Built once on one thread, then read by many threads. */
final class Info {
    private Info() { }

    /** Imports and package of one file. */
    static final class UnitInfo {
        final CompilationUnit cu;
        final String pkg;
        final Map<String, String> singles = new HashMap<>();
        final List<String> wildcards = new ArrayList<>();
        final Map<String, List<String>> staticSingles = new HashMap<>();
        final List<String> staticWildcards = new ArrayList<>();
        final ConcurrentHashMap<String, String> cache = new ConcurrentHashMap<>();

        UnitInfo(CompilationUnit cu, String pkg) { this.cu = cu; this.pkg = pkg; }
    }

    /** A variable-like declaration: field, record component, local, parameter. */
    record VarRef(Type type, Node ctx, Expression init) { }

    /** A super type as written in the extends or implements clause. */
    static final class SuperRef {
        final String fqn;
        final List<String> args;   // erased type arguments as rendered, or null when raw
        SuperRef(String fqn, List<String> args) { this.fqn = fqn; this.args = args; }
    }

    static final class MethodInfo {
        MethodDeclaration decl;
        TypeInfo owner;
        String id;
        String name;
        int n;
        boolean varargs, isStatic, isPrivate;
        String[] base;      // erased element type per parameter
        int[] dims;         // array dimensions per parameter (varargs adds one)
        boolean[] tv;       // true when the element type is a type variable

        boolean accepts(int argc) { return n == argc || (varargs && argc >= n - 1); }
    }

    static final class CtorInfo {
        ConstructorDeclaration decl;   // null for a compact record constructor
        Node node;
        String id;
        int n;
        boolean varargs;

        boolean accepts(int argc) { return n == argc || (varargs && argc >= n - 1); }
    }

    static final class TypeInfo {
        final TypeDeclaration<?> decl;
        final String fqn;
        final String pkg;
        final UnitInfo unit;
        final TypeInfo outer;
        final boolean test;
        final boolean isRecord, isEnum, isInterface;
        final Map<String, String> memberTypes = new HashMap<>();
        final Map<String, List<MethodInfo>> methods = new HashMap<>();
        final List<MethodInfo> allMethods = new ArrayList<>();
        final List<CtorInfo> ctors = new ArrayList<>();
        final Map<String, VarRef> fields = new HashMap<>();
        final List<String> typeParams = new ArrayList<>();
        final List<SuperRef> supers = new ArrayList<>();
        final List<String> projectSupers = new ArrayList<>();
        boolean externalSuper;
        final Set<String> recordComponents = new HashSet<>();
        // Lombok
        final Set<String> lombokNames = new HashSet<>();
        boolean lombokLog, lombokCtor, lombokBuilder;

        TypeInfo(TypeDeclaration<?> decl, String fqn, String pkg, UnitInfo unit, TypeInfo outer, boolean test,
                 boolean isRecord, boolean isEnum, boolean isInterface) {
            this.decl = decl; this.fqn = fqn; this.pkg = pkg; this.unit = unit; this.outer = outer; this.test = test;
            this.isRecord = isRecord; this.isEnum = isEnum; this.isInterface = isInterface;
        }
    }
}
