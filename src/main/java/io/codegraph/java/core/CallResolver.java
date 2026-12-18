package io.codegraph.java.core;

import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.AnnotationMemberDeclaration;
import com.github.javaparser.ast.body.CallableDeclaration;
import com.github.javaparser.ast.body.CompactConstructorDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.EnumConstantDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.InitializerDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.CastExpr;
import com.github.javaparser.ast.expr.EnclosedExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.LambdaExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.MethodReferenceExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.expr.SuperExpr;
import com.github.javaparser.ast.expr.ThisExpr;
import com.github.javaparser.ast.expr.TypeExpr;
import com.github.javaparser.ast.expr.VariableDeclarationExpr;
import com.github.javaparser.ast.nodeTypes.NodeWithStatements;
import com.github.javaparser.ast.stmt.CatchClause;
import com.github.javaparser.ast.stmt.ExplicitConstructorInvocationStmt;
import com.github.javaparser.ast.stmt.ExpressionStmt;
import com.github.javaparser.ast.stmt.ForEachStmt;
import com.github.javaparser.ast.stmt.ForStmt;
import com.github.javaparser.ast.stmt.LocalClassDeclarationStmt;
import com.github.javaparser.ast.stmt.LocalRecordDeclarationStmt;
import com.github.javaparser.ast.stmt.Statement;
import com.github.javaparser.ast.stmt.TryStmt;
import com.github.javaparser.ast.type.ArrayType;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.ast.type.Type;
import com.github.javaparser.ast.type.UnknownType;
import com.github.javaparser.ast.type.VarType;
import com.github.javaparser.resolution.declarations.ResolvedConstructorDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedMethodDeclaration;
import com.github.javaparser.resolution.model.SymbolReference;
import com.github.javaparser.resolution.types.ResolvedType;
import com.github.javaparser.resolution.TypeSolver;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import com.github.javaparser.symbolsolver.javaparsermodel.declarations.JavaParserConstructorDeclaration;
import com.github.javaparser.symbolsolver.javaparsermodel.declarations.JavaParserMethodDeclaration;
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.JarTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import io.codegraph.java.core.Info.CtorInfo;
import io.codegraph.java.core.Info.MethodInfo;
import io.codegraph.java.core.Info.TypeInfo;
import io.codegraph.java.core.Info.UnitInfo;
import io.codegraph.java.core.Info.VarRef;
import io.codegraph.java.pipeline.ExternalCall;
import io.codegraph.java.pipeline.SourceUnit;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Resolves the calls of one file. One instance per thread. It only reads the shared tables. */
final class CallResolver {
    enum Cat { RESOLVED, HEURISTIC, LOMBOK, EXTERNAL, UNRESOLVED, LOCAL, IMPLICIT, SKIPPED }

    /** Result of one file. */
    static final class Result {
        final List<String[]> edges = new ArrayList<>();
        final List<ExternalCall> external = new ArrayList<>();
        final long[] counts = new long[Cat.values().length];
        final List<String> debug = new ArrayList<>();
    }

    private static final Set<String> OBJECT_METHODS = Set.of("toString", "equals", "hashCode", "getClass", "notify", "notifyAll", "wait", "clone", "finalize");
    private static final Set<String> ENUM_METHODS = Set.of("values", "valueOf", "name", "ordinal", "compareTo", "getDeclaringClass", "describeConstable");

    /** Receiver of a call: the type it has, as far as we know. */
    private static final class Recv {
        String fqn;       // fully qualified name when known
        TypeInfo ti;      // project type when it is one
        String text;      // source text of the type when not resolved
        boolean superOnly;
        boolean unqualified;
        String typeName() { return fqn != null ? fqn : text; }
    }

    private final Indexer idx;
    private final Map<String, TypeInfo> byFqn;
    private final JavaParserFacade facade;
    private final boolean debug;

    private Result res;
    private IdentityHashMap<Node, Cat> memo;

    CallResolver(Indexer idx, List<Path> jars, boolean debug) {
        this.idx = idx;
        this.byFqn = idx.byFqn;
        this.debug = debug;
        CombinedTypeSolver ts = new CombinedTypeSolver();
        ts.add(new ProjectTypeSolver(byFqn));
        ts.add(new ReflectionTypeSolver(true));
        for (Path j : jars) {
            try { ts.add(new JarTypeSolver(j)); } catch (Exception e) { /* a bad jar is ignored */ }
        }
        this.facade = JavaParserFacade.get((TypeSolver) ts);
    }

    Result process(SourceUnit u) {
        res = new Result();
        memo = new IdentityHashMap<>();
        u.cu().walk(n -> {
            try {
                if (n instanceof MethodCallExpr c) classify(c);
                else if (n instanceof ObjectCreationExpr o) classifyNew(o);
                else if (n instanceof MethodReferenceExpr m) classifyRef(m);
                else if (n instanceof ExplicitConstructorInvocationStmt e) classifyExplicit(e);
            } catch (RuntimeException | StackOverflowError e) {
                count(Cat.UNRESOLVED);
            }
        });
        Result r = res;
        res = null;
        memo = null;
        return r;
    }

    // ---------------------------------------------------------------- context

    private static final class Site {
        String callerId;
        TypeInfo encl;
        boolean local;
        boolean localClass;
        final List<ObjectCreationExpr> anons = new ArrayList<>();
    }

    private Site siteOf(Node n) {
        Site s = new Site();
        Node prev = n;
        Node a = n.getParentNode().orElse(null);
        while (a != null) {
            if (a instanceof ObjectCreationExpr o && o.getAnonymousClassBody().isPresent() && o.getAnonymousClassBody().get().contains(prev)) { s.local = true; s.anons.add(o); }
            if (a instanceof LocalClassDeclarationStmt || a instanceof LocalRecordDeclarationStmt) { s.local = true; s.localClass = true; }
            if ((a instanceof MethodDeclaration || a instanceof ConstructorDeclaration || a instanceof CompactConstructorDeclaration)
                    && idx.ctx.declIds.containsKey(a)) {
                s.callerId = idx.ctx.declIds.get(a);
                s.encl = idx.byDecl.get((TypeDeclaration<?>) a.getParentNode().orElse(null));
                return s;
            }
            if ((a instanceof FieldDeclaration || a instanceof InitializerDeclaration || a instanceof EnumConstantDeclaration || a instanceof AnnotationMemberDeclaration)
                    && a.getParentNode().map(p -> p instanceof TypeDeclaration<?> t && idx.byDecl.containsKey(t)).orElse(false)) {
                return s;
            }
            prev = a;
            a = a.getParentNode().orElse(null);
        }
        return s;
    }

    private void count(Cat c) { res.counts[c.ordinal()]++; }

    private void edge(String from, String to) { res.edges.add(new String[]{from, to}); }

    private void dbg(Cat c, Node n, String what) {
        if (debug) res.debug.add(c + "\t" + n.getRange().map(r -> String.valueOf(r.begin.line)).orElse("?") + "\t" + what);
    }

    // ---------------------------------------------------------------- method calls

    private Cat classify(MethodCallExpr call) {
        Cat m = memo.get(call);
        if (m != null) return m;
        Cat c = classify0(call);
        memo.put(call, c);
        count(c);
        return c;
    }

    private SymbolReference<ResolvedMethodDeclaration> solve(MethodCallExpr c) {
        try { return facade.solve(c); } catch (RuntimeException | StackOverflowError e) { return null; }
    }

    private Cat classify0(MethodCallExpr call) {
        Site site = siteOf(call);
        if (site.callerId == null || site.encl == null) return Cat.SKIPPED;
        String name = call.getNameAsString();
        int argc = call.getArguments().size();
        SymbolReference<ResolvedMethodDeclaration> ref = solve(call);
        if (ref != null && ref.isSolved()) {
            ResolvedMethodDeclaration rm = ref.getCorrespondingDeclaration();
            if (rm instanceof JavaParserMethodDeclaration jm) {
                String id = idx.ctx.declIds.get(jm.getWrappedNode());
                if (id == null) return Cat.LOCAL;
                edge(site.callerId, id);
                return Cat.RESOLVED;
            }
            String dt = null;
            try { dt = rm.declaringType().getQualifiedName(); } catch (RuntimeException | StackOverflowError e) { /* unknown */ }
            if (dt != null && byFqn.containsKey(dt)) return Cat.IMPLICIT;
            Recv r = receiver(call, site);
            String rt = r.typeName();
            if (rt == null && !r.unqualified) rt = dt;
            recordExternal(site, call, rt, r.ti != null);
            return Cat.EXTERNAL;
        }
        // The solver failed.
        Recv r = receiver(call, site);
        if (isLombokCall(call, r, site)) return Cat.LOMBOK;
        if (r.unqualified) return unqualified(call, site, name, argc);
        if (r.ti != null) {
            List<MethodInfo> c = Match.find(byFqn, r.ti, name, argc, r.superOnly);
            if (c.size() == 1) {
                edge(site.callerId, c.get(0).id);
                dbg(Cat.HEURISTIC, call, name);
                return Cat.HEURISTIC;
            }
            if (c.isEmpty()) {
                if (r.ti.isRecord && argc == 0 && r.ti.recordComponents.contains(name)) return Cat.IMPLICIT;
                if (r.ti.isEnum && ENUM_METHODS.contains(name)) return Cat.IMPLICIT;
                if (OBJECT_METHODS.contains(name)) return Cat.EXTERNAL;
                if (Match.externalSuperAnywhere(byFqn, r.ti)) {
                    recordExternal(site, call, r.ti.fqn, true);
                    return Cat.EXTERNAL;
                }
            }
            dbg(Cat.UNRESOLVED, call, r.ti.fqn + "." + name + "/" + argc + " cands=" + c.size());
            return Cat.UNRESOLVED;
        }
        if (r.fqn != null || (r.text != null && isTypeLike(r.text))) {
            recordExternal(site, call, r.typeName(), false);
            return Cat.EXTERNAL;
        }
        dbg(Cat.UNRESOLVED, call, "?." + name + "/" + argc + " scope=" + call.getScope().map(Object::toString).map(s -> s.length() > 60 ? s.substring(0, 60) : s).orElse(""));
        return Cat.UNRESOLVED;
    }

    private static boolean isTypeLike(String t) {
        return !t.isEmpty() && Character.isUpperCase(t.charAt(0)) && t.length() > 1 && !t.contains("[");
    }

    /** True when the name cannot be a member of the anonymous classes around the call. */
    private boolean outwardSafe(Site site, String name) {
        if (site.localClass || site.anons.isEmpty()) return false;
        for (ObjectCreationExpr o : site.anons) {
            for (var m : o.getAnonymousClassBody().get()) if (m instanceof MethodDeclaration md && md.getNameAsString().equals(name)) return false;
            String fqn = idx.names.resolve(o.getType().getNameWithScope(), o);
            if (fqn == null) return false;
            TypeInfo ti = byFqn.get(fqn);
            if (ti != null) {
                if (Match.hasName(byFqn, ti, name) || Match.externalSuperAnywhere(byFqn, ti)) return false;
            } else if (fqn.startsWith("java.")) {
                if (jdkHasMethod(fqn, name)) return false;
            } else return false;
        }
        return true;
    }

    private boolean jdkHasMethod(String fqn, String name) {
        try {
            Class<?> k = Class.forName(fqn, false, ClassLoader.getPlatformClassLoader());
            for (Class<?> c = k; c != null; c = c.getSuperclass()) {
                for (var m : c.getDeclaredMethods()) if (m.getName().equals(name)) return true;
                for (Class<?> i : c.getInterfaces()) if (ifaceHas(i, name)) return true;
            }
            return ifaceHas(k, name);
        } catch (Throwable e) {
            return true;
        }
    }

    private boolean ifaceHas(Class<?> k, String name) {
        for (var m : k.getDeclaredMethods()) if (m.getName().equals(name)) return true;
        for (Class<?> i : k.getInterfaces()) if (ifaceHas(i, name)) return true;
        return false;
    }

    private Cat unqualified(MethodCallExpr call, Site site, String name, int argc) {
        if (!site.local || outwardSafe(site, name)) {
            for (TypeInfo t = site.encl; t != null; t = t.outer) {
                if (Match.hasName(byFqn, t, name)) {
                    List<MethodInfo> c = Match.find(byFqn, t, name, argc, false);
                    if (c.size() == 1) {
                        edge(site.callerId, c.get(0).id);
                        dbg(Cat.HEURISTIC, call, name);
                        return Cat.HEURISTIC;
                    }
                    dbg(Cat.UNRESOLVED, call, "unqualified " + name + "/" + argc + " cands=" + c.size());
                    return Cat.UNRESOLVED;
                }
            }
            if (OBJECT_METHODS.contains(name)) return Cat.EXTERNAL;
            UnitInfo ui = site.encl.unit;
            List<String> st = ui.staticSingles.get(name);
            if (st != null && st.size() == 1) return staticImport(call, site, st.get(0), name, argc);
            if (st == null && !ui.staticWildcards.isEmpty()) {
                List<String> hits = new ArrayList<>();
                for (String w : ui.staticWildcards) {
                    TypeInfo t = byFqn.get(w);
                    if (t != null && Match.hasName(byFqn, t, name)) hits.add(w);
                }
                if (hits.size() == 1) return staticImport(call, site, hits.get(0), name, argc);
            }
            for (String w : ui.staticWildcards) {
                if (!byFqn.containsKey(w) && st == null) {
                    recordExternal(site, call, w, false);
                    return Cat.EXTERNAL;
                }
            }
            for (TypeInfo t = site.encl; t != null; t = t.outer) {
                if (!site.local && Match.externalSuperAnywhere(byFqn, t)) {
                    recordExternal(site, call, null, false);
                    return Cat.EXTERNAL;
                }
            }
        }
        dbg(Cat.UNRESOLVED, call, "unqualified " + name + "/" + argc);
        return Cat.UNRESOLVED;
    }

    private Cat staticImport(MethodCallExpr call, Site site, String typeFqn, String name, int argc) {
        TypeInfo t = byFqn.get(typeFqn);
        if (t == null) {
            recordExternal(site, call, typeFqn, false);
            return Cat.EXTERNAL;
        }
        List<MethodInfo> c = Match.find(byFqn, t, name, argc, false);
        if (c.size() == 1) {
            edge(site.callerId, c.get(0).id);
            return Cat.HEURISTIC;
        }
        return Cat.UNRESOLVED;
    }

    private void recordExternal(Site site, MethodCallExpr call, String receiverType, boolean project) {
        if (receiverType != null && (receiverType.startsWith("java.") || receiverType.startsWith("javax."))
                && !(receiverType.startsWith("java.sql.") || receiverType.startsWith("javax.sql.") || receiverType.startsWith("javax.persistence."))) return;
        res.external.add(new ExternalCall(site.callerId, receiverType, project, call.getNameAsString(), call.getArguments().size(), call));
    }

    // ---------------------------------------------------------------- receiver

    private Recv receiver(MethodCallExpr call, Site site) {
        Recv r = new Recv();
        Expression s = call.getScope().orElse(null);
        if (s == null) { r.unqualified = true; return r; }
        fill(r, s, site);
        return r;
    }

    private void fill(Recv r, Expression s, Site site) {
        while (s instanceof EnclosedExpr e) s = e.getInner();
        if (s instanceof ThisExpr t) {
            if (t.getTypeName().isPresent()) fromName(r, t.getTypeName().get().asString(), s);
            else if (!site.local) setTi(r, site.encl);
        } else if (s instanceof SuperExpr) {
            if (!site.local) { setTi(r, site.encl); r.superOnly = true; }
        } else if (s instanceof NameExpr n) {
            VarRef v = lookupVar(n.getNameAsString(), n);
            if (v != null) fromVar(r, v);
            else fromName(r, n.getNameAsString(), s);
        } else if (s instanceof FieldAccessExpr f) {
            if (f.getScope() instanceof ThisExpr && !site.local) {
                VarRef v = site.encl == null ? null : findField(site.encl, f.getNameAsString(), 0);
                if (v != null) fromVar(r, v);
            } else {
                fromName(r, f.toString(), s);
            }
        } else if (s instanceof TypeExpr te) {
            fromType(r, te.getType(), s);
        } else if (s instanceof ObjectCreationExpr o) {
            fromType(r, o.getType(), s);
        } else if (s instanceof CastExpr c) {
            fromType(r, c.getType(), s);
        } else if (s instanceof MethodCallExpr) {
            try {
                ResolvedType rt = facade.getType(s);
                if (rt.isReferenceType()) {
                    r.fqn = rt.asReferenceType().getQualifiedName();
                    r.ti = byFqn.get(r.fqn);
                }
            } catch (RuntimeException | StackOverflowError e) { /* unknown */ }
        }
    }

    private void setTi(Recv r, TypeInfo ti) {
        if (ti == null) return;
        r.ti = ti;
        r.fqn = ti.fqn;
    }

    private void fromName(Recv r, String name, Node ctx) {
        String fqn = idx.names.resolve(name, ctx);
        if (fqn != null) { r.fqn = fqn; r.ti = byFqn.get(fqn); }
    }

    private void fromVar(Recv r, VarRef v) {
        Type t = v.type();
        if (t instanceof VarType || t instanceof UnknownType || t == null) {
            if (v.init() instanceof ObjectCreationExpr o) t = o.getType();
            else if (v.init() instanceof CastExpr c) t = c.getType();
            else return;
        }
        fromType(r, t, v.ctx());
    }

    private void fromType(Recv r, Type t, Node ctx) {
        if (t instanceof ArrayType) return;
        if (t instanceof ClassOrInterfaceType c) {
            String nm = c.getNameWithScope();
            if (c.getScope().isEmpty() && idx.names.isTypeVar(nm, ctx)) return;
            String fqn = idx.names.resolve(nm, ctx);
            if (fqn != null) { r.fqn = fqn; r.ti = byFqn.get(fqn); }
            else r.text = nm;
        }
    }

    // ---------------------------------------------------------------- variables

    private VarRef lookupVar(String name, Node from) {
        Node prev = from;
        Node a = from.getParentNode().orElse(null);
        while (a != null) {
            if (a instanceof NodeWithStatements<?> ns) {
                for (Statement st : ns.getStatements()) {
                    if (st == prev) break;
                    if (st instanceof ExpressionStmt es && es.getExpression() instanceof VariableDeclarationExpr v) {
                        VarRef r = inDecl(v, name);
                        if (r != null) return r;
                    }
                }
            } else if (a instanceof ForStmt f) {
                for (Expression e : f.getInitialization()) if (e instanceof VariableDeclarationExpr v) { VarRef r = inDecl(v, name); if (r != null) return r; }
            } else if (a instanceof ForEachStmt fe) {
                if (prev == fe.getBody()) { VarRef r = inDecl(fe.getVariable(), name); if (r != null) return r; }
            } else if (a instanceof TryStmt t) {
                for (Expression e : t.getResources()) if (e instanceof VariableDeclarationExpr v) { VarRef r = inDecl(v, name); if (r != null) return r; }
            } else if (a instanceof CatchClause c) {
                if (c.getParameter().getNameAsString().equals(name)) return new VarRef(c.getParameter().getType(), c.getParameter(), null);
            } else if (a instanceof LambdaExpr l) {
                for (Parameter p : l.getParameters()) if (p.getNameAsString().equals(name)) return new VarRef(p.getType(), p, null);
            } else if (a instanceof CallableDeclaration<?> cd) {
                for (Parameter p : cd.getParameters()) if (p.getNameAsString().equals(name)) return new VarRef(p.getType(), p, null);
            } else if (a instanceof CompactConstructorDeclaration cc && cc.getParentNode().orElse(null) instanceof com.github.javaparser.ast.body.RecordDeclaration rd) {
                for (Parameter p : rd.getParameters()) if (p.getNameAsString().equals(name)) return new VarRef(p.getType(), p, null);
            } else if (a instanceof TypeDeclaration<?> td) {
                TypeInfo ti = idx.byDecl.get(td);
                if (ti != null) { VarRef f = findField(ti, name, 0); if (f != null) return f; }
            } else if (a instanceof ObjectCreationExpr o && o.getAnonymousClassBody().isPresent() && o.getAnonymousClassBody().get().contains(prev)) {
                for (var m : o.getAnonymousClassBody().get()) {
                    if (m instanceof FieldDeclaration fd) for (VariableDeclarator v : fd.getVariables()) if (v.getNameAsString().equals(name)) return new VarRef(v.getType(), v, v.getInitializer().orElse(null));
                }
            }
            prev = a;
            a = a.getParentNode().orElse(null);
        }
        return null;
    }

    private static VarRef inDecl(VariableDeclarationExpr v, String name) {
        for (VariableDeclarator d : v.getVariables()) if (d.getNameAsString().equals(name)) return new VarRef(d.getType(), d, d.getInitializer().orElse(null));
        return null;
    }

    private VarRef findField(TypeInfo ti, String name, int depth) {
        VarRef f = ti.fields.get(name);
        if (f != null || depth > 6) return f;
        for (String s : ti.projectSupers) {
            TypeInfo st = byFqn.get(s);
            if (st != null && st != ti) { VarRef r = findField(st, name, depth + 1); if (r != null) return r; }
        }
        return null;
    }

    // ---------------------------------------------------------------- Lombok

    private Set<String> lombokNames(TypeInfo ti) {
        Set<String> all = new java.util.HashSet<>();
        Match.walk(byFqn, ti, t -> all.addAll(t.lombokNames));
        return all;
    }

    private boolean isLombokCall(MethodCallExpr call, Recv r, Site site) {
        String name = call.getNameAsString();
        Expression s = call.getScope().orElse(null);
        if (s instanceof NameExpr n && n.getNameAsString().equals("log") && r.fqn == null && r.text == null) {
            for (TypeInfo t = site.encl; t != null; t = t.outer) if (t.lombokLog) return true;
        }
        if (s instanceof MethodCallExpr sc && classify(sc) == Cat.LOMBOK) return true;
        if (r.unqualified) {
            for (TypeInfo t = site.encl; t != null; t = t.outer) if (lombokNames(t).contains(name)) return true;
            return false;
        }
        if (r.ti != null) return lombokNames(r.ti).contains(name);
        if (r.text != null && r.text.endsWith("Builder") && r.text.length() > 7) {
            String base = r.text.substring(0, r.text.length() - 7);
            int dot = base.lastIndexOf('.');
            if (dot >= 0) base = base.substring(dot + 1);
            for (TypeInfo t : byFqn.values()) if (t.lombokBuilder && t.decl.getNameAsString().equals(base)) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- constructors

    private Cat classifyNew(ObjectCreationExpr o) {
        Cat m = memo.get(o);
        if (m != null) return m;
        Cat c = classifyNew0(o);
        memo.put(o, c);
        count(c);
        return c;
    }

    private Cat classifyNew0(ObjectCreationExpr o) {
        Site site = siteOf(o);
        if (site.callerId == null) return Cat.SKIPPED;
        SymbolReference<ResolvedConstructorDeclaration> ref;
        try { ref = facade.solve(o); } catch (RuntimeException | StackOverflowError e) { ref = null; }
        if (ref != null && ref.isSolved()) {
            ResolvedConstructorDeclaration rc = ref.getCorrespondingDeclaration();
            if (rc instanceof JavaParserConstructorDeclaration<?> jc) {
                String id = idx.ctx.declIds.get(jc.getWrappedNode());
                if (id == null) return Cat.LOCAL;
                edge(site.callerId, id);
                return Cat.RESOLVED;
            }
            String dt = null;
            try { dt = rc.declaringType().getQualifiedName(); } catch (RuntimeException | StackOverflowError e) { /* unknown */ }
            return dt != null && byFqn.containsKey(dt) ? Cat.IMPLICIT : Cat.EXTERNAL;
        }
        Recv r = new Recv();
        fromType(r, o.getType(), o);
        if (r.ti == null) return r.fqn != null ? Cat.EXTERNAL : Cat.UNRESOLVED;
        return ctorOf(r.ti, o.getArguments().size(), site);
    }

    private Cat ctorOf(TypeInfo ti, int argc, Site site) {
        List<CtorInfo> c = new ArrayList<>();
        for (CtorInfo ci : ti.ctors) if (ci.accepts(argc)) c.add(ci);
        if (c.size() == 1) {
            edge(site.callerId, c.get(0).id);
            return Cat.HEURISTIC;
        }
        if (c.isEmpty()) {
            if (ti.lombokCtor) return Cat.LOMBOK;
            if (ti.isRecord && argc == ti.recordComponents.size()) return Cat.IMPLICIT;
            if (ti.ctors.isEmpty() && argc == 0) return Cat.IMPLICIT;
        }
        return Cat.UNRESOLVED;
    }

    private Cat classifyExplicit(ExplicitConstructorInvocationStmt e) {
        Cat m = memo.get(e);
        if (m != null) return m;
        Cat c = classifyExplicit0(e);
        memo.put(e, c);
        count(c);
        return c;
    }

    private Cat classifyExplicit0(ExplicitConstructorInvocationStmt e) {
        Site site = siteOf(e);
        if (site.callerId == null || site.encl == null || site.local) return Cat.SKIPPED;
        SymbolReference<ResolvedConstructorDeclaration> ref;
        try { ref = facade.solve(e); } catch (RuntimeException | StackOverflowError ex) { ref = null; }
        if (ref != null && ref.isSolved() && ref.getCorrespondingDeclaration() instanceof JavaParserConstructorDeclaration<?> jc) {
            String id = idx.ctx.declIds.get(jc.getWrappedNode());
            if (id == null) return Cat.LOCAL;
            edge(site.callerId, id);
            return Cat.RESOLVED;
        }
        TypeInfo target = site.encl;
        if (!e.isThis()) {
            target = null;
            if (site.encl.projectSupers.size() == 1 && !site.encl.isInterface) target = byFqn.get(site.encl.projectSupers.get(0));
            if (target == null) return site.encl.externalSuper ? Cat.EXTERNAL : Cat.UNRESOLVED;
        }
        return ctorOf(target, e.getArguments().size(), site);
    }

    // ---------------------------------------------------------------- method references

    private Cat classifyRef(MethodReferenceExpr mr) {
        Cat m = memo.get(mr);
        if (m != null) return m;
        Cat c = classifyRef0(mr);
        memo.put(mr, c);
        count(c);
        return c;
    }

    private Cat classifyRef0(MethodReferenceExpr mr) {
        Site site = siteOf(mr);
        if (site.callerId == null || site.encl == null) return Cat.SKIPPED;
        String id = mr.getIdentifier();
        boolean isNew = id.equals("new");
        if (!isNew) {
            SymbolReference<ResolvedMethodDeclaration> ref;
            try { ref = facade.solve(mr); } catch (RuntimeException | StackOverflowError e) { ref = null; }
            if (ref != null && ref.isSolved()) {
                ResolvedMethodDeclaration rm = ref.getCorrespondingDeclaration();
                if (rm instanceof JavaParserMethodDeclaration jm) {
                    String tid = idx.ctx.declIds.get(jm.getWrappedNode());
                    if (tid == null) return Cat.LOCAL;
                    edge(site.callerId, tid);
                    return Cat.RESOLVED;
                }
                String dt = null;
                try { dt = rm.declaringType().getQualifiedName(); } catch (RuntimeException | StackOverflowError e) { /* unknown */ }
                return dt != null && byFqn.containsKey(dt) ? Cat.IMPLICIT : Cat.EXTERNAL;
            }
        }
        Recv r = new Recv();
        fill(r, mr.getScope(), site);
        if (r.ti == null) {
            if (r.fqn != null || (r.text != null && isTypeLike(r.text))) return Cat.EXTERNAL;
            return Cat.UNRESOLVED;
        }
        if (isNew) return ctorOfAny(r.ti, site);
        if (lombokNames(r.ti).contains(id)) return Cat.LOMBOK;
        List<MethodInfo> all = new ArrayList<>();
        Match.walk(byFqn, r.ti, t -> { for (MethodInfo mi : t.methods.getOrDefault(id, List.of())) all.add(mi); });
        List<MethodInfo> c = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            boolean dropped = false;
            for (int j = 0; j < i && !dropped; j++) if (all.get(j).owner != all.get(i).owner && Match.overrides(all.get(j), all.get(i), null) >= 0) dropped = true;
            if (!dropped) c.add(all.get(i));
        }
        if (c.size() == 1) {
            edge(site.callerId, c.get(0).id);
            return Cat.HEURISTIC;
        }
        if (c.isEmpty()) {
            if (r.ti.isRecord && r.ti.recordComponents.contains(id)) return Cat.IMPLICIT;
            if (OBJECT_METHODS.contains(id) || (r.ti.isEnum && ENUM_METHODS.contains(id))) return Cat.EXTERNAL;
            if (Match.externalSuperAnywhere(byFqn, r.ti)) return Cat.EXTERNAL;
        }
        return Cat.UNRESOLVED;
    }

    private Cat ctorOfAny(TypeInfo ti, Site site) {
        if (ti.ctors.size() == 1) {
            edge(site.callerId, ti.ctors.get(0).id);
            return Cat.HEURISTIC;
        }
        if (ti.ctors.isEmpty()) return ti.lombokCtor ? Cat.LOMBOK : Cat.IMPLICIT;
        return Cat.UNRESOLVED;
    }
}
