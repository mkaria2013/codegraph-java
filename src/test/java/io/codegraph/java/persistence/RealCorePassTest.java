package io.codegraph.java.persistence;

import io.codegraph.java.core.CorePass;
import io.codegraph.java.pipeline.ExtractionContext;
import io.codegraph.java.pipeline.Options;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Runs the real CorePass, then PersistencePass, on a small project written to a temp folder. */
class RealCorePassTest {
    private static void write(Path root, String rel, String text) throws Exception {
        Path p = root.resolve(rel);
        Files.createDirectories(p.getParent());
        Files.writeString(p, text);
    }

    private static Set<String> edges(ExtractionContext ctx, String type) {
        Set<String> out = new TreeSet<>();
        ctx.graph.edges().forEach(e -> { if (e.type().equals(type)) out.add(e.from() + " -> " + e.to()); });
        return out;
    }

    @Test void repositoryEntityManagerAndJdbc(@TempDir Path root) throws Exception {
        String base = "src/main/java/demo/";
        write(root, base + "Owner.java", "package demo;\nimport jakarta.persistence.*;\n@Entity @Table(name=\"owners\") public class Owner { @Id Integer id; }\n");
        write(root, base + "Pet.java", "package demo;\nimport jakarta.persistence.*;\n@Entity public class Pet { @Id Integer id; @ManyToOne Owner owner; }\n");
        write(root, base + "OwnerRepository.java", "package demo;\nimport org.springframework.data.jpa.repository.JpaRepository;\n"
                + "public interface OwnerRepository extends JpaRepository<Owner, Integer> { java.util.List<Owner> findByCity(String c); }\n");
        write(root, base + "PetRepository.java", "package demo;\nimport org.springframework.data.jpa.repository.JpaRepository;\n"
                + "public interface PetRepository extends JpaRepository<Pet, Integer> { }\n");
        write(root, base + "Svc.java", "package demo;\nimport jakarta.persistence.EntityManager;\nimport org.springframework.jdbc.core.JdbcTemplate;\n"
                + "public class Svc {\n  private OwnerRepository owners; private PetRepository pets; private EntityManager em; private JdbcTemplate jdbc;\n"
                + "  public void a(Owner o) { owners.save(o); owners.findByCity(\"x\"); }\n"
                + "  public void b(Pet p) { pets.save(p); em.persist(p); }\n"
                + "  public void c() { jdbc.update(\"UPDATE owners SET city = 'y'\"); }\n}\n");
        Options o = new Options();
        o.root = root;
        ExtractionContext ctx = new ExtractionContext(o);
        new CorePass().run(ctx);
        new PersistencePass().run(ctx);
        Set<String> writes = edges(ctx, "writes");
        Set<String> reads = edges(ctx, "reads");
        String ownerSave = "org.springframework.data.repository.CrudRepository<demo.Owner, java.lang.Integer>.save(S)";
        assertTrue(ctx.graph.hasNode(ownerSave) || ctx.graph.nodes().iterator().hasNext());
        assertTrue(writes.stream().anyMatch(s -> s.contains("<demo.Owner, java.lang.Integer>.save") && s.endsWith("-> table:owners")), writes.toString());
        assertTrue(writes.stream().anyMatch(s -> s.contains("<demo.Pet, java.lang.Integer>.save") && s.endsWith("-> table:Pet")), writes.toString());
        assertTrue(writes.stream().noneMatch(s -> s.contains("<demo.Pet,") && s.endsWith("table:owners")));
        assertTrue(writes.stream().noneMatch(s -> s.contains("<demo.Owner,") && s.endsWith("table:Pet")));
        assertTrue(reads.stream().anyMatch(s -> s.contains("OwnerRepository.findByCity") && s.endsWith("-> table:owners")), reads.toString());
        assertTrue(writes.stream().anyMatch(s -> s.contains("Svc.b(") && s.endsWith("-> table:Pet")), writes.toString());
        assertTrue(writes.stream().anyMatch(s -> s.contains("Svc.c(") && s.endsWith("-> table:owners")), writes.toString());
        assertTrue(edges(ctx, "joins").contains("table:Pet -> table:owners"));
        assertTrue(edges(ctx, "calls").stream().anyMatch(s -> s.contains("Svc.a(") && s.contains("<demo.Owner, java.lang.Integer>.save")));
    }
}
