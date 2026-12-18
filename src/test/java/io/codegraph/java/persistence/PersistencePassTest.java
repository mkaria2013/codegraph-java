package io.codegraph.java.persistence;

import io.codegraph.java.model.GraphNode;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PersistencePassTest {
    private static final String ENTITIES = """
            package demo;
            import jakarta.persistence.*;
            import java.util.*;
            @MappedSuperclass
            public abstract class BaseEntity { @Id Integer id; }
            """;
    private static final String OWNER = """
            package demo;
            import jakarta.persistence.*;
            import java.util.*;
            @Entity
            @Table(name = "owners")
            public class Owner extends BaseEntity {
                @OneToMany(mappedBy = "owner") private List<Pet> pets;
                @ManyToMany @JoinTable(name = "owner_clubs") private Set<Club> clubs;
            }
            """;
    private static final String PET = """
            package demo;
            import jakarta.persistence.*;
            @Entity
            public class Pet extends BaseEntity {
                @ManyToOne private Owner owner;
                @ManyToOne private PetType type;
            }
            """;
    private static final String PET_TYPE = """
            package demo;
            import jakarta.persistence.*;
            @Entity @Table(name = "pet_types")
            public class PetType extends BaseEntity { }
            """;
    private static final String CLUB = """
            package demo;
            import jakarta.persistence.*;
            @Entity(name = "ClubEntity")
            public class Club { }
            """;
    private static final String VEHICLES = """
            package demo;
            import jakarta.persistence.*;
            @Entity @Inheritance
            public abstract class Vehicle { }
            """;
    private static final String CAR = """
            package demo;
            import jakarta.persistence.*;
            @Entity
            public class Car extends Vehicle { }
            """;
    private static final String ANIMAL = """
            package demo;
            import jakarta.persistence.*;
            @Entity @Inheritance(strategy = InheritanceType.JOINED)
            public abstract class Animal { }
            """;
    private static final String DOG = """
            package demo;
            import jakarta.persistence.*;
            @Entity
            public class Dog extends Animal { }
            """;

    private static final String OWNER_REPO = """
            package demo;
            import org.springframework.data.jpa.repository.*;
            import org.springframework.data.repository.query.Param;
            import java.util.List;
            public interface OwnerRepository extends JpaRepository<Owner, Integer> {
                List<Owner> findByLastName(String lastName);
                long countByCity(String c);
                void deleteByLastName(String n);
                String getName();
                @Query("SELECT o FROM Owner o LEFT JOIN FETCH o.pets p WHERE o.id = :id")
                Owner loadWithPets(Integer id);
                @Query("SELECT DISTINCT o FROM #{#entityName} o WHERE o.x = 1")
                List<Owner> spel();
                @Modifying
                @Query("UPDATE Owner o SET o.city = :c")
                int changeCity(String c);
                @Query(value = "SELECT * FROM owners o JOIN pets p ON p.owner_id = o.id", nativeQuery = true)
                List<Object[]> nativeJoin();
                @Procedure("sp_cleanup")
                void cleanup();
            }
            """;
    private static final String PET_REPO = """
            package demo;
            import org.springframework.data.repository.CrudRepository;
            public interface PetRepository extends CrudRepository<Pet, Long> {
                java.util.List<Pet> findByName(String n);
            }
            """;

    private static Harness entities(String... more) {
        String[] base = {"BaseEntity.java", ENTITIES, "Owner.java", OWNER, "Pet.java", PET, "PetType.java", PET_TYPE, "Club.java", CLUB,
                "Vehicle.java", VEHICLES, "Car.java", CAR, "Animal.java", ANIMAL, "Dog.java", DOG};
        String[] all = new String[base.length + more.length];
        System.arraycopy(base, 0, all, 0, base.length);
        System.arraycopy(more, 0, all, base.length, more.length);
        return Harness.of(all);
    }

    @Test void entityTablesAndReferences() {
        Harness h = entities();
        GraphNode t = h.ctx.graph.node("table:owners");
        assertNotNull(t);
        assertEquals("Table", t.kind);
        assertEquals("Table", t.layer);
        assertEquals("Owner", t.cls);
        assertEquals("", t.ns);
        assertEquals("Table owners (entity Owner)", t.summary);
        assertEquals("Owner.java", t.file);
        assertNotNull(h.ctx.graph.node("table:Pet"));
        assertNotNull(h.ctx.graph.node("table:pet_types"));
        assertNotNull(h.ctx.graph.node("table:ClubEntity"));
        Set<String> refs = h.edges("references");
        assertTrue(refs.contains("demo.Owner -> table:owners"));
        assertTrue(refs.contains("demo.Pet -> table:Pet"));
        assertTrue(refs.contains("demo.Club -> table:ClubEntity"));
        assertFalse(refs.contains("demo.BaseEntity -> table:BaseEntity"));
        assertNull(h.ctx.graph.node("table:BaseEntity"));
    }

    @Test void inheritance() {
        Harness h = entities();
        assertTrue(h.edges("references").contains("demo.Car -> table:Vehicle"));
        assertNull(h.ctx.graph.node("table:Car"));
        assertTrue(h.edges("references").contains("demo.Dog -> table:Dog"));
        assertNotNull(h.ctx.graph.node("table:Animal"));
    }

    @Test void relationsGiveJoins() {
        Set<String> joins = entities().edges("joins");
        assertTrue(joins.contains("table:Pet -> table:owners"));
        assertTrue(joins.contains("table:Pet -> table:pet_types"));
        assertFalse(joins.contains("table:owners -> table:Pet"), "OneToMany(mappedBy): the foreign key is in Pet");
        assertTrue(joins.contains("table:owner_clubs -> table:owners"));
        assertTrue(joins.contains("table:owner_clubs -> table:ClubEntity"));
        assertNotNull(entities().ctx.graph.node("table:owner_clubs"));
    }

    @Test void derivedAndQueryMethodsOfARepository() {
        Harness h = entities("OwnerRepository.java", OWNER_REPO, "PetRepository.java", PET_REPO);
        Set<String> reads = h.edges("reads");
        Set<String> writes = h.edges("writes");
        assertTrue(reads.contains("demo.OwnerRepository.findByLastName -> table:owners"));
        assertTrue(reads.contains("demo.OwnerRepository.countByCity -> table:owners"));
        assertTrue(writes.contains("demo.OwnerRepository.deleteByLastName -> table:owners"));
        assertFalse(reads.contains("demo.OwnerRepository.getName -> table:owners"));
        // JPQL with path join gives the joined entity table too.
        assertTrue(reads.contains("demo.OwnerRepository.loadWithPets -> table:owners"));
        assertTrue(reads.contains("demo.OwnerRepository.loadWithPets -> table:Pet"));
        assertTrue(reads.contains("demo.OwnerRepository.spel -> table:owners"));
        assertTrue(writes.contains("demo.OwnerRepository.changeCity -> table:owners"));
        assertFalse(reads.contains("demo.OwnerRepository.changeCity -> table:owners"));
        assertTrue(reads.contains("demo.OwnerRepository.nativeJoin -> table:owners"));
        assertTrue(reads.contains("demo.OwnerRepository.nativeJoin -> table:Pet"), "pets matches table Pet by plural");
        assertTrue(h.edges("executes").contains("demo.OwnerRepository.cleanup -> db:proc:sp_cleanup"));
        // A repository of one entity never reads the table of another entity by a derived query.
        assertTrue(reads.contains("demo.PetRepository.findByName -> table:Pet"));
        assertFalse(reads.contains("demo.PetRepository.findByName -> table:owners"));
        assertEquals(2, h.stat("repositories"));
    }

    private static final String SERVICE = """
            package demo;
            public class OwnerService {
                private OwnerRepository owners;
                private PetRepository pets;
                public void a(Owner o) { owners.save(o); }
                public void b() { owners.findById(1); }
                public void c(Pet p) { pets.save(p); pets.findAll(); }
                public void d() { owners.deleteAll(); owners.flush(); }
            }
            """;

    @Test void closedGenericNodes() {
        Harness h = entities("OwnerRepository.java", OWNER_REPO, "PetRepository.java", PET_REPO, "OwnerService.java", SERVICE);
        String save = "org.springframework.data.repository.CrudRepository<demo.Owner, java.lang.Integer>.save(S)";
        GraphNode n = h.ctx.graph.node(save);
        assertNotNull(n, h.ctx.graph.nodes().toString());
        assertEquals("save", n.name);
        assertEquals("demo.OwnerRepository", n.cls);
        assertEquals("demo", n.ns);
        assertEquals("Repository", n.layer);
        assertEquals("Method", n.kind);
        assertEquals("closed-generic", n.role);
        assertEquals("OwnerRepository.java", n.file);
        assertTrue(h.edges("calls").contains("demo.OwnerService.a -> " + save.replaceAll("\\(.*", "")));
        assertTrue(h.edges("contains").contains("demo.OwnerRepository -> " + save.replaceAll("\\(.*", "")));
        assertTrue(h.edges("writes").contains(save.replaceAll("\\(.*", "") + " -> table:owners"));
        String petSave = "org.springframework.data.repository.CrudRepository<demo.Pet, java.lang.Long>.save(S)";
        assertNotNull(h.ctx.graph.node(petSave));
        assertTrue(h.edges("writes").contains(petSave.replaceAll("\\(.*", "") + " -> table:Pet"));
        // Never the table of the other entity.
        assertFalse(h.edges("writes").contains(petSave.replaceAll("\\(.*", "") + " -> table:owners"));
        assertFalse(h.edges("writes").contains(save.replaceAll("\\(.*", "") + " -> table:Pet"));
        assertTrue(h.edges("reads").contains("org.springframework.data.repository.CrudRepository<demo.Owner, java.lang.Integer>.findById -> table:owners"));
        assertTrue(h.edges("reads").contains("org.springframework.data.repository.CrudRepository<demo.Pet, java.lang.Long>.findAll -> table:Pet"));
        assertTrue(h.edges("writes").contains("org.springframework.data.jpa.repository.JpaRepository<demo.Owner, java.lang.Integer>.flush -> table:owners"));
        assertTrue(h.stat("closedNodes") >= 5);
    }

    private static final String EM = """
            package demo;
            import jakarta.persistence.EntityManager;
            import jakarta.persistence.PersistenceContext;
            import jakarta.persistence.criteria.CriteriaQuery;
            @NamedQuery(name = "Pet.byName", query = "select p from Pet p where p.name = :n")
            public class Dao {
                @PersistenceContext private EntityManager em;
                static final String Q = "select o from Owner o where o.id = 1";
                public void a(Owner o) { em.persist(o); }
                public void b() { Pet p = new Pet(); em.merge(p); em.remove(p); }
                public void c() { em.find(Owner.class, 1); }
                public void d() { em.createQuery("select o from Owner o join o.pets p"); }
                public void e() { em.createQuery(Q); }
                public void f() { em.createNativeQuery("delete from pets where id = 1"); }
                public void g(String t) { em.createQuery("select x from " + t + " x"); }
                public void h() { em.createStoredProcedureQuery("sp_run"); }
                public void i(CriteriaQuery<Owner> cq) { cq.from(Owner.class); }
                public void j() { em.createNamedQuery("Pet.byName"); }
                public void k(String sqlText) { em.createNativeQuery(sqlText); }
                public void l(Pet p) { em.refresh(p); }
                public void m(String x) { String z = "Pet"; em.createQuery("from Pet where name = '" + x + "'"); }
            }
            """;

    @Test void entityManager() {
        Harness h = entities("Dao.java", EM);
        Set<String> r = h.edges("reads");
        Set<String> w = h.edges("writes");
        assertTrue(w.contains("demo.Dao.a -> table:owners"));
        assertTrue(w.contains("demo.Dao.b -> table:Pet"));
        assertFalse(w.contains("demo.Dao.b -> table:owners"));
        assertTrue(r.contains("demo.Dao.c -> table:owners"));
        assertTrue(r.contains("demo.Dao.d -> table:owners"));
        assertTrue(r.contains("demo.Dao.d -> table:Pet"));
        assertTrue(r.contains("demo.Dao.e -> table:owners"));
        assertTrue(w.contains("demo.Dao.f -> table:Pet"));
        assertTrue(h.edges("executes").contains("demo.Dao.h -> db:proc:sp_run"));
        assertTrue(r.contains("demo.Dao.i -> table:owners"));
        assertTrue(r.contains("demo.Dao.j -> table:Pet"));
        assertTrue(r.contains("demo.Dao.l -> table:Pet"));
        // Dynamic: no edge for g and k, and counted.
        assertFalse(r.stream().anyMatch(s -> s.startsWith("demo.Dao.g ")));
        assertFalse(r.stream().anyMatch(s -> s.startsWith("demo.Dao.k ")));
        assertTrue(h.stat("sqlDynamic") >= 2);
        // Partial text with a value inside quotes is still read.
        assertTrue(r.contains("demo.Dao.m -> table:Pet"));
    }

    private static final String JDBC = """
            package demo;
            import org.springframework.jdbc.core.JdbcTemplate;
            import org.springframework.jdbc.core.simple.SimpleJdbcCall;
            import java.sql.Connection;
            public class Jdbc {
                private JdbcTemplate jdbc;
                private static final String BASE = "SELECT id FROM audit_log";
                private static final String Q = BASE + " WHERE id = ?";
                public void a() { jdbc.query(Q, null); }
                public void b() { jdbc.update(\"\"\"
                        UPDATE owners
                           SET city = ?
                         WHERE id = ?
                        \"\"\", 1); }
                public void c() { jdbc.execute("{call cleanup_all()}"); }
                public void d() { new SimpleJdbcCall(null).withSchemaName("app").withProcedureName("do_it"); }
                public void e(String table) { jdbc.update("DELETE FROM " + table); }
                public void f(Connection c) throws Exception { c.prepareStatement("INSERT INTO owners (a) VALUES (?)"); }
                public void g() { jdbc.queryForList("WITH x AS (SELECT * FROM pets) SELECT * FROM x JOIN #tmp t ON 1=1 GROUP BY a"); }
                public void h(String id) { jdbc.queryForObject("SELECT * FROM owners WHERE id = " + id, String.class); }
            }
            """;

    @Test void jdbc() {
        Harness h = entities("Jdbc.java", JDBC);
        Set<String> r = h.edges("reads");
        Set<String> w = h.edges("writes");
        assertTrue(r.contains("demo.Jdbc.a -> table:audit_log"));
        GraphNode audit = h.ctx.graph.node("table:audit_log");
        assertNotNull(audit);
        assertEquals("", audit.cls);
        assertEquals("Table audit_log", audit.summary);
        assertTrue(w.contains("demo.Jdbc.b -> table:owners"));
        assertTrue(h.edges("executes").contains("demo.Jdbc.c -> db:proc:cleanup_all"));
        assertTrue(h.edges("executes").contains("demo.Jdbc.d -> db:proc:app.do_it"));
        GraphNode p = h.ctx.graph.node("db:proc:app.do_it");
        assertEquals("StoredProcedure", p.cls);
        assertEquals("db", p.ns);
        assertEquals("Procedure", p.layer);
        assertEquals("Procedure", p.kind);
        assertTrue(w.stream().noneMatch(s -> s.startsWith("demo.Jdbc.e ")));
        assertTrue(w.contains("demo.Jdbc.f -> table:owners"));
        assertTrue(r.contains("demo.Jdbc.g -> table:Pet"));
        assertEquals(1, r.stream().filter(s -> s.startsWith("demo.Jdbc.g ")).count(), "CTE name, temp table and keywords are not tables");
        assertTrue(r.contains("demo.Jdbc.h -> table:owners"), "the value part after WHERE is unknown, the table is known");
        assertTrue(h.stat("sqlDynamic") >= 1);
    }

    @Test void sqlFiles() {
        Harness base = entities();
        // Run again with a project folder that has SQL files.
        java.nio.file.Path dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("cgj-sql");
            java.nio.file.Files.createDirectories(dir.resolve("db/migration"));
            java.nio.file.Files.writeString(dir.resolve("db/migration/V1__init.sql"),
                    "CREATE TABLE owners (id INT);\nCREATE TABLE audit (id INT, owner_id INT REFERENCES owners(id));\nCREATE TABLE IF NOT EXISTS pets (id INT);\n"
                            + "CREATE PROCEDURE cleanup_all() BEGIN DELETE FROM audit; SELECT * FROM owners; END;\n");
            base.ctx.options.root = dir;
            new PersistencePass().run(base.ctx);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        // owners and pets match entity tables: no duplicate node; audit is SQL only.
        GraphNode audit = base.ctx.graph.node("table:audit");
        assertNotNull(audit);
        assertEquals("db/migration/V1__init.sql", audit.file);
        assertEquals(2, audit.line);
        assertNull(base.ctx.graph.node("table:pets"));
        assertTrue(base.edges("joins").contains("table:audit -> table:owners"));
        GraphNode proc = base.ctx.graph.node("db:proc:cleanup_all");
        assertNotNull(proc);
        assertEquals(4, proc.line);
        assertTrue(base.edges("writes").contains("db:proc:cleanup_all -> table:audit"));
        assertTrue(base.edges("reads").contains("db:proc:cleanup_all -> table:owners"));
    }

    @Test void hbmXmlMapsClassToTable() throws Exception {
        Harness h = Harness.of("Legacy.java", "package demo; public class Legacy { }");
        EntityModel model = new EntityModel(new Lookup(h.ctx));
        model.readXmlText("<?xml version=\"1.0\"?><!DOCTYPE hibernate-mapping PUBLIC \"-//Hibernate/Hibernate Mapping DTD 3.0//EN\" \"http://hibernate.org/dtd/hibernate-mapping-3.0.dtd\">"
                + "<hibernate-mapping package=\"demo\"><class name=\"Legacy\" table=\"LEGACY_T\"/></hibernate-mapping>");
        assertEquals("LEGACY_T", model.byFqn.get("demo.Legacy").tableName);
    }
}
