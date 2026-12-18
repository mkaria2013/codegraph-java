package io.codegraph.java.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** A name qualified by an alias of the statement is an entity path, not schema.table. */
class AliasPathTest {
    @Test
    void aliasPathIsNotATable() {
        SqlTables.Result r = SqlTables.parse("select count(p) from Product p join p.merchantStore pm left join p.instances pinst where pinst.sku=?1 and pm.id=?2");
        assertTrue(r.reads().contains("Product"), r.reads().toString());
        assertFalse(r.reads().contains("instances"), r.reads().toString());
        assertFalse(r.reads().contains("merchantStore"), r.reads().toString());
        assertEquals(1, r.reads().size(), r.reads().toString());
    }

    @Test
    void schemaQualifiedTableStays() {
        SqlTables.Result r = SqlTables.parse("select * from dbo.Orders o join sales.Customers c on c.id = o.customer_id");
        assertTrue(r.reads().contains("Orders") && r.reads().contains("Customers"), r.reads().toString());
    }
}
