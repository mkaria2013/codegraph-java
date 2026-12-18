package io.codegraph.java.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class MyBatisXmlTest {
    private static final String XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE mapper PUBLIC "-//mybatis.org//DTD Mapper 3.0//EN" "http://mybatis.org/dtd/mybatis-3-mapper.dtd">
            <mapper namespace="com.acme.OrderMapper">
              <sql id="cols">o.id, o.total</sql>
              <!-- <select id="ghost">select * from ghost_table</select> -->
              <select id="findByUser" resultMap="r">
                select <include refid="cols"/> from orders o
                left join order_item i on i.order_id = o.id
                <where>
                  <if test="userId != null">and o.user_id = #{userId}</if>
                  <if test="max != null">and o.total &lt; #{max}</if>
                </where>
              </select>
              <insert id="add" useGeneratedKeys="true">
                <selectKey keyProperty="id" order="AFTER" resultType="long">select last_insert_id() from dual_seq</selectKey>
                insert into orders (total) values (#{total})
              </insert>
              <update id="touch">update orders <set>total = #{t}</set> where id = #{id}</update>
              <delete id="purge"><![CDATA[ delete from order_item where created < #{d} ]]></delete>
              <select id="dynamic">select * from ${table} where id = #{id}</select>
            </mapper>
            """;

    @Test
    void readsStatements() {
        List<MyBatisXml.Statement> st = MyBatisXml.parse(XML, "OrderMapper.xml");
        assertEquals(5, st.size(), st.toString());
        assertEquals("com.acme.OrderMapper", st.get(0).namespace());
        SqlTables.Result find = SqlTables.parse(st.get(0).sql());
        assertTrue(find.reads().contains("orders") && find.reads().contains("order_item"), find.reads().toString());
        assertEquals(2, find.reads().size(), find.reads().toString());
        SqlTables.Result add = SqlTables.parse(st.get(1).sql());
        assertTrue(add.writes().contains("orders"), add.toString());
        assertFalse(add.reads().contains("dual_seq"), add.toString());
        assertTrue(SqlTables.parse(st.get(2).sql()).writes().contains("orders"));
        assertTrue(SqlTables.parse(st.get(3).sql()).writes().contains("order_item"));
        assertTrue(st.get(4).sql().indexOf(Lookup.UNKNOWN) >= 0);
    }

    @Test
    void notAMapperGivesNothing() {
        assertTrue(MyBatisXml.parse("<beans><select id=\"x\">select * from t</select></beans>", "a.xml").isEmpty());
    }
}
