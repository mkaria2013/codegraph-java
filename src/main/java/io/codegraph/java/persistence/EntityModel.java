package io.codegraph.java.persistence;

import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.Expression;
import io.codegraph.java.pipeline.ExtractionContext;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Entities of the project: JPA annotations and Hibernate hbm.xml files. */
final class EntityModel {
    /** One entity type. tableName is null when the table name cannot be read. */
    static final class Entity {
        final String fqn;
        final TypeDeclaration<?> decl;
        final String jpaName;
        String tableName;
        Entity tableOwner;       // entity whose table this entity uses (itself, or the root of a SINGLE_TABLE tree)
        final List<String> secondaryTables = new ArrayList<>();
        final Map<String, String> relationTargets = new LinkedHashMap<>();   // field name -> target entity fqn
        boolean fromXml;

        Entity(String fqn, TypeDeclaration<?> decl, String jpaName) { this.fqn = fqn; this.decl = decl; this.jpaName = jpaName; }
    }

    final Map<String, Entity> byFqn = new LinkedHashMap<>();
    private final Map<String, List<Entity>> byJpaName = new LinkedHashMap<>();
    private final Lookup lookup;
    int tablesUnreadable;

    EntityModel(Lookup lookup) { this.lookup = lookup; }

    boolean isEntity(String fqn) { return fqn != null && byFqn.containsKey(fqn); }

    /** Entity for a name in a query: a fully qualified name, an entity name, or a simple class name. Null when none or not unique. */
    Entity find(String name) {
        Entity e = byFqn.get(name);
        if (e != null) return e;
        if (name.contains(".")) return null;
        List<Entity> list = byJpaName.get(name);
        if (list != null) return list.size() == 1 ? list.get(0) : null;
        Entity found = null;
        for (Entity c : byFqn.values()) {
            if (c.decl.getNameAsString().equals(name)) {
                if (found != null) return null;
                found = c;
            }
        }
        return found;
    }

    void collect(ExtractionContext ctx, Path root) {
        for (Map.Entry<String, TypeDeclaration<?>> t : ctx.typesByFqn.entrySet()) {
            TypeDeclaration<?> td = t.getValue();
            AnnotationExpr entity = Lookup.annotation(td, "Entity");
            if (entity == null) continue;
            String name = lookup.stringAttribute(entity, "name");
            Entity e = new Entity(t.getKey(), td, name != null ? name : td.getNameAsString());
            byFqn.put(t.getKey(), e);
            byJpaName.computeIfAbsent(e.jpaName, k -> new ArrayList<>()).add(e);
        }
        readXml(ctx, root);
        for (Entity e : byFqn.values()) {
            if (e.fromXml) continue;
            resolveTable(e);
        }
        for (Entity e : byFqn.values()) collectRelations(e);
    }

    // ---- tables ----

    private void resolveTable(Entity e) {
        Entity parent = entityParent(e);
        if (parent != null) {
            Entity root = parent;
            for (Entity p = entityParent(root); p != null; p = entityParent(p)) root = p;
            AnnotationExpr inh = Lookup.annotation(root.decl, "Inheritance");
            String strategy = inh == null ? "SINGLE_TABLE" : String.valueOf(Lookup.enumAttribute(inh, "strategy"));
            if (strategy.equals("SINGLE_TABLE") || strategy.equals("null")) {
                if (root.tableOwner == null && !root.fromXml) resolveTable(root);
                e.tableOwner = root.tableOwner == null ? root : root.tableOwner;
                e.tableName = e.tableOwner.tableName;
                return;
            }
        }
        AnnotationExpr table = Lookup.annotation(e.decl, "Table");
        e.tableOwner = e;
        if (table != null && lookup.stringAttributeUnreadable(table, "name")) {
            e.tableName = null;
            tablesUnreadable++;
        } else {
            String name = table == null ? null : lookup.stringAttribute(table, "name");
            e.tableName = name != null ? name : e.jpaName;
        }
        AnnotationExpr secondary = Lookup.annotation(e.decl, "SecondaryTable");
        if (secondary != null) addSecondary(e, secondary);
        AnnotationExpr secondaries = Lookup.annotation(e.decl, "SecondaryTables");
        if (secondaries != null) for (Expression x : Lookup.elements(Lookup.attribute(secondaries, "value"))) {
            if (x.isAnnotationExpr()) addSecondary(e, x.asAnnotationExpr());
        }
    }

    private void addSecondary(Entity e, AnnotationExpr a) {
        String n = lookup.stringAttribute(a, "name");
        if (n != null) e.secondaryTables.add(n);
    }

    /** Nearest entity among the superclasses. Mapped superclasses and plain classes in between are skipped. */
    Entity entityParent(Entity e) {
        TypeDeclaration<?> cur = e.decl;
        for (int depth = 0; depth < 20; depth++) {
            TypeDeclaration<?> sup = superclass(cur);
            if (sup == null) return null;
            Entity p = byFqn.get(lookup.fqnOf(sup));
            if (p != null) return p;
            cur = sup;
        }
        return null;
    }

    TypeDeclaration<?> superclass(TypeDeclaration<?> td) {
        if (!(td instanceof ClassOrInterfaceDeclaration c) || c.isInterface() || c.getExtendedTypes().isEmpty()) return null;
        String fqn = lookup.resolveType(c.getExtendedTypes(0).getNameWithScope(), td);
        return lookup.decl(fqn);
    }

    // ---- relations ----

    private void collectRelations(Entity e) {
        TypeDeclaration<?> cur = e.decl;
        for (int depth = 0; depth < 20 && cur != null; depth++) {
            boolean own = cur == e.decl;
            if (own || Lookup.annotation(cur, "MappedSuperclass") != null) {
                for (BodyDeclaration<?> m : cur.getMembers()) {
                    if (!(m instanceof FieldDeclaration f)) continue;
                    AnnotationExpr rel = Lookup.annotation(f, "ManyToOne", "OneToMany", "OneToOne", "ManyToMany");
                    if (rel == null) continue;
                    String target = relationTarget(f, rel);
                    for (VariableDeclarator v : f.getVariables()) {
                        if (target != null) e.relationTargets.putIfAbsent(v.getNameAsString(), target);
                    }
                }
            }
            cur = superclass(cur);
        }
    }

    /** Fields of the entity and of its mapped superclasses that have a relation or collection-table annotation. */
    List<FieldDeclaration> annotatedFields(Entity e) {
        List<FieldDeclaration> out = new ArrayList<>();
        TypeDeclaration<?> cur = e.decl;
        for (int depth = 0; depth < 20 && cur != null; depth++) {
            if (cur == e.decl || Lookup.annotation(cur, "MappedSuperclass") != null) {
                for (BodyDeclaration<?> m : cur.getMembers()) {
                    if (m instanceof FieldDeclaration f && Lookup.annotation(f, "ManyToOne", "OneToMany", "OneToOne", "ManyToMany", "ElementCollection") != null) out.add(f);
                }
            }
            cur = superclass(cur);
        }
        return out;
    }

    /** Fully qualified name of the entity at the other side of a relation field, or null. */
    String relationTarget(FieldDeclaration f, AnnotationExpr rel) {
        Expression te = Lookup.attribute(rel, "targetEntity");
        String typeText = Lookup.classLiteral(te);
        if (typeText == null && f.getVariables().size() > 0) {
            var type = f.getVariable(0).getType();
            String arg = Lookup.firstTypeArgument(type);
            typeText = arg != null ? arg : type.asString();
        }
        if (typeText == null) return null;
        String fqn = lookup.resolveType(typeText.replaceAll("^\\?\\s*extends\\s+", ""), f);
        return isEntity(fqn) ? fqn : null;
    }

    // ---- hbm.xml ----

    private void readXml(ExtractionContext ctx, Path root) {
        if (root == null || !Files.isDirectory(root)) return;
        List<Path> files = new ArrayList<>();
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes a) {
                    String n = dir.getFileName() == null ? "" : dir.getFileName().toString().toLowerCase(Locale.ROOT);
                    return !dir.equals(root) && Set.of("target", "build", ".git", "node_modules", "out", ".gradle").contains(n) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                    if (f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".hbm.xml") && a.size() < 4_000_000) files.add(f);
                    return FileVisitResult.CONTINUE;
                }

                @Override public FileVisitResult visitFileFailed(Path f, IOException e) { return FileVisitResult.CONTINUE; }
            });
        } catch (IOException e) { /* A folder that cannot be read is skipped. */ }
        for (Path f : files) {
            try {
                readXmlText(new String(Files.readAllBytes(f), StandardCharsets.UTF_8));
            } catch (Exception e) {
                ctx.warn("hbm.xml not read: " + root.relativize(f).toString().replace('\\', '/'));
            }
        }
    }

    /** Reads one hbm.xml text. Does not load the DTD and does not use the network. */
    void readXmlText(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        DocumentBuilder builder = factory.newDocumentBuilder();
        builder.setEntityResolver((publicId, systemId) -> new InputSource(new StringReader("")));
        Document doc = builder.parse(new InputSource(new StringReader(xml)));
        String pkg = doc.getDocumentElement().getAttribute("package");
        for (String tag : new String[] {"class", "joined-subclass", "union-subclass"}) {
            NodeList list = doc.getElementsByTagName(tag);
            for (int i = 0; i < list.getLength(); i++) {
                Element el = (Element) list.item(i);
                String name = el.getAttribute("name");
                if (name.isEmpty()) continue;
                String fqn = ctxHas(name) ? name : (!pkg.isEmpty() && ctxHas(pkg + "." + name) ? pkg + "." + name : null);
                if (fqn == null || byFqn.containsKey(fqn)) continue;
                TypeDeclaration<?> td = lookup.decl(fqn);
                Entity e = new Entity(fqn, td, td.getNameAsString());
                e.fromXml = true;
                e.tableOwner = e;
                String table = el.getAttribute("table");
                e.tableName = table.isEmpty() ? td.getNameAsString() : table.replace("`", "").replace("\"", "");
                byFqn.put(fqn, e);
                byJpaName.computeIfAbsent(e.jpaName, k -> new ArrayList<>()).add(e);
            }
        }
    }

    private boolean ctxHas(String fqn) { return lookup.decl(fqn) != null; }
}
