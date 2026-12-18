package io.codegraph.java.spring;

import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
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
import io.codegraph.java.model.GraphNode;
import io.codegraph.java.pipeline.ExtractionContext;
import io.codegraph.java.pipeline.Pass;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Sets layers, routes and roles on the nodes of CorePass. It reads annotations by name, because the Spring and JAX-RS jars
 * are not on the class path. It adds {@code http} edges from HTTP clients to controller methods when the match is unique.
 */
public final class SpringPass implements Pass {
    private enum Source { ANNOTATION, REPOSITORY, RECORD, NAME, ENTRY, PACKAGE, INHERIT, NONE, TEST }

    private record Decision(String layer, Source source) { }

    private static final Set<String> SPRING_DATA_BASES = Set.of(
        "Repository", "CrudRepository", "PagingAndSortingRepository", "JpaRepository", "ListCrudRepository",
        "ListPagingAndSortingRepository", "MongoRepository", "ReactiveCrudRepository", "ReactiveMongoRepository",
        "ReactiveSortingRepository", "JpaSpecificationExecutor", "QueryByExampleExecutor", "CassandraRepository",
        "ElasticsearchRepository", "RxJava3CrudRepository", "CoroutineCrudRepository");
    private static final Set<String> LISTENER_ANNOTATIONS = Set.of(
        "KafkaListener", "RabbitListener", "JmsListener", "EventListener", "TransactionalEventListener", "SqsListener",
        "RabbitHandler", "KafkaHandler", "StreamListener", "PulsarListener");
    private static final Set<String> RUNNER_TYPES = Set.of("CommandLineRunner", "ApplicationRunner");

    // Suffix rules. Order matters: the first match wins. Same idea as LayerRules.cs of the .NET extractor.
    private static final String[][] SUFFIXES = {
        {"Controller", "Controller"}, {"Endpoint", "Api"}, {"Endpoints", "Api"},
        {"Service", "Service"}, {"Services", "Service"},
        {"Manager", "Manager"}, {"Handler", "Manager"}, {"Listener", "Manager"}, {"Job", "Manager"},
        {"Scheduler", "Manager"}, {"Processor", "Manager"},
        {"Repository", "Repository"}, {"Repo", "Repository"}, {"Dao", "Repository"}, {"DAO", "Repository"},
        {"Dto", "Model"}, {"DTO", "Model"}, {"Entity", "Model"}, {"ViewModel", "Model"}, {"Model", "Model"}};

    // Package rules. The "api" and "data" names are left out on purpose: in Java they hold mixed content.
    private static final Map<String, String> PACKAGE_TOKENS = Map.ofEntries(
        Map.entry("controller", "Controller"), Map.entry("controllers", "Controller"), Map.entry("endpoints", "Api"),
        Map.entry("service", "Service"), Map.entry("services", "Service"),
        Map.entry("manager", "Manager"), Map.entry("managers", "Manager"), Map.entry("business", "Manager"),
        Map.entry("handler", "Manager"), Map.entry("handlers", "Manager"),
        Map.entry("repository", "Repository"), Map.entry("repositories", "Repository"),
        Map.entry("dao", "Repository"), Map.entry("daos", "Repository"),
        Map.entry("model", "Model"), Map.entry("models", "Model"), Map.entry("entity", "Model"), Map.entry("entities", "Model"),
        Map.entry("dto", "Model"), Map.entry("dtos", "Model"));

    @Override public String name() { return "spring"; }

    private ExtractionContext ctx;
    private TypeIndex idx;
    private Mappings maps;
    private final Map<TypeDeclaration<?>, Decision> decisions = new IdentityHashMap<>();
    private final List<HttpLinker.RouteEntry> routes = new ArrayList<>();
    private int unresolvedExamples;

    @Override public void run(ExtractionContext c) {
        this.ctx = c;
        this.idx = new TypeIndex(c.units);
        ConstEval eval = new ConstEval(idx);
        this.maps = new Mappings(eval);
        decisions.clear();
        routes.clear();
        for (String k : List.of("routes", "routesUnresolved", "routesInherited", "routesAmbiguousInherit")) c.stats.putIfAbsent(k, 0L);

        for (TypeDeclaration<?> t : idx.types) applyType(t);
        for (TypeDeclaration<?> t : idx.types) applyRoutes(t);
        new HttpLinker(c, idx, eval, maps, routes).run();

        Map<String, Long> layers = new TreeMap<>();
        for (TypeDeclaration<?> t : idx.types) {
            GraphNode n = c.nodeOf(t);
            if (n != null) layers.merge(n.layer, 1L, Long::sum);
        }
        layers.forEach((k, v) -> c.stats.put("layer." + k, v));
    }

    // ---------------------------------------------------------------- layers and roles

    private Set<String> annotations(TypeDeclaration<?> t) {
        Set<String> out = new LinkedHashSet<>();
        collect(t, t, out, new HashSet<>(), 0);
        return out;
    }

    /** Collects annotation names. A project annotation that is annotated itself adds its annotations (meta annotations). */
    private void collect(com.github.javaparser.ast.nodeTypes.NodeWithAnnotations<?> n, TypeDeclaration<?> from,
                         Set<String> out, Set<TypeDeclaration<?>> seen, int depth) {
        for (AnnotationExpr a : n.getAnnotations()) {
            out.add(Mappings.simple(a));
            if (depth > 6) continue;
            TypeDeclaration<?> decl = idx.resolve(a.getNameAsString(), from);
            if (decl != null && decl.isAnnotationDeclaration() && seen.add(decl)) collect(decl, decl, out, seen, depth + 1);
        }
    }

    private void applyType(TypeDeclaration<?> t) {
        GraphNode node = ctx.nodeOf(t);
        if (idx.isTestFile(t) || (node != null && "Test".equals(node.layer))) {
            decisions.put(t, new Decision("Test", Source.TEST));
            return;
        }
        Set<String> annos = annotations(t);
        Decision d = layerFor(t, annos);
        decisions.put(t, d);
        boolean httpType = (d.layer().equals("Controller") || d.layer().equals("Api"))
            && !TypeIndex.isInterface(t) && d.source() != Source.PACKAGE && !t.isAnnotationDeclaration();
        if (node != null) {
            node.layer = d.layer();
            if (httpType) node.role = "Controller";
        }
        for (BodyDeclaration<?> m : t.getMembers()) {
            if (m instanceof MethodDeclaration md) {
                setLayer(md, d);
                String role = methodRole(t, md);
                GraphNode mn = ctx.nodeOf(md);
                if (role != null && mn != null) mn.role = role;
            } else if (m instanceof ConstructorDeclaration cd) setLayer(cd, d);
            else if (m instanceof FieldDeclaration fd) { for (VariableDeclarator v : fd.getVariables()) setLayer(v, d); }
        }
        if (t instanceof EnumDeclaration e) for (EnumConstantDeclaration c : e.getEntries()) setLayer(c, d);
        if (t instanceof RecordDeclaration r) for (Parameter p : r.getParameters()) setLayer(p, d);
    }

    private void setLayer(com.github.javaparser.ast.Node decl, Decision d) {
        GraphNode n = ctx.nodeOf(decl);
        if (n != null) n.layer = d.layer();
    }

    private Decision layerFor(TypeDeclaration<?> t, Set<String> annos) {
        // 1. Stereotype annotations, also through meta annotations.
        String byAnno = annotationLayer(annos);
        if (byAnno != null) return new Decision(byAnno, Source.ANNOTATION);
        // 2. Spring Data repository interfaces.
        if (TypeIndex.isInterface(t) && isSpringDataRepository(t, new HashSet<>(), 0)) return new Decision("Repository", Source.REPOSITORY);
        // 2b. A class that implements an API interface (JAX-RS @Path, or Spring class level @RequestMapping).
        if (t instanceof ClassOrInterfaceDeclaration cd && !cd.isInterface()) {
            String viaIface = layerFromApiInterface(t);
            if (viaIface != null) return new Decision(viaIface, Source.ANNOTATION);
        }
        // 3. Records are data carriers.
        if (t instanceof RecordDeclaration) return new Decision("Model", Source.RECORD);
        // 4. Name.
        if (!t.isAnnotationDeclaration()) {
            String byName = nameLayer(t);
            if (byName != null) return new Decision(byName, Source.NAME);
        }
        // 5. Entry point methods mark a handler or a job.
        for (BodyDeclaration<?> m : t.getMembers()) {
            if (m instanceof MethodDeclaration md && methodRole(t, md) != null) return new Decision("Manager", Source.ENTRY);
        }
        // 6. Nested type: the layer of the outer type. Top level type: package name.
        TypeDeclaration<?> outer = idx.outer(t);
        if (outer != null) {
            Decision od = decisions.get(outer);
            return new Decision(od == null ? "Other" : od.layer(), Source.INHERIT);
        }
        if (!t.isAnnotationDeclaration()) {
            String[] tokens = idx.pkg(t).split("\\.");
            for (int i = tokens.length - 1; i >= 0; i--) {
                String l = PACKAGE_TOKENS.get(tokens[i].toLowerCase());
                if (l != null) return new Decision(l, Source.PACKAGE);
            }
        }
        return new Decision("Other", Source.NONE);
    }

    private static String annotationLayer(Set<String> a) {
        if (a.contains("RestController")) return "Api";
        if (a.contains("Controller")) return a.contains("ResponseBody") ? "Api" : "Controller";
        if (a.contains("Path")) return "Api";
        if (a.contains("ControllerAdvice") || a.contains("RestControllerAdvice")) return "Manager";
        if (a.contains("Service")) return "Service";
        if (a.contains("Repository")) return "Repository";
        if (a.contains("Entity") || a.contains("Embeddable") || a.contains("MappedSuperclass") || a.contains("Document")
            || a.contains("Table")) return "Model";
        if (a.contains("Configuration") || a.contains("SpringBootApplication") || a.contains("ConfigurationProperties")
            || a.contains("AutoConfiguration")) return "Other";
        return null;
    }

    /**
     * Layer of a class with no stereotype that implements a project interface which is clearly an API type.
     * JAX-RS: the interface has class level @Path. Spring: the interface has class level @RequestMapping and is not a
     * Feign client. Two interfaces that disagree, or any doubt, give null.
     */
    private String layerFromApiInterface(TypeDeclaration<?> t) {
        String found = null;
        for (TypeDeclaration<?> s : idx.allSupers(t)) {
            if (!TypeIndex.isInterface(s) || idx.isTestFile(s)) continue;
            Set<String> a = annotations(s);
            if (a.contains("FeignClient")) return null;
            String layer = null;
            if (a.contains("Path")) layer = "Api";
            else if (a.contains("RequestMapping")) {
                layer = annotationLayer(a);
                if (layer == null || layer.equals("Other") || layer.equals("Manager")) layer = "Controller";
            }
            if (layer == null) continue;
            if (found != null && !found.equals(layer)) return null;
            found = layer;
        }
        return found;
    }

    private boolean isSpringDataRepository(TypeDeclaration<?> t, Set<TypeDeclaration<?>> seen, int depth) {
        if (depth > 10 || !seen.add(t)) return false;
        for (String n : TypeIndex.superNames(t)) {
            TypeDeclaration<?> p = idx.resolve(n, t);
            if (p != null) {
                if (TypeIndex.isInterface(p) && isSpringDataRepository(p, seen, depth + 1)) return true;
            } else if (SPRING_DATA_BASES.contains(TypeIndex.lastSegment(n))) return true;
        }
        return false;
    }

    private static String nameLayer(TypeDeclaration<?> t) {
        String name = t.getNameAsString();
        if (name.endsWith("Impl") && name.length() > 4) name = name.substring(0, name.length() - 4);
        if (name.endsWith("Tests") && name.length() > 5 || name.endsWith("Test") && name.length() > 4) return "Test";
        for (String[] s : SUFFIXES) {
            if (name.length() > s[0].length() && name.endsWith(s[0])) return s[1];
        }
        return null;
    }

    /** Role of a method for non-HTTP entry points: Scheduled, Listener, Runner. Null for other methods. */
    private String methodRole(TypeDeclaration<?> t, MethodDeclaration m) {
        Set<String> a = new LinkedHashSet<>();
        collect(m, t, a, new HashSet<>(), 0);
        if (a.contains("Scheduled") || a.contains("Schedules")) return "Scheduled";
        for (String l : LISTENER_ANNOTATIONS) if (a.contains(l)) return "Listener";
        if (m.getNameAsString().equals("run") && m.getParameters().size() == 1 && !m.isStatic() && !m.isPrivate()) {
            Set<String> supers = idx.allSuperSimpleNames(t);
            for (String r : RUNNER_TYPES) if (supers.contains(r)) return "Runner";
        }
        return null;
    }

    // ---------------------------------------------------------------- routes

    private void applyRoutes(TypeDeclaration<?> t) {
        Decision d = decisions.get(t);
        if (d == null || !(t instanceof ClassOrInterfaceDeclaration c) || c.isInterface()) return;
        if (!d.layer().equals("Controller") && !d.layer().equals("Api")) return;
        List<TypeDeclaration<?>> chain = new ArrayList<>();
        chain.add(t);
        chain.addAll(idx.allSupers(t));
        boolean jax = false;
        for (TypeDeclaration<?> x : chain) if (annotations(x).contains("Path")) jax = true;

        Mappings.Mapping classMap = null;
        TypeDeclaration<?> classMapOwner = t;
        for (TypeDeclaration<?> x : chain) {
            Mappings.Mapping m = jax ? maps.jaxClass(x) : maps.springClass(x);
            if (m != null) { classMap = m; classMapOwner = x; break; }
        }
        // Micronaut: methods have @Get, @Post ... and the class path is the value of @Controller. In Spring that value
        // is a bean name, so it is a path only when the class has a Micronaut method mapping.
        boolean micronaut = false;
        if (!jax) {
            for (BodyDeclaration<?> member : t.getMembers()) {
                if (member instanceof MethodDeclaration m && maps.springMethod(m, t) == null && maps.micronautMethod(m, t) != null) { micronaut = true; break; }
            }
            if (micronaut && classMap == null) classMap = maps.micronautClass(t);
        }
        boolean classUnresolved = classMap != null && !classMap.resolved();
        String classPath = classMap == null || classUnresolved ? "" : classMap.path();

        for (BodyDeclaration<?> member : t.getMembers()) {
            if (!(member instanceof MethodDeclaration m) || m.isStatic() || m.isPrivate()) continue;
            Mappings.Mapping mm = jax ? maps.jaxMethod(m, t) : maps.springMethod(m, t);
            if (mm == null && micronaut) mm = maps.micronautMethod(m, t);
            boolean inherited = false;
            if (mm == null) {
                mm = inheritedMapping(t, m, jax, chain);
                if (mm == null) continue;
                inherited = true;
            }
            GraphNode node = ctx.nodeOf(m);
            if (node == null) continue;
            if (classUnresolved || !mm.resolved()) {
                ctx.count("routesUnresolved", 1);
                String why = classUnresolved ? "class " + classMap.why() : "method " + mm.why();
                String kind = why.substring(0, Math.max(0, why.indexOf(':')));
                ctx.count("routesUnresolved." + kind, 1);
                if (unresolvedExamples++ < 15) ctx.warn("route unresolved at " + node.file + ":" + node.line + " " + why);
                continue;
            }
            String path = Mappings.join(classPath, mm.path());
            node.route = path;
            routes.add(new HttpLinker.RouteEntry(path, mm.verbs(), node.id));
            ctx.count("routes", 1);
            if (inherited) ctx.count("routesInherited", 1);
        }
    }

    /** Mapping of the overridden method in a project super type. Null when none, or when the choice is not unique. */
    private Mappings.Mapping inheritedMapping(TypeDeclaration<?> t, MethodDeclaration m, boolean jax, List<TypeDeclaration<?>> chain) {
        for (TypeDeclaration<?> s : chain) {
            if (s == t) continue;
            List<MethodDeclaration> same = new ArrayList<>();
            for (BodyDeclaration<?> b : s.getMembers()) {
                if (b instanceof MethodDeclaration sm && sm.getNameAsString().equals(m.getNameAsString())
                    && sm.getParameters().size() == m.getParameters().size()) same.add(sm);
            }
            if (same.size() > 1) {
                List<MethodDeclaration> narrowed = new ArrayList<>();
                for (MethodDeclaration sm : same) if (sameParamNames(sm, m)) narrowed.add(sm);
                same = narrowed;
            }
            if (same.size() > 1) { ctx.count("routesAmbiguousInherit", 1); return null; }
            if (same.size() == 1) {
                MethodDeclaration sm = same.get(0);
                Mappings.Mapping mm = jax ? maps.jaxMethod(sm, s) : maps.springMethod(sm, s);
                if (mm != null) return mm;
            }
        }
        return null;
    }

    private static boolean sameParamNames(MethodDeclaration a, MethodDeclaration b) {
        for (int i = 0; i < a.getParameters().size(); i++) {
            String x = TypeIndex.lastSegment(a.getParameter(i).getType().asString());
            String y = TypeIndex.lastSegment(b.getParameter(i).getType().asString());
            if (!x.equals(y)) return false;
        }
        return true;
    }
}
