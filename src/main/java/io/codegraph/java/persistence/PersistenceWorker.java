package io.codegraph.java.persistence;

import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.BinaryExpr;
import com.github.javaparser.ast.expr.ClassExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.LambdaExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.MethodReferenceExpr;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import com.github.javaparser.ast.expr.TextBlockLiteralExpr;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import io.codegraph.java.model.GraphNode;
import io.codegraph.java.pipeline.ExternalCall;
import io.codegraph.java.pipeline.ExtractionContext;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** The work of PersistencePass. One instance per run. */
final class PersistenceWorker {
    private static final char UNKNOWN = Lookup.UNKNOWN;
    private static final Pattern DYNAMIC_POSITION = Pattern.compile(
            "(?i)(?:\\b(?:FROM|JOIN|INTO|UPDATE|CALL|EXEC|EXECUTE|TABLE)\\s*\\u0001)|[\\w$.\\]\"`]\\u0001|\\u0001[\\w$.\\[\"`]");
    private static final Set<String> LIB_REPOS = Set.of("Repository", "CrudRepository", "PagingAndSortingRepository", "ListCrudRepository",
            "ListPagingAndSortingRepository", "JpaRepository", "JpaSpecificationExecutor", "QueryByExampleExecutor", "ReactiveCrudRepository",
            "ReactiveSortingRepository", "RxJava3CrudRepository", "RevisionRepository", "QuerydslPredicateExecutor");
    private static final Set<String> EM_TYPES = Set.of("EntityManager", "Session", "StatelessSession");
    private static final String[] EM_PREFIXES = {"javax.persistence.", "jakarta.persistence.", "org.hibernate."};
    private static final Set<String> EM_WRITE = Set.of("persist", "merge", "remove", "save", "update", "saveOrUpdate", "delete", "insert", "upsert");
    private static final Set<String> EM_READ_BY_CLASS = Set.of("find", "getReference", "get", "load");
    private static final Set<String> CRITERIA_QUERY = Set.of("CriteriaQuery", "AbstractQuery", "Subquery", "CommonAbstractCriteria");
    private static final Set<String> CRITERIA_MODIFY = Set.of("CriteriaUpdate", "CriteriaDelete");
    private static final Set<String> JDBC_TEMPLATES = Set.of("JdbcTemplate", "NamedParameterJdbcTemplate", "JdbcOperations", "NamedParameterJdbcOperations", "SimpleJdbcTemplate");
    private static final Set<String> JDBC_TEMPLATE_METHODS = Set.of("query", "queryForObject", "queryForList", "queryForMap", "queryForRowSet", "queryForStream",
            "queryForInt", "queryForLong", "update", "batchUpdate", "execute");
    private static final Set<String> STATEMENTS = Set.of("Statement", "PreparedStatement", "CallableStatement");
    private static final Set<String> STATEMENT_METHODS = Set.of("execute", "executeQuery", "executeUpdate", "executeLargeUpdate", "addBatch");
    private static final String[] JDBC_PREFIXES = {"org.springframework.jdbc.", "org.springframework.r2dbc.", "java.sql.", "javax.sql.", "org.springframework.data.relational."};

    private record Repo(ClassOrInterfaceDeclaration decl, String fqn, EntityModel.Entity entity, String idType, Set<String> libs, Map<String, String> libFqns) { }

    private record Named(String text, boolean isNative) { }

    private static final class RepoState {
        String entity;
        String idType;
        boolean ambiguous;
        final Set<String> libs = new LinkedHashSet<>();
        final Map<String, String> libFqns = new LinkedHashMap<>();
    }

    private final ExtractionContext ctx;
    private Lookup lookup;
    private EntityModel model;
    private SqlFileCatalog sql = SqlFileCatalog.empty();
    private final Map<String, Set<String>> idsByKey = new HashMap<>();
    private final Map<String, Set<String>> idsByStem = new HashMap<>();
    private final Map<String, Repo> repos = new LinkedHashMap<>();
    private final Map<String, Named> namedQueries = new HashMap<>();
    private final Map<String, String> namedProcedures = new HashMap<>();

    PersistenceWorker(ExtractionContext ctx) { this.ctx = ctx; }

    void execute() {
        lookup = new Lookup(ctx);
        model = new EntityModel(lookup);
        model.collect(ctx, ctx.options == null ? null : ctx.options.root);
        sql = SqlFileCatalog.scan(ctx.options == null ? null : ctx.options.root);
        for (String key : new String[] {"tables", "procedures", "repositories", "queriesParsed", "queriesFailed", "sqlDynamic", "closedNodes", "mybatisStatements"}) ctx.stats.putIfAbsent(key, 0L);
        entityTables();
        relations();
        sqlTables();
        sqlProcedures();
        collectNamed();
        repositories();
        myBatis();
        externalCalls();
        if (model.tablesUnreadable > 0) ctx.count("tablesUnreadable", model.tablesUnreadable);
    }

    // ---------------------------------------------------------------- tables

    private static String hash(String text) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02X", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private void edge(String from, String to, String type) {
        if (from != null && to != null) ctx.graph.addEdge(from, to, type);
    }

    private Integer typeLine(TypeDeclaration<?> decl) {
        GraphNode n = ctx.nodeOf(decl);
        if (n != null && n.line != null) return n.line;
        return decl.getName().getBegin().map(p -> p.line).orElse(null);
    }

    private void register(String name, String id) {
        idsByKey.computeIfAbsent(TableNames.key(name), k -> new LinkedHashSet<>()).add(id);
        for (String stem : TableNames.stems(name)) idsByStem.computeIfAbsent(stem, k -> new LinkedHashSet<>()).add(id);
    }

    /** Table node id for a name in SQL text. Matches without case and without underscore; plural and singular are the same. Null when not sure. */
    private String resolve(String name) {
        Set<String> exact = idsByKey.get(TableNames.key(name));
        if (exact != null) return exact.size() == 1 ? exact.iterator().next() : null;
        for (String stem : TableNames.stems(name)) {
            Set<String> c = idsByStem.get(stem);
            if (c != null && c.size() == 1) return c.iterator().next();
        }
        return null;
    }

    private String addTable(String name, String cls, String file, Integer line, String summary, String... aliases) {
        String id = "table:" + name;
        if (!ctx.graph.hasNode(id)) {
            GraphNode n = new GraphNode(id, name, cls, "", "Table", "Table", file, line, line);
            n.summary = summary;
            n.hash = hash(id);
            ctx.graph.addNode(n);
            ctx.count("tables", 1);
        }
        register(name, id);
        for (String a : aliases) if (a != null && !a.isEmpty()) register(a, id);
        return id;
    }

    private String tableIdOf(EntityModel.Entity e) {
        if (e == null || e.tableOwner == null || e.tableOwner.tableName == null) return null;
        String id = "table:" + e.tableOwner.tableName;
        return ctx.graph.hasNode(id) ? id : null;
    }

    private void entityTables() {
        for (EntityModel.Entity e : model.byFqn.values()) {
            EntityModel.Entity owner = e.tableOwner;
            if (owner == null || owner.tableName == null) continue;
            String entityName = owner.decl.getNameAsString();
            String file = ctx.typeFiles.get(owner.decl);
            String id = addTable(owner.tableName, entityName, file, typeLine(owner.decl), "Table " + owner.tableName + " (entity " + entityName + ")",
                    e == owner ? entityName : null);
            edge(ctx.idOf(e.decl), id, "references");
            if (e == owner) {
                for (String sec : e.secondaryTables) {
                    String sid = addTable(sec, entityName, file, typeLine(e.decl), "Table " + sec + " (secondary table of entity " + entityName + ")");
                    edge(ctx.idOf(e.decl), sid, "references");
                    edge(sid, id, "joins");
                }
            }
        }
    }

    private void relations() {
        for (EntityModel.Entity e : model.byFqn.values()) {
            String ownerTable = tableIdOf(e);
            if (ownerTable == null) continue;
            for (FieldDeclaration f : model.annotatedFields(e)) {
                AnnotationExpr elem = Lookup.annotation(f, "ElementCollection");
                if (elem != null) {
                    AnnotationExpr ct = Lookup.annotation(f, "CollectionTable");
                    String name = ct == null ? null : lookup.stringAttribute(ct, "name");
                    if (name != null) {
                        String id = addTable(name, "", ctx.typeFiles.get(e.decl), typeLine(e.decl), "Table " + name + " (collection table of entity " + e.decl.getNameAsString() + ")");
                        edge(id, ownerTable, "joins");
                    }
                    continue;
                }
                AnnotationExpr rel = Lookup.annotation(f, "ManyToOne", "OneToMany", "OneToOne", "ManyToMany");
                String target = model.relationTarget(f, rel);
                String targetTable = target == null ? null : tableIdOf(model.byFqn.get(target));
                AnnotationExpr jt = Lookup.annotation(f, "JoinTable");
                String jtName = jt == null ? null : lookup.stringAttribute(jt, "name");
                if (jtName != null) {
                    String id = addTable(jtName, "", ctx.typeFiles.get(e.decl), typeLine(e.decl), "Table " + jtName + " (join table)");
                    edge(id, ownerTable, "joins");
                    edge(id, targetTable, "joins");
                } else if (targetTable != null) {
                    // The join goes from the table that holds the foreign key to the referenced table (DESIGN.md section 8, rule 6).
                    boolean inverse = Lookup.attribute(rel, "mappedBy") != null;
                    String kind = rel.getNameAsString().substring(rel.getNameAsString().lastIndexOf('.') + 1);
                    if (inverse || kind.equals("ManyToMany")) continue;
                    if (kind.equals("OneToMany")) edge(targetTable, ownerTable, "joins");
                    else edge(ownerTable, targetTable, "joins");
                }
            }
        }
    }

    private void sqlTables() {
        for (SqlFileCatalog.Table t : sql.tables()) {
            if (resolve(t.name()) == null) {
                addTable(t.name(), "", t.file(), t.line(), "Table " + t.name());
            }
        }
        for (SqlFileCatalog.ForeignKey fk : sql.foreignKeys()) {
            String from = resolve(fk.from());
            String to = resolve(fk.to());
            if (from != null && to != null) edge(from, to, "joins");
        }
    }

    /** Table node id for a table name in SQL text. Creates a node for a table that no entity maps, when the SQL scripts allow it. */
    private String tableIdForSql(String name) {
        String id = resolve(name);
        if (id != null) return id;
        if (!sql.isKnownTable(name)) {
            ctx.count("sqlTablesUnknown", 1);
            return null;
        }
        SqlFileCatalog.Table def = sql.findTable(name);
        return addTable(name, "", def == null ? "" : def.file(), def == null ? null : def.line(),
                "Table " + name);
    }

    // ---------------------------------------------------------------- procedures

    private String procNode(String name, String file, Integer line, String summary) {
        String id = "db:proc:" + name;
        if (!ctx.graph.hasNode(id)) {
            GraphNode n = new GraphNode(id, name, "StoredProcedure", "db", "Procedure", "Procedure", file, line, line);
            n.summary = summary;
            n.hash = hash(summary);
            ctx.graph.addNode(n);
            ctx.count("procedures", 1);
        }
        return id;
    }

    /** Procedure node id for a name that code or SQL passes. Null when the name is not a procedure name. */
    private String procRef(String raw) {
        String n = TableNames.normalize(raw);
        if (n == null) return null;
        String canonical = sql.resolveProcedure(n);
        String name = canonical != null ? canonical : n;
        return procNode(name, "", null, "Stored procedure " + name);
    }

    private static String list(Set<String> names) {
        List<String> sorted = new ArrayList<>(names);
        sorted.sort(String.CASE_INSENSITIVE_ORDER);
        return String.join(", ", sorted.subList(0, Math.min(8, sorted.size())));
    }

    private void sqlProcedures() {
        for (SqlFileCatalog.Proc p : sql.procedures()) {
            String summary = "Stored procedure " + p.name()
                    + (p.reads().isEmpty() ? "" : "; reads " + list(p.reads()))
                    + (p.writes().isEmpty() ? "" : "; writes " + list(p.writes()));
            String id = procNode(p.name(), p.file(), p.line(), summary.length() > 500 ? summary.substring(0, 500) : summary);
            List<String> calls = new ArrayList<>(p.calls());
            calls.sort(String.CASE_INSENSITIVE_ORDER);
            for (String c : calls) {
                String target = sql.resolveProcedure(c);
                if (target != null) edge(id, "db:proc:" + target, "executes");
            }
            for (String r : p.reads()) edge(id, tableIdForSql(r), "reads");
            for (String w : p.writes()) edge(id, tableIdForSql(w), "writes");
        }
    }

    // ---------------------------------------------------------------- named queries

    private void collectNamed() {
        for (TypeDeclaration<?> td : ctx.typesByFqn.values()) {
            for (AnnotationExpr a : td.getAnnotations()) {
                String n = a.getNameAsString();
                if (n.endsWith("NamedQueries") || n.endsWith("NamedNativeQueries") || n.endsWith("NamedStoredProcedureQueries")) {
                    for (Expression x : Lookup.elements(Lookup.attribute(a, "value"))) if (x.isAnnotationExpr()) readNamed(x.asAnnotationExpr());
                } else readNamed(a);
            }
        }
    }

    private void readNamed(AnnotationExpr a) {
        String n = a.getNameAsString();
        String name = lookup.stringAttribute(a, "name");
        if (name == null) return;
        if (n.endsWith("NamedNativeQuery") || n.endsWith("NamedQuery")) {
            Expression q = Lookup.attribute(a, "query");
            String text = q == null ? null : lookup.evalString(q, a);
            if (text != null) namedQueries.putIfAbsent(name, new Named(text, n.endsWith("NamedNativeQuery")));
        } else if (n.endsWith("NamedStoredProcedureQuery")) {
            String proc = lookup.stringAttribute(a, "procedureName");
            if (proc != null) namedProcedures.putIfAbsent(name, proc);
        }
    }

    // ---------------------------------------------------------------- query text

    /** Cleans query text. Returns null when the text is built at run time and the table position is unknown. */
    private String prepare(String raw) {
        if (raw == null) return null;
        String cleaned = SqlTables.clean(raw);
        if (cleaned.indexOf(UNKNOWN) < 0) return cleaned;
        if (cleaned.replace(String.valueOf(UNKNOWN), "").isBlank() || DYNAMIC_POSITION.matcher(cleaned).find()) {
            ctx.count("sqlDynamic", 1);
            return null;
        }
        return cleaned.replace(UNKNOWN, '?');
    }

    private void applySql(String caller, String raw) {
        if (caller == null) return;
        String text = prepare(raw);
        if (text == null) return;
        SqlTables.Result r = SqlTables.parse(text);
        boolean any = false;
        for (String t : r.reads()) { String id = tableIdForSql(t); if (id != null) { edge(caller, id, "reads"); any = true; } }
        for (String t : r.writes()) { String id = tableIdForSql(t); if (id != null) { edge(caller, id, "writes"); any = true; } }
        for (String p : r.executes()) { String id = procRef(p); if (id != null) { edge(caller, id, "executes"); any = true; } }
        done(any, raw);
    }

    private void done(boolean any, String raw) {
        if (any) ctx.count("queriesParsed", 1);
        else if (raw.indexOf(UNKNOWN) >= 0) ctx.count("sqlDynamic", 1);
        else ctx.count("queriesFailed", 1);
    }

    private void applyJpql(String caller, String raw, EntityModel.Entity own, boolean forceWrite) {
        if (caller == null) return;
        String text = raw;
        if (text.contains("#{#entityName}")) {
            if (own == null) { ctx.count("queriesFailed", 1); return; }
            text = text.replace("#{#entityName}", own.jpaName);
        }
        String prepared = prepare(text);
        if (prepared == null) return;
        JpqlEntities.Result r = JpqlEntities.parse(prepared);
        Map<String, EntityModel.Entity> aliases = new HashMap<>();
        Set<EntityModel.Entity> reads = new LinkedHashSet<>();
        Set<EntityModel.Entity> writes = new LinkedHashSet<>();
        for (String w : r.writes()) { EntityModel.Entity e = model.find(w); if (e != null) writes.add(e); }
        for (JpqlEntities.Binding b : r.bindings()) {
            EntityModel.Entity e = jpqlEntity(b.name(), aliases);
            if (e != null) aliases.put(b.alias(), e);
        }
        for (String name : r.reads()) {
            EntityModel.Entity e = jpqlEntity(name, aliases);
            if (e != null && !writes.contains(e)) reads.add(e);
        }
        if (forceWrite && writes.isEmpty()) { writes.addAll(reads); reads.clear(); }
        boolean any = false;
        for (EntityModel.Entity e : reads) { String id = tableIdOf(e); if (id != null) { edge(caller, id, "reads"); any = true; } }
        for (EntityModel.Entity e : writes) { String id = tableIdOf(e); if (id != null) { edge(caller, id, "writes"); any = true; } }
        done(any, text);
    }

    private EntityModel.Entity jpqlEntity(String name, Map<String, EntityModel.Entity> aliases) {
        int dot = name.indexOf('.');
        if (dot > 0) {
            EntityModel.Entity base = aliases.get(name.substring(0, dot));
            if (base != null && name.indexOf('.', dot + 1) < 0) {
                String target = base.relationTargets.get(name.substring(dot + 1));
                return target == null ? null : model.byFqn.get(target);
            }
            return model.find(name);
        }
        return model.find(name);
    }

    // ---------------------------------------------------------------- repositories

    private void repositories() {
        for (Map.Entry<String, TypeDeclaration<?>> t : ctx.typesByFqn.entrySet()) {
            if (!(t.getValue() instanceof ClassOrInterfaceDeclaration decl) || !decl.isInterface()) continue;
            if (Lookup.annotation(decl, "NoRepositoryBean") != null) continue;
            RepoState st = new RepoState();
            AnnotationExpr def = Lookup.annotation(decl, "RepositoryDefinition");
            if (def != null) {
                String dc = Lookup.classLiteral(Lookup.attribute(def, "domainClass"));
                if (dc != null) st.entity = lookup.qualifiedText(dc, decl);
                String ic = Lookup.classLiteral(Lookup.attribute(def, "idClass"));
                if (ic != null) st.idType = lookup.qualifiedText(ic, decl);
                st.libs.add("Repository");
            }
            walk(decl, new HashMap<>(), st, 0);
            if (st.libs.isEmpty() || st.ambiguous || st.entity == null) continue;
            EntityModel.Entity entity = model.byFqn.get(st.entity);
            if (entity == null) continue;
            Repo repo = new Repo(decl, t.getKey(), entity, st.idType, ClosedSignatures.closure(st.libs), st.libFqns);
            repos.put(t.getKey(), repo);
            ctx.count("repositories", 1);
            repoMethods(repo);
        }
    }

    private void walk(ClassOrInterfaceDeclaration decl, Map<String, String> bind, RepoState st, int depth) {
        if (depth > 10) return;
        for (ClassOrInterfaceType ext : decl.getExtendedTypes()) {
            String simple = ext.getNameAsString();
            List<String> args = new ArrayList<>();
            if (ext.getTypeArguments().isPresent()) {
                for (var a : ext.getTypeArguments().get()) {
                    String text = a.asString();
                    args.add(bind.containsKey(text) ? bind.get(text) : lookup.qualifiedText(text, decl));
                }
            }
            String projectFqn = lookup.resolveType(ext.getNameWithScope(), decl);
            if (projectFqn != null) {
                if (lookup.decl(projectFqn) instanceof ClassOrInterfaceDeclaration base && base.isInterface()) {
                    Map<String, String> next = new HashMap<>();
                    for (int i = 0; i < base.getTypeParameters().size() && i < args.size(); i++) next.put(base.getTypeParameter(i).getNameAsString(), args.get(i));
                    walk(base, next, st, depth + 1);
                }
            } else if (LIB_REPOS.contains(simple)) {
                st.libs.add(simple);
                String written = lookup.qualifiedText(ext.getNameWithScope(), decl);
                if (written.contains(".")) st.libFqns.putIfAbsent(simple, written);
                if (!args.isEmpty()) {
                    if (st.entity == null) st.entity = args.get(0);
                    else if (!st.entity.equals(args.get(0))) st.ambiguous = true;
                    boolean hasId = !(simple.equals("JpaSpecificationExecutor") || simple.equals("QueryByExampleExecutor") || simple.equals("QuerydslPredicateExecutor"));
                    if (hasId && args.size() >= 2 && st.idType == null) st.idType = args.get(1);
                }
            }
        }
    }

    // ---------------------------------------------------------------- MyBatis

    private static final Set<String> MYBATIS_SQL = Set.of("Select", "Insert", "Update", "Delete");

    /** A mapper type and its methods are data access: layer Repository, unless a more specific layer is already set. */
    private void mapperLayer(com.github.javaparser.ast.Node decl) {
        io.codegraph.java.model.GraphNode n = ctx.nodeOf(decl);
        if (n != null && (n.layer == null || n.layer.equals("Other"))) n.layer = "Repository";
    }

    /**
     * MyBatis: SQL in the annotations @Select, @Insert, @Update, @Delete of a mapper interface, and SQL in mapper XML
     * files (namespace = mapper interface, id = method name). The method gets reads, writes and executes edges.
     */
    private void myBatis() {
        for (io.codegraph.java.pipeline.SourceUnit u : ctx.units) {
            for (ClassOrInterfaceDeclaration t : u.cu().findAll(ClassOrInterfaceDeclaration.class)) {
                if (!t.isInterface()) continue;
                // MapStruct has an annotation with the same name. Only the MyBatis one makes the type a mapper.
                boolean mapper = Lookup.annotation(t, "Mapper") != null && u.cu().getImports().stream()
                        .anyMatch(i -> i.getNameAsString().startsWith("org.apache.ibatis"));
                for (MethodDeclaration m : t.getMethods()) {
                    for (AnnotationExpr a : m.getAnnotations()) {
                        if (!MYBATIS_SQL.contains(a.getName().getIdentifier())) continue;
                        Expression v = Lookup.attribute(a, "value");
                        if (v == null) continue;
                        StringBuilder text = new StringBuilder();
                        if (v instanceof com.github.javaparser.ast.expr.ArrayInitializerExpr arr) {
                            for (Expression x : arr.getValues()) text.append(lookup.evalString(x, a)).append(' ');
                        } else {
                            text.append(lookup.evalString(v, a));
                        }
                        String id = ctx.idOf(m);
                        if (id == null) continue;
                        mapper = true;
                        ctx.count("mybatisStatements", 1);
                        applySql(id, MyBatisXml.sqlText(text.toString(), null));
                        mapperLayer(m);
                    }
                }
                if (mapper) {
                    mapperLayer(t);
                    for (MethodDeclaration m : t.getMethods()) mapperLayer(m);
                }
            }
        }
        for (MyBatisXml.Statement st : MyBatisXml.scan(ctx.options == null ? null : ctx.options.root)) {
            com.github.javaparser.ast.body.TypeDeclaration<?> type = ctx.typesByFqn.get(st.namespace());
            if (type == null) { ctx.count("mybatisNoMapperType", 1); continue; }
            mapperLayer(type);
            for (MethodDeclaration m : type.getMethodsByName(st.id())) {
                String id = ctx.idOf(m);
                if (id == null) continue;
                ctx.count("mybatisStatements", 1);
                applySql(id, st.sql());
                mapperLayer(m);
            }
        }
    }

    private void repoMethods(Repo repo) {
        String entityTable = tableIdOf(repo.entity());
        for (MethodDeclaration m : repo.decl().getMethods()) {
            if (m.getBody().isPresent()) continue;
            String id = ctx.idOf(m);
            if (id == null) continue;
            AnnotationExpr proc = Lookup.annotation(m, "Procedure");
            AnnotationExpr query = Lookup.annotation(m, "Query");
            boolean modifying = Lookup.annotation(m, "Modifying") != null;
            if (proc != null) {
                procedureMethod(id, m, proc, repo);
            } else if (query != null) {
                Expression v = Lookup.attribute(query, "value");
                String text = v == null ? null : lookup.evalString(v, query);
                boolean isNative = Lookup.boolAttribute(query, "nativeQuery");
                if (text == null || text.replace(String.valueOf(UNKNOWN), "").isBlank()) {
                    String qn = lookup.stringAttribute(query, "name");
                    Named named = qn == null ? null : namedQueries.get(qn);
                    if (named == null) { ctx.count(v == null ? "queriesFailed" : "sqlDynamic", 1); continue; }
                    text = named.text();
                    isNative = named.isNative();
                }
                if (isNative) applySql(id, text);
                else applyJpql(id, text, repo.entity(), modifying);
            } else {
                Named named = namedQueries.get(repo.entity().jpaName + "." + m.getNameAsString());
                if (named != null) {
                    if (named.isNative()) applySql(id, named.text());
                    else applyJpql(id, named.text(), repo.entity(), modifying);
                    continue;
                }
                DerivedQuery.Kind kind = DerivedQuery.classify(m.getNameAsString());
                if (kind == DerivedQuery.Kind.NONE || entityTable == null) continue;
                edge(id, entityTable, kind == DerivedQuery.Kind.WRITE ? "writes" : "reads");
            }
        }
    }

    private void procedureMethod(String id, MethodDeclaration m, AnnotationExpr proc, Repo repo) {
        String name = lookup.stringAttribute(proc, "procedureName");
        if (name == null) name = lookup.stringAttribute(proc, "value");
        if (name == null) {
            String qn = lookup.stringAttribute(proc, "name");
            if (qn != null) name = namedProcedures.get(qn);
            else {
                name = namedProcedures.get(repo.entity().jpaName + "." + m.getNameAsString());
                if (name == null) name = m.getNameAsString();
            }
        }
        String target = name == null ? null : procRef(name);
        if (target == null) ctx.count("queriesFailed", 1);
        else edge(id, target, "executes");
    }

    // ---------------------------------------------------------------- external calls

    private static String simpleName(String type) {
        if (type == null) return "";
        String t = type.replaceAll("<.*>", "").trim();
        return t.substring(t.lastIndexOf('.') + 1);
    }

    private static boolean prefixOk(String type, String[] prefixes) {
        if (type == null) return false;
        String t = type.replaceAll("<.*>", "").trim();
        if (!t.contains(".")) return true;
        for (String p : prefixes) if (t.startsWith(p)) return true;
        return false;
    }

    private void externalCalls() {
        for (ExternalCall c : new ArrayList<>(ctx.externalCalls)) {
            if (c.callerId() == null || c.expr() == null) continue;
            try {
                dispatch(c);
            } catch (RuntimeException e) {
                ctx.count("persistenceCallErrors", 1);
            }
        }
    }

    private void dispatch(ExternalCall c) {
        String type = c.receiverType();
        if (c.receiverIsProjectType()) {
            Repo repo = repos.get(type);
            if (repo != null) closed(c, repo);
            return;
        }
        String simple = simpleName(type);
        if (EM_TYPES.contains(simple) && prefixOk(type, EM_PREFIXES)) entityManager(c);
        else if ((CRITERIA_QUERY.contains(simple) || CRITERIA_MODIFY.contains(simple) || simple.equals("CriteriaBuilder")) && prefixOk(type, EM_PREFIXES)) criteria(c, simple);
        else jdbc(c, simple, type);
    }

    // ---- closed generic repository nodes

    private String argHint(Expression e) {
        String t = lookup.typeTextOf(e);
        if (t != null) return t;
        if (e instanceof MethodCallExpr mc && mc.getScope().isPresent()) return mc.getScope().get().toString();
        if (e instanceof ObjectCreationExpr o) return o.getType().getNameWithScope();
        return null;
    }

    private void closed(ExternalCall c, Repo repo) {
        String entityTable = tableIdOf(repo.entity());
        if (entityTable == null) return;
        List<ClosedSignatures.Sig> cands = new ArrayList<>();
        for (ClosedSignatures.Sig s : ClosedSignatures.ALL) {
            if (s.name().equals(c.method()) && s.argc() == c.argCount() && repo.libs().contains(s.owner())) cands.add(s);
        }
        if (cands.isEmpty()) return;
        List<String> hints = new ArrayList<>();
        for (Expression a : c.expr().getArguments()) hints.add(argHint(a));
        ClosedSignatures.Sig sig = ClosedSignatures.select(cands, hints);
        if (sig == null) {
            boolean sameKind = cands.stream().allMatch(s -> s.write() == cands.get(0).write());
            ctx.count("closedUnresolved", 1);
            if (sameKind) edge(c.callerId(), entityTable, cands.get(0).write() ? "writes" : "reads");
            return;
        }
        String idArg = repo.idType() == null ? "java.io.Serializable" : repo.idType();
        // The declaring type is the direct library supertype in the extends clause (DESIGN.md section 8, rule 3).
        String ownerSimple = sig.owner();
        for (String d : repo.libFqns().keySet()) {
            if (ClosedSignatures.closure(Set.of(d)).contains(sig.owner())) { ownerSimple = d; break; }
        }
        String ownerFqn = ownerSimple.equals(sig.owner()) ? sig.ownerFqn() : repo.libFqns().get(ownerSimple);
        int typeArgs = ownerSimple.equals("JpaSpecificationExecutor") || ownerSimple.equals("QueryByExampleExecutor") || ownerSimple.equals("QuerydslPredicateExecutor") ? 1 : 2;
        String args = repo.entity().fqn + (typeArgs == 2 ? ", " + idArg : "");
        String id = ownerFqn + "<" + args + ">." + sig.name() + "(" + sig.params().replace(" ", "") + ")";
        if (!ctx.graph.hasNode(id)) {
            String pkg = repo.fqn().contains(".") ? repo.fqn().substring(0, repo.fqn().lastIndexOf('.')) : "";
            var cu = Lookup.cuOf(repo.decl());
            if (cu != null) pkg = cu.getPackageDeclaration().map(p -> p.getNameAsString()).orElse("");
            Integer line = typeLine(repo.decl());
            GraphNode n = new GraphNode(id, sig.name(), repo.fqn(), pkg, "Repository", "Method", ctx.typeFiles.get(repo.decl()), line, line);
            n.role = "closed-generic";
            n.hash = hash(id);
            ctx.graph.addNode(n);
            ctx.count("closedNodes", 1);
            edge(ctx.idOf(repo.decl()), id, "contains");
            edge(id, entityTable, sig.write() ? "writes" : "reads");
        }
        edge(c.callerId(), id, "calls");
    }

    // ---- EntityManager and Hibernate Session

    private EntityModel.Entity entityOfClassLiteral(Expression e) {
        String text = Lookup.classLiteral(e);
        if (text == null) return null;
        String fqn = lookup.resolveType(text, e);
        return fqn == null ? null : model.byFqn.get(fqn);
    }

    private EntityModel.Entity entityOfValue(Expression e) {
        String text = lookup.typeTextOf(e);
        if (text == null) return null;
        String fqn = lookup.resolveType(text, e);
        return fqn == null ? null : model.byFqn.get(fqn);
    }

    private boolean isStringTyped(Expression e) {
        String t = lookup.typeTextOf(e);
        return t != null && (t.equals("String") || t.equals("java.lang.String"));
    }

    private boolean looksLikeText(Expression e) {
        return e instanceof StringLiteralExpr || e instanceof TextBlockLiteralExpr || (e instanceof BinaryExpr b && b.getOperator() == BinaryExpr.Operator.PLUS);
    }

    private boolean notText(Expression e) {
        return e instanceof LambdaExpr || e instanceof MethodReferenceExpr || e instanceof ObjectCreationExpr || e instanceof ClassExpr;
    }

    private void writeOrReadByValue(ExternalCall c, String type) {
        for (Expression a : c.expr().getArguments()) {
            EntityModel.Entity e = entityOfValue(a);
            if (e != null) { edge(c.callerId(), tableIdOf(e), type); return; }
        }
    }

    private void entityManager(ExternalCall c) {
        String m = c.method();
        List<Expression> args = c.expr().getArguments();
        String caller = c.callerId();
        if (EM_WRITE.contains(m) && !args.isEmpty()) {
            writeOrReadByValue(c, "writes");
        } else if (m.equals("refresh") && !args.isEmpty()) {
            writeOrReadByValue(c, "reads");
        } else if (EM_READ_BY_CLASS.contains(m) && !args.isEmpty()) {
            EntityModel.Entity e = entityOfClassLiteral(args.get(0));
            if (e != null) edge(caller, tableIdOf(e), "reads");
        } else if ((m.equals("createQuery") || m.equals("createSelectionQuery") || m.equals("createMutationQuery")) && !args.isEmpty()) {
            Expression a = args.get(0);
            if (notText(a)) return;
            String text = lookup.evalString(a, a);
            if (looksLikeText(a) || isStringTyped(a) || !text.replace(String.valueOf(UNKNOWN), "").isBlank()) applyJpql(caller, text, null, false);
        } else if ((m.equals("createNativeQuery") || m.equals("createSQLQuery")) && !args.isEmpty()) {
            if (notText(args.get(0))) return;
            applySql(caller, lookup.evalString(args.get(0), args.get(0)));
        } else if ((m.equals("createNamedQuery") || m.equals("getNamedQuery") || m.equals("createNamedSelectionQuery") || m.equals("createNamedMutationQuery")) && !args.isEmpty()) {
            String name = lookup.evalString(args.get(0), args.get(0));
            if (name.indexOf(UNKNOWN) >= 0) { ctx.count("sqlDynamic", 1); return; }
            Named named = namedQueries.get(name);
            if (named == null) { ctx.count("queriesFailed", 1); return; }
            if (named.isNative()) applySql(caller, named.text());
            else applyJpql(caller, named.text(), null, false);
        } else if (m.equals("createStoredProcedureQuery") && !args.isEmpty()) {
            String name = lookup.evalString(args.get(0), args.get(0));
            if (name.indexOf(UNKNOWN) >= 0) { ctx.count("sqlDynamic", 1); return; }
            String id = procRef(name);
            if (id != null) { edge(caller, id, "executes"); ctx.count("queriesParsed", 1); }
        } else if (m.equals("createNamedStoredProcedureQuery") && !args.isEmpty()) {
            String name = lookup.evalString(args.get(0), args.get(0));
            String proc = namedProcedures.get(name);
            String id = proc == null ? null : procRef(proc);
            if (id != null) { edge(caller, id, "executes"); ctx.count("queriesParsed", 1); }
            else ctx.count("queriesFailed", 1);
        }
    }

    private void criteria(ExternalCall c, String simple) {
        List<Expression> args = c.expr().getArguments();
        if (args.isEmpty()) return;
        EntityModel.Entity e = entityOfClassLiteral(args.get(0));
        if (e == null) return;
        if (c.method().equals("from")) {
            if (CRITERIA_QUERY.contains(simple)) edge(c.callerId(), tableIdOf(e), "reads");
            else if (CRITERIA_MODIFY.contains(simple)) edge(c.callerId(), tableIdOf(e), "writes");
        } else if (simple.equals("CriteriaBuilder") && (c.method().equals("createCriteriaUpdate") || c.method().equals("createCriteriaDelete"))) {
            edge(c.callerId(), tableIdOf(e), "writes");
        }
    }

    // ---- JDBC

    private boolean sqlArgUsable(Expression a) {
        if (notText(a) || a.isArrayInitializerExpr() || a.isArrayCreationExpr() || a.isNullLiteralExpr()) return false;
        if (looksLikeText(a)) return true;
        String t = lookup.typeTextOf(a);
        return t == null || t.equals("String") || t.equals("java.lang.String");
    }

    private void jdbc(ExternalCall c, String simple, String type) {
        List<Expression> args = c.expr().getArguments();
        String m = c.method();
        if (!prefixOk(type, JDBC_PREFIXES) || args.isEmpty()) return;
        boolean sqlCall = (JDBC_TEMPLATES.contains(simple) && JDBC_TEMPLATE_METHODS.contains(m))
                || ((simple.equals("JdbcClient") || simple.equals("DatabaseClient")) && m.equals("sql"))
                || (simple.equals("Connection") && (m.equals("prepareStatement") || m.equals("prepareCall") || m.equals("nativeSQL")))
                || (STATEMENTS.contains(simple) && STATEMENT_METHODS.contains(m));
        if (sqlCall) {
            if (sqlArgUsable(args.get(0))) applySql(c.callerId(), lookup.evalString(args.get(0), args.get(0)));
        } else if (simple.equals("SimpleJdbcCall") && (m.equals("withProcedureName") || m.equals("withFunctionName"))) {
            String name = lookup.evalString(args.get(0), args.get(0));
            if (name.indexOf(UNKNOWN) >= 0) { ctx.count("sqlDynamic", 1); return; }
            String schema = null;
            for (Expression s = c.expr().getScope().orElse(null); s instanceof MethodCallExpr mc; s = mc.getScope().orElse(null)) {
                if (mc.getNameAsString().equals("withSchemaName") && mc.getArguments().size() == 1) {
                    String v = lookup.evalString(mc.getArgument(0), mc);
                    if (v.indexOf(UNKNOWN) < 0) { schema = v; break; }
                }
            }
            String id = procRef(schema == null ? name : schema + "." + name);
            if (id != null) { edge(c.callerId(), id, "executes"); ctx.count("queriesParsed", 1); }
        } else if (simple.equals("SimpleJdbcInsert") && m.equals("withTableName")) {
            String name = lookup.evalString(args.get(0), args.get(0));
            if (name.indexOf(UNKNOWN) >= 0) { ctx.count("sqlDynamic", 1); return; }
            String n = TableNames.normalize(name);
            String id = n == null ? null : tableIdForSql(TableNames.stripSchema(n));
            if (id != null) { edge(c.callerId(), id, "writes"); ctx.count("queriesParsed", 1); }
        }
    }
}
