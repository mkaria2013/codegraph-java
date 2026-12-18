package io.codegraph.java.core;

import com.github.javaparser.Position;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.Modifier;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.body.AnnotationDeclaration;
import com.github.javaparser.ast.body.AnnotationMemberDeclaration;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.CallableDeclaration;
import com.github.javaparser.ast.body.CompactConstructorDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.EnumConstantDeclaration;
import com.github.javaparser.ast.body.EnumDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.RecordDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.nodeTypes.NodeWithAnnotations;
import com.github.javaparser.ast.nodeTypes.NodeWithModifiers;
import com.github.javaparser.ast.nodeTypes.NodeWithTypeParameters;
import com.github.javaparser.ast.type.ArrayType;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.ast.type.Type;
import com.github.javaparser.ast.type.TypeParameter;
import io.codegraph.java.core.Info.CtorInfo;
import io.codegraph.java.core.Info.MethodInfo;
import io.codegraph.java.core.Info.SuperRef;
import io.codegraph.java.core.Info.TypeInfo;
import io.codegraph.java.core.Info.UnitInfo;
import io.codegraph.java.core.Info.VarRef;
import io.codegraph.java.model.GraphNode;
import io.codegraph.java.pipeline.ExtractionContext;
import io.codegraph.java.pipeline.SourceUnit;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Builds nodes, contains edges and the lookup tables. Runs on one thread. */
final class Indexer {
    static final Set<String> TEST_ANNOTATIONS = Set.of("Test", "ParameterizedTest", "RepeatedTest", "TestFactory", "TestTemplate");

    final ExtractionContext ctx;
    final Map<String, TypeInfo> byFqn = new LinkedHashMap<>();
    final IdentityHashMap<TypeDeclaration<?>, TypeInfo> byDecl = new IdentityHashMap<>();
    final IdentityHashMap<CompilationUnit, UnitInfo> units = new IdentityHashMap<>();
    final Names names = new Names(byFqn, byDecl, units);
    private final IdentityHashMap<CompilationUnit, Text.Source> sources = new IdentityHashMap<>();
    private final List<TypeInfo> order = new ArrayList<>();

    Indexer(ExtractionContext ctx) { this.ctx = ctx; }

    /** Step 1: register all types of all files (so that names resolve across files). */
    void registerTypes(SourceUnit u, String text) {
        CompilationUnit cu = u.cu();
        String pkg = cu.getPackageDeclaration().map(p -> p.getNameAsString()).orElse("");
        UnitInfo ui = new UnitInfo(cu, pkg);
        for (ImportDeclaration imp : cu.getImports()) {
            String n = imp.getNameAsString();
            if (imp.isStatic()) {
                if (imp.isAsterisk()) ui.staticWildcards.add(n);
                else {
                    int d = n.lastIndexOf('.');
                    if (d > 0) ui.staticSingles.computeIfAbsent(n.substring(d + 1), k -> new ArrayList<>()).add(n.substring(0, d));
                }
            } else if (imp.isAsterisk()) ui.wildcards.add(n);
            else ui.singles.put(n.substring(n.lastIndexOf('.') + 1), n);
        }
        units.put(cu, ui);
        Text.Source src = new Text.Source(text);
        sources.put(cu, src);
        for (TypeDeclaration<?> td : cu.getTypes()) registerType(td, null, ui, src, u);
    }

    private void registerType(TypeDeclaration<?> td, TypeInfo outer, UnitInfo ui, Text.Source src, SourceUnit u) {
        String name = td.getNameAsString();
        String fqn = outer != null ? outer.fqn + "." + name : (ui.pkg.isEmpty() ? name : ui.pkg + "." + name);
        if (byFqn.containsKey(fqn)) {
            ctx.count("typesDuplicate", 1);
            ctx.warn("Duplicate type " + fqn + " in " + u.relPath() + ". The first one is used.");
            return;
        }
        boolean test = u.isTest() || (outer != null && outer.test) || hasTestMethods(td);
        TypeInfo ti = new TypeInfo(td, fqn, ui.pkg, ui, outer, test, td instanceof RecordDeclaration, td instanceof EnumDeclaration,
                td instanceof com.github.javaparser.ast.body.ClassOrInterfaceDeclaration c && c.isInterface());
        byFqn.put(fqn, ti);
        byDecl.put(td, ti);
        order.add(ti);
        ctx.typesByFqn.put(fqn, td);
        ctx.typeFiles.put(td, u.relPath());
        ctx.declIds.put(td, fqn);
        if (outer != null) outer.memberTypes.put(name, fqn);
        if (td instanceof NodeWithTypeParameters<?> nt) for (TypeParameter tp : nt.getTypeParameters()) ti.typeParams.add(tp.getNameAsString());
        GraphNode g = new GraphNode(fqn, name, fqn, ui.pkg, test ? "Test" : "Other", td instanceof EnumDeclaration ? "Enum" : "Type",
                u.relPath(), startLine(td), endLine(td));
        g.summary = Text.summary(td);
        g.hash = Text.hash(src, td);
        ctx.graph.addNode(g);
        if (outer != null) ctx.graph.addEdge(outer.fqn, fqn, "contains");
        for (BodyDeclaration<?> m : td.getMembers()) {
            if (m instanceof TypeDeclaration<?> nested) registerType(nested, ti, ui, src, u);
        }
    }

    static boolean hasTestMethods(TypeDeclaration<?> td) {
        for (BodyDeclaration<?> m : td.getMembers()) {
            if (m instanceof MethodDeclaration md) {
                for (AnnotationExpr a : md.getAnnotations()) if (TEST_ANNOTATIONS.contains(simple(a.getNameAsString()))) return true;
            }
        }
        return false;
    }

    static String simple(String n) { return n.substring(n.lastIndexOf('.') + 1); }

    /** Step 2: super types and Lombok facts. Needs all types registered. */
    void resolveSupers() {
        for (TypeInfo ti : order) {
            TypeDeclaration<?> td = ti.decl;
            List<ClassOrInterfaceType> sup = new ArrayList<>();
            if (td instanceof com.github.javaparser.ast.body.ClassOrInterfaceDeclaration c) { sup.addAll(c.getExtendedTypes()); sup.addAll(c.getImplementedTypes()); }
            else if (td instanceof EnumDeclaration e) sup.addAll(e.getImplementedTypes());
            else if (td instanceof RecordDeclaration r) sup.addAll(r.getImplementedTypes());
            Node ctxNode = td.getParentNode().orElse(td);
            for (ClassOrInterfaceType st : sup) {
                String fqn = names.resolve(st.getNameWithScope(), ctxNode);
                List<String> args = null;
                if (st.getTypeArguments().isPresent() && !st.getTypeArguments().get().isEmpty()) {
                    args = new ArrayList<>();
                    for (Type a : st.getTypeArguments().get()) args.add(names.erased(a, td));
                }
                if (fqn != null && byFqn.containsKey(fqn)) {
                    ti.supers.add(new SuperRef(fqn, args));
                    ti.projectSupers.add(fqn);
                } else ti.externalSuper = true;
            }
        }
        names.complete = true;
        for (TypeInfo ti : order) Lombok.scan(ti);
    }

    /** Step 3: members. */
    void indexMembers() {
        for (TypeInfo ti : order) indexTypeMembers(ti);
    }

    private void indexTypeMembers(TypeInfo ti) {
        TypeDeclaration<?> td = ti.decl;
        Text.Source src = sources.get(ti.unit.cu);
        String file = ctx.typeFiles.get(td);
        String layer = ti.test ? "Test" : "Other";
        if (td instanceof EnumDeclaration ed) {
            for (EnumConstantDeclaration ec : ed.getEntries()) {
                String id = ti.fqn + "." + ec.getNameAsString();
                GraphNode g = new GraphNode(id, ec.getNameAsString(), ti.fqn, ti.pkg, layer, "EnumMember", file, startLine(ec), endLine(ec));
                g.summary = Text.summary(ec);
                g.hash = Text.hash(src, ec);
                add(ti, ec, g);
            }
        }
        if (td instanceof RecordDeclaration rd) {
            for (Parameter p : rd.getParameters()) {
                String id = ti.fqn + "." + p.getNameAsString();
                GraphNode g = new GraphNode(id, p.getNameAsString(), ti.fqn, ti.pkg, layer, "Property", file, startLine(p), endLine(p));
                g.hash = Text.hash(src, p);
                add(ti, p, g);
                ti.fields.put(p.getNameAsString(), new VarRef(p.getType(), p, null));
                ti.recordComponents.add(p.getNameAsString());
            }
        }
        boolean iface = ti.isInterface || td instanceof AnnotationDeclaration;
        for (BodyDeclaration<?> m : td.getMembers()) {
            if (m instanceof FieldDeclaration fd) {
                boolean constant = iface || (fd.isStatic() && fd.isFinal());
                for (VariableDeclarator v : fd.getVariables()) {
                    String id = ti.fqn + "." + v.getNameAsString();
                    GraphNode g = new GraphNode(id, v.getNameAsString(), ti.fqn, ti.pkg, layer, constant ? "Constant" : "Field", file, startLine(fd), endLine(fd));
                    g.summary = Text.summary(fd);
                    g.hash = Text.hash(src, fd);
                    add(ti, v, g);
                    ti.fields.put(v.getNameAsString(), new VarRef(v.getType(), v, v.getInitializer().orElse(null)));
                }
            } else if (m instanceof MethodDeclaration md) {
                String id = ti.fqn + "." + md.getNameAsString() + "(" + params(md.getParameters(), md) + ")";
                GraphNode g = new GraphNode(id, md.getNameAsString(), ti.fqn, ti.pkg, layer, "Method", file, startLine(md), endLine(md));
                g.summary = Text.summary(md);
                g.hash = Text.hash(src, md);
                add(ti, md, g);
                MethodInfo mi = methodInfo(ti, md, id);
                ti.methods.computeIfAbsent(mi.name, k -> new ArrayList<>()).add(mi);
                ti.allMethods.add(mi);
            } else if (m instanceof ConstructorDeclaration cd) {
                String id = ti.fqn + "..ctor(" + params(cd.getParameters(), cd) + ")";
                GraphNode g = new GraphNode(id, ".ctor", ti.fqn, ti.pkg, layer, "Method", file, startLine(cd), endLine(cd));
                g.summary = Text.summary(cd);
                g.hash = Text.hash(src, cd);
                add(ti, cd, g);
                CtorInfo ci = new CtorInfo();
                ci.decl = cd; ci.node = cd; ci.id = id; ci.n = cd.getParameters().size();
                ci.varargs = !cd.getParameters().isEmpty() && cd.getParameters().get(cd.getParameters().size() - 1).isVarArgs();
                ti.ctors.add(ci);
            } else if (m instanceof CompactConstructorDeclaration cc && td instanceof RecordDeclaration rd) {
                String id = ti.fqn + "..ctor(" + params(rd.getParameters(), cc) + ")";
                GraphNode g = new GraphNode(id, ".ctor", ti.fqn, ti.pkg, layer, "Method", file, startLine(cc), endLine(cc));
                g.summary = Text.summary(cc);
                g.hash = Text.hash(src, cc);
                add(ti, cc, g);
                CtorInfo ci = new CtorInfo();
                ci.node = cc; ci.id = id; ci.n = rd.getParameters().size();
                ci.varargs = !rd.getParameters().isEmpty() && rd.getParameters().get(rd.getParameters().size() - 1).isVarArgs();
                ti.ctors.add(ci);
            } else if (m instanceof AnnotationMemberDeclaration am) {
                String id = ti.fqn + "." + am.getNameAsString() + "()";
                GraphNode g = new GraphNode(id, am.getNameAsString(), ti.fqn, ti.pkg, layer, "Method", file, startLine(am), endLine(am));
                g.summary = Text.summary(am);
                g.hash = Text.hash(src, am);
                add(ti, am, g);
            }
        }
    }

    private void add(TypeInfo ti, Node decl, GraphNode g) {
        ctx.declIds.put(decl, g.id);
        ctx.graph.addNode(g);
        ctx.graph.addEdge(ti.fqn, g.id, "contains");
    }

    private String params(NodeList<Parameter> ps, Node scope) {
        StringBuilder sb = new StringBuilder();
        for (Parameter p : ps) {
            if (sb.length() > 0) sb.append(',');
            sb.append(names.render(p.getType(), scope));
            if (p.isVarArgs()) sb.append("[]");
        }
        return sb.toString();
    }

    private MethodInfo methodInfo(TypeInfo ti, MethodDeclaration md, String id) {
        MethodInfo mi = new MethodInfo();
        mi.decl = md; mi.owner = ti; mi.id = id; mi.name = md.getNameAsString();
        NodeList<Parameter> ps = md.getParameters();
        mi.n = ps.size();
        mi.varargs = mi.n > 0 && ps.get(mi.n - 1).isVarArgs();
        mi.isStatic = md.isStatic();
        mi.isPrivate = md.isPrivate();
        mi.base = new String[mi.n];
        mi.dims = new int[mi.n];
        mi.tv = new boolean[mi.n];
        for (int i = 0; i < mi.n; i++) {
            Parameter p = ps.get(i);
            Type t = p.getType();
            int d = p.isVarArgs() ? 1 : 0;
            while (t instanceof ArrayType a) { d++; t = a.getComponentType(); }
            mi.dims[i] = d;
            mi.base[i] = names.erased(t, md);
            mi.tv[i] = t instanceof ClassOrInterfaceType c && c.getScope().isEmpty() && names.isTypeVar(c.getNameAsString(), md);
        }
        return mi;
    }

    // ---- lines


    static int endLine(Node n) { return n.getRange().map(r -> r.end.line).orElse(1); }

    /** First line of the declaration, without annotations and Javadoc. */
    static int startLine(Node n) {
        int line = Integer.MAX_VALUE;
        if (n instanceof NodeWithModifiers<?> nm) for (Modifier m : nm.getModifiers()) line = Math.min(line, m.getBegin().map(p -> p.line).orElse(line));
        if (n instanceof CallableDeclaration<?> cd) {
            for (TypeParameter tp : cd.getTypeParameters()) line = Math.min(line, tp.getBegin().map(p -> p.line).orElse(line));
            if (cd instanceof MethodDeclaration md) line = Math.min(line, md.getType().getBegin().map(p -> p.line).orElse(line));
            line = Math.min(line, cd.getName().getBegin().map(p -> p.line).orElse(line));
        } else if (n instanceof CompactConstructorDeclaration cc) {
            line = Math.min(line, cc.getName().getBegin().map(p -> p.line).orElse(line));
        } else if (n instanceof TypeDeclaration<?> td) {
            line = Math.min(line, td.getName().getBegin().map(p -> p.line).orElse(line));
        } else if (n instanceof FieldDeclaration fd) {
            if (!fd.getVariables().isEmpty()) line = Math.min(line, fd.getVariables().get(0).getType().getBegin().map(p -> p.line).orElse(line));
        } else if (n instanceof EnumConstantDeclaration ec) {
            line = Math.min(line, ec.getName().getBegin().map(p -> p.line).orElse(line));
        } else if (n instanceof Parameter p) {
            line = Math.min(line, p.getType().getBegin().map(q -> q.line).orElse(line));
            line = Math.min(line, p.getName().getBegin().map(q -> q.line).orElse(line));
        } else if (n instanceof AnnotationMemberDeclaration am) {
            line = Math.min(line, am.getType().getBegin().map(p -> p.line).orElse(line));
            line = Math.min(line, am.getName().getBegin().map(p -> p.line).orElse(line));
        }
        if (line == Integer.MAX_VALUE) line = n.getRange().map(r -> r.begin.line).orElse(1);
        return line;
    }
}
