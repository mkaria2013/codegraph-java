package io.codegraph.java.persistence;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PureLogicTest {
    @Test void tableNamesKeyIgnoresCaseAndUnderscore() {
        assertEquals("pettype", TableNames.key("PET_TYPE"));
        assertEquals("pettype", TableNames.key("dbo.[PetType]"));
        assertEquals("owners", TableNames.normalize("[dbo].[owners]").substring(4));
        assertNull(TableNames.normalize("a b"));
        assertTrue(TableNames.stems("owners").contains("owner"));
        assertTrue(TableNames.stems("categories").contains("category"));
    }

    @Test void selectReadsAndWrites() {
        var r = SqlTables.parse("SELECT o.id FROM owners o JOIN pets p ON p.owner_id = o.id WHERE o.x = 1");
        assertEquals(Set.of("owners", "pets"), r.reads());
        assertTrue(r.writes().isEmpty());
        var w = SqlTables.parse("INSERT INTO owners (a) SELECT a FROM staging");
        assertEquals(Set.of("owners"), w.writes());
        assertEquals(Set.of("staging"), w.reads());
        assertEquals(Set.of("pets"), SqlTables.parse("UPDATE pets SET x = 1").writes());
        assertEquals(Set.of("pets"), SqlTables.parse("DELETE FROM pets WHERE id = 1").writes());
        assertTrue(SqlTables.parse("DELETE FROM pets WHERE id = 1").reads().isEmpty());
    }

    @Test void keywordsCtesTempTablesAreNotTables() {
        assertEquals(Set.of("T"), SqlTables.parse("SELECT * FROM T GROUP BY X").reads());
        var cte = SqlTables.parse("WITH recent AS (SELECT * FROM orders) SELECT * FROM recent");
        assertEquals(Set.of("orders"), cte.reads());
        var temp = SqlTables.parse("INSERT INTO #Temp SELECT id FROM cipher");
        assertTrue(temp.writes().isEmpty());
        assertEquals(Set.of("cipher"), temp.reads());
        assertEquals(Set.of("Group"), SqlTables.parse("SELECT * FROM [dbo].[Group]").reads());
        assertTrue(SqlTables.parse("SELECT 1 FROM DUAL").reads().isEmpty());
        assertTrue(SqlTables.parse("SELECT EXTRACT(YEAR FROM created) FROM t").reads().contains("t"));
        assertFalse(SqlTables.parse("SELECT EXTRACT(YEAR FROM created) FROM t").reads().contains("created"));
        assertTrue(SqlTables.parse("SELECT * FROM unnest(x)").reads().isEmpty());
    }

    @Test void commentsAndStringsAreIgnored() {
        var r = SqlTables.parse("SELECT 'from fake' FROM real -- from comment\n /* join other */");
        assertEquals(Set.of("real"), r.reads());
    }

    @Test void onUpdateCascadeIsNotAWrite() {
        assertTrue(SqlTables.parse("FOREIGN KEY (a) REFERENCES b(id) ON DELETE CASCADE ON UPDATE CASCADE").writes().isEmpty());
        assertTrue(SqlTables.parse("SELECT * FROM a FOR UPDATE").writes().isEmpty());
    }

    @Test void callsAndExec() {
        assertEquals(Set.of("proc_a"), SqlTables.parse("{call proc_a(?, ?)}").executes());
        assertEquals(Set.of("dbo.P"), SqlTables.parse("EXEC [dbo].[P] @x = 1").executes());
        assertEquals(Set.of("sch.fn"), SqlTables.parse("CALL sch.fn(1)").executes());
        assertTrue(SqlTables.parse("EXEC sp_executesql N'x'").executes().isEmpty());
    }

    @Test void derivedQueries() {
        assertEquals(DerivedQuery.Kind.READ, DerivedQuery.classify("findByLastName"));
        assertEquals(DerivedQuery.Kind.READ, DerivedQuery.classify("findTop3ByOrderByIdDesc"));
        assertEquals(DerivedQuery.Kind.READ, DerivedQuery.classify("countByLastName"));
        assertEquals(DerivedQuery.Kind.READ, DerivedQuery.classify("existsByName"));
        assertEquals(DerivedQuery.Kind.WRITE, DerivedQuery.classify("deleteByName"));
        assertEquals(DerivedQuery.Kind.WRITE, DerivedQuery.classify("removeById"));
        assertEquals(DerivedQuery.Kind.NONE, DerivedQuery.classify("getName"));
        assertEquals(DerivedQuery.Kind.NONE, DerivedQuery.classify("finder"));
        assertEquals(DerivedQuery.Kind.NONE, DerivedQuery.classify("save"));
    }

    @Test void jpql() {
        var r = JpqlEntities.parse("SELECT DISTINCT o FROM Owner o LEFT JOIN FETCH o.pets p WHERE o.lastName LIKE :x");
        assertTrue(r.reads().contains("Owner"));
        assertTrue(r.reads().contains("o.pets"));
        assertTrue(r.writes().isEmpty());
        var w = JpqlEntities.parse("UPDATE Pet p SET p.name = :n WHERE p.id IN (SELECT v.petId FROM Visit v)");
        assertEquals(Set.of("Pet"), w.writes());
        assertEquals(Set.of("Visit"), w.reads());
        assertEquals(Set.of("Owner"), JpqlEntities.parse("DELETE FROM Owner o WHERE o.id = 1").writes());
        assertTrue(JpqlEntities.parse("DELETE FROM Owner o WHERE o.id = 1").reads().isEmpty());
        var comma = JpqlEntities.parse("from Owner o, Pet p where p.owner = o");
        assertTrue(comma.reads().containsAll(Set.of("Owner", "Pet")));
        assertFalse(comma.reads().contains("where"));
    }

    @Test void sqlFileCatalog() {
        var cat = SqlFileCatalog.parse(List.of(
                Map.entry("db/migration/V1__init.sql", "CREATE TABLE owners (id INT PRIMARY KEY);\nCREATE TABLE IF NOT EXISTS pets (id INT, owner_id INT REFERENCES owners(id));\nCREATE TEMPORARY TABLE #x (a int);"),
                Map.entry("db/migration/V2__fk.sql", "ALTER TABLE visits ADD CONSTRAINT fk FOREIGN KEY (pet_id) REFERENCES pets (id);"),
                Map.entry("p.sql", "CREATE VIEW v AS SELECT * FROM owners;\nCREATE PROCEDURE [dbo].[Bump] AS SELECT * FROM v; EXEC [dbo].[Other]; UPDATE pets SET a=1\nCREATE PROCEDURE [dbo].[Other] AS SELECT 1")));
        assertEquals(2, cat.tables().size());
        assertEquals(1, cat.findTable("pets").line() - 1);
        assertTrue(cat.foreignKeys().contains(new SqlFileCatalog.ForeignKey("pets", "owners")));
        assertTrue(cat.foreignKeys().contains(new SqlFileCatalog.ForeignKey("visits", "pets")));
        var bump = cat.procedures().stream().filter(p -> p.name().equals("dbo.Bump")).findFirst().orElseThrow();
        assertEquals(Set.of("owners"), bump.reads());
        assertEquals(Set.of("pets"), bump.writes());
        assertEquals(Set.of("dbo.Other"), bump.calls());
        assertEquals("dbo.Other", cat.resolveProcedure("other"));
        assertTrue(cat.isKnownTable("OWNERS"));
        assertFalse(cat.isKnownTable("zzz"));
    }
}
