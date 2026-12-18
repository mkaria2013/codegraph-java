package io.codegraph.java.persistence;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.CallableDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.MethodCallExpr;
import io.codegraph.java.model.GraphEdge;
import io.codegraph.java.model.GraphNode;
import io.codegraph.java.pipeline.ExternalCall;
import io.codegraph.java.pipeline.ExtractionContext;
import io.codegraph.java.pipeline.Options;
import io.codegraph.java.pipeline.SourceUnit;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Test stand-in for CorePass. Parses Java text, fills the context (units, types, ids, nodes, external calls), then runs PersistencePass.
 * Ids use the source text of the parameter types.
 */
final class Harness {
    final ExtractionContext ctx = new ExtractionContext(new Options());
    private final Lookup lookup;

    Harness(Map<String, String> sources) {
        ParserConfiguration cfg = new ParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17);
        JavaParser parser = new JavaParser(cfg);
        for (Map.Entry<String, String> s : sources.entrySet()) {
            CompilationUnit cu = parser.parse(s.getValue()).getResult().orElseThrow();
            ctx.units.add(new SourceUnit(s.getKey(), cu, false));
            for (TypeDeclaration<?> td : cu.findAll(TypeDeclaration.class)) {
                String fqn = td.getFullyQualifiedName().orElseThrow();
                ctx.typesByFqn.put(fqn, td);
                ctx.typeFiles.put(td, s.getKey());
            }
        }
        for (TypeDeclaration<?> td : ctx.typesByFqn.values()) addNodes(td);
        lookup = new Lookup(ctx);
        for (TypeDeclaration<?> td : ctx.typesByFqn.values()) {
            for (MethodDeclaration m : td.getMethods()) {
                if (m.getBody().isEmpty()) continue;
                String caller = ctx.idOf(m);
                for (MethodCallExpr call : m.findAll(MethodCallExpr.class)) record(td, m, caller, call);
            }
        }
    }

    private static String pkg(CompilationUnit cu) { return cu.getPackageDeclaration().map(p -> p.getNameAsString()).orElse(""); }

    private void addNodes(TypeDeclaration<?> td) {
        String fqn = td.getFullyQualifiedName().orElseThrow();
        String file = ctx.typeFiles.get(td);
        ctx.declIds.put(td, fqn);
        int line = td.getName().getBegin().orElseThrow().line;
        ctx.graph.addNode(new GraphNode(fqn, td.getNameAsString(), fqn, pkg(td.findCompilationUnit().orElseThrow()), "Other", "Type", file, line, line));
        for (BodyDeclaration<?> b : td.getMembers()) {
            if (b instanceof MethodDeclaration m) {
                String params = m.getParameters().stream().map(p -> p.getType().asString()).collect(Collectors.joining(","));
                String id = fqn + "." + m.getNameAsString() + "(" + params + ")";
                ctx.declIds.put(m, id);
                int l = m.getName().getBegin().orElseThrow().line;
                ctx.graph.addNode(new GraphNode(id, m.getNameAsString(), fqn, "", "Other", "Method", file, l, l));
            } else if (b instanceof FieldDeclaration f) {
                for (VariableDeclarator v : f.getVariables()) ctx.declIds.put(v, fqn + "." + v.getNameAsString());
            }
        }
    }

    private void record(TypeDeclaration<?> owner, CallableDeclaration<?> caller, String callerId, MethodCallExpr call) {
        String typeText = null;
        if (call.getScope().isPresent()) {
            var scope = call.getScope().get();
            if (scope.isNameExpr()) {
                String name = scope.asNameExpr().getNameAsString();
                for (var p : caller.getParameters()) if (p.getNameAsString().equals(name)) typeText = p.getType().asString();
                if (typeText == null) {
                    for (var v : caller.findAll(VariableDeclarator.class)) if (v.getNameAsString().equals(name) && !(v.getParentNode().orElse(null) instanceof FieldDeclaration)) typeText = v.getType().asString();
                }
                if (typeText == null) {
                    for (var fd : owner.getFields()) for (var v : fd.getVariables()) if (v.getNameAsString().equals(name)) typeText = v.getType().asString();
                }
            } else if (scope.isObjectCreationExpr()) {
                typeText = scope.asObjectCreationExpr().getType().getNameWithScope();
            } else if (scope.isMethodCallExpr()) {
                // chain: use the type of the root receiver of withX calls only when it is a creation
                var root = scope;
                while (root.isMethodCallExpr() && root.asMethodCallExpr().getScope().isPresent()) root = root.asMethodCallExpr().getScope().get();
                if (root.isObjectCreationExpr()) typeText = root.asObjectCreationExpr().getType().getNameWithScope();
            }
        }
        if (typeText == null) return;
        String project = lookup.resolveType(typeText, call);
        if (project != null) {
            TypeDeclaration<?> td = ctx.typesByFqn.get(project);
            boolean declared = td.getMethodsByName(call.getNameAsString()).stream().anyMatch(m -> m.getParameters().size() == call.getArguments().size());
            if (!declared) ctx.externalCalls.add(new ExternalCall(callerId, project, true, call.getNameAsString(), call.getArguments().size(), call));
            return;
        }
        String qualified = lookup.qualifiedText(typeText, call);
        if (qualified.startsWith("java.") && !qualified.startsWith("java.sql.")) return;
        ctx.externalCalls.add(new ExternalCall(callerId, qualified, false, call.getNameAsString(), call.getArguments().size(), call));
    }

    Harness run() {
        try {
            new PersistencePass().run(ctx);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return this;
    }

    static Harness of(String... fileAndText) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < fileAndText.length; i += 2) m.put(fileAndText[i], fileAndText[i + 1]);
        return new Harness(m).run();
    }

    /** Edges as text "from -> to [type]" with method ids cut at the parenthesis. */
    java.util.Set<String> edges(String type) {
        java.util.Set<String> out = new TreeSet<>();
        for (GraphEdge e : ctx.graph.edges()) if (e.type().equals(type)) out.add(cut(e.from()) + " -> " + cut(e.to()));
        return out;
    }

    private static String cut(String id) {
        int p = id.indexOf('(');
        return p < 0 || id.startsWith("table:") ? id : id.substring(0, p);
    }

    long stat(String key) { return ctx.stats.getOrDefault(key, 0L); }
}
