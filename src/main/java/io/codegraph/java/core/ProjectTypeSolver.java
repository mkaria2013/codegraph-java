package io.codegraph.java.core;

import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.resolution.declarations.ResolvedReferenceTypeDeclaration;
import com.github.javaparser.resolution.model.SymbolReference;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import io.codegraph.java.core.Info.TypeInfo;

import java.util.HashMap;
import java.util.Map;

/** Type solver over the already parsed project types. One instance per thread. */
final class ProjectTypeSolver implements TypeSolver {
    private TypeSolver parent;
    private final Map<String, TypeInfo> byFqn;
    private final Map<String, SymbolReference<ResolvedReferenceTypeDeclaration>> cache = new HashMap<>();

    ProjectTypeSolver(Map<String, TypeInfo> byFqn) { this.byFqn = byFqn; }

    @Override public TypeSolver getParent() { return parent; }
    @Override public void setParent(TypeSolver parent) { this.parent = parent; }

    @Override public SymbolReference<ResolvedReferenceTypeDeclaration> tryToSolveType(String name) {
        SymbolReference<ResolvedReferenceTypeDeclaration> c = cache.get(name);
        if (c != null) return c;
        TypeInfo ti = byFqn.get(name);
        SymbolReference<ResolvedReferenceTypeDeclaration> r;
        if (ti == null) r = SymbolReference.unsolved();
        else r = SymbolReference.solved(JavaParserFacade.get(getRoot()).getTypeDeclaration(ti.decl));
        cache.put(name, r);
        return r;
    }
}
