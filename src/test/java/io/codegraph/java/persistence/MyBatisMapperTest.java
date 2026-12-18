package io.codegraph.java.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.codegraph.java.model.GraphNode;
import org.junit.jupiter.api.Test;

class MyBatisMapperTest {
    private static String layer(Harness h, String id) {
        for (GraphNode n : h.ctx.graph.nodes()) if (n.id.equals(id)) return n.layer;
        return null;
    }

    @Test
    void sqlAnnotationsGiveLinksAndMapStructIsNotAMapper() {
        Harness h = Harness.of(
            "src/main/java/demo/Order.java", """
                package demo;
                import jakarta.persistence.*;
                @Entity @Table(name = "orders") class Order { @Id Long id; }
                """,
            "src/main/java/demo/OrderMapper.java", """
                package demo;
                import org.apache.ibatis.annotations.*;
                @Mapper interface OrderMapper {
                    @Select("select * from orders where id = #{id}") Order one(long id);
                    @Update({"update orders", "set total = #{t}", "where id = #{id}"}) int touch(long id, int t);
                    Order noSql(long id);
                }
                """,
            "src/main/java/demo/OrderDtoMapper.java", """
                package demo;
                import org.mapstruct.Mapper;
                @Mapper interface OrderDtoMapper { Order toEntity(String dto); }
                """);
        assertTrue(h.edges("reads").contains("demo.OrderMapper.one -> table:orders"), h.edges("reads").toString());
        assertTrue(h.edges("writes").contains("demo.OrderMapper.touch -> table:orders"), h.edges("writes").toString());
        assertEquals("Repository", layer(h, "demo.OrderMapper"));
        assertNotEquals("Repository", layer(h, "demo.OrderDtoMapper"));
    }
}
