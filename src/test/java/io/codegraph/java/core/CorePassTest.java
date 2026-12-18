package io.codegraph.java.core;

import io.codegraph.java.model.GraphNode;
import io.codegraph.java.pipeline.ExtractionContext;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CorePassTest extends CoreTestBase {
    static final String M = "src/main/java/p/";

    @Test void nodesAndIds() throws Exception {
        ExtractionContext c = run(M + "Order.java", """
                package p;
                import java.util.List;
                /** An order. It has lines. */
                public class Order {
                    public static final int MAX = 3;
                    private String name;
                    public Order() { }
                    public Order(String n, int... xs) { }
                    /** Adds. */
                    public void add(String s, int i, List<Order> l) { }
                    public <T> T gen(T t, Map.Entry<String, T> e) { return t; }
                    class Inner { void f() { } }
                    enum Color { RED, GREEN }
                    record Rec(int a, String b) { }
                }
                """);
        for (String id : new String[]{"p.Order", "p.Order.MAX", "p.Order.name", "p.Order..ctor()", "p.Order..ctor(java.lang.String,int[])",
                "p.Order.add(java.lang.String,int,java.util.List<p.Order>)", "p.Order.Inner", "p.Order.Inner.f()", "p.Order.Color",
                "p.Order.Color.RED", "p.Order.Rec", "p.Order.Rec.a", "p.Order.Rec.b"})
            assertTrue(c.graph.hasNode(id), id);
        assertTrue(c.graph.hasNode("p.Order.gen(T,Map.Entry<java.lang.String,T>)"));
        assertEquals("Constant", c.graph.node("p.Order.MAX").kind);
        assertEquals("Field", c.graph.node("p.Order.name").kind);
        assertEquals("Enum", c.graph.node("p.Order.Color").kind);
        assertEquals("EnumMember", c.graph.node("p.Order.Color.RED").kind);
        assertEquals("Property", c.graph.node("p.Order.Rec.a").kind);
        GraphNode ctor = c.graph.node("p.Order..ctor()");
        assertEquals(".ctor", ctor.name);
        assertEquals("p.Order", ctor.cls);
        assertEquals("p", ctor.ns);
        assertEquals("An order.", c.graph.node("p.Order").summary);
        assertEquals("Adds.", c.graph.node("p.Order.add(java.lang.String,int,java.util.List<p.Order>)").summary);
        assertEquals(64, c.graph.node("p.Order").hash.length());
        assertEquals("src/main/java/p/Order.java", c.graph.node("p.Order").file);
        assertEquals(4, c.graph.node("p.Order").line);
        assertTrue(edge(c, "contains", "p.Order", "p.Order.Inner"));
        assertTrue(edge(c, "contains", "p.Order.Color", "p.Order.Color.RED"));
        assertTrue(edge(c, "contains", "p.Order", "p.Order..ctor()"));
        assertNotNull(c.typesByFqn.get("p.Order.Inner"));
        assertEquals("p.Order.add(java.lang.String,int,java.util.List<p.Order>)",
                c.idOf(c.typesByFqn.get("p.Order").getMethodsByName("add").get(0)));
    }

    @Test void layerTest() throws Exception {
        ExtractionContext c = run(Map.of("src/test/java/p/ATest.java", "package p; class ATest { void t(){} }",
                "src/main/java/p/B.java", "package p; class B { @org.junit.jupiter.api.Test void t(){} }",
                "src/main/java/p/C.java", "package p; class C { }"));
        assertEquals("Test", c.graph.node("p.ATest").layer);
        assertEquals("Test", c.graph.node("p.B").layer);
        assertEquals("Test", c.graph.node("p.B.t()").layer);
        assertEquals("Other", c.graph.node("p.C").layer);
    }

    @Test void overloadsAndCalls() throws Exception {
        ExtractionContext c = run(M + "A.java", """
                package p;
                class A {
                    void f(int x) { }
                    void f(String s) { }
                    A() { }
                    A(int x) { this(); }
                    void g() { f(1); f("a"); new A(2); new A(); Runnable r = this::h; java.util.List<String> l = null; l.size(); }
                    void h() { }
                }
                """);
        assertTrue(edge(c, "calls", "p.A.g()", "p.A.f(int)"));
        assertTrue(edge(c, "calls", "p.A.g()", "p.A.f(java.lang.String)"));
        assertTrue(edge(c, "calls", "p.A.g()", "p.A..ctor(int)"));
        assertTrue(edge(c, "calls", "p.A.g()", "p.A..ctor()"));
        assertTrue(edge(c, "calls", "p.A.g()", "p.A.h()"));
        assertTrue(edge(c, "calls", "p.A..ctor(int)", "p.A..ctor()"));
        assertEquals(5, edgesOf(c, "calls", "p.A.g()"));
    }

    @Test void interfaceCallsAndImplements() throws Exception {
        ExtractionContext c = run(Map.of(
                M + "Repo.java", "package p; public interface Repo<T> { T find(int id); void save(T t); }",
                M + "Impl.java", "package p; public class Impl implements Repo<Order> { public Order find(int id){return null;} public void save(Order o){} }",
                M + "Order.java", "package p; public class Order { }",
                M + "Svc.java", "package p; public class Svc { private final Repo<Order> repo; Svc(Repo<Order> r){repo=r;} void go(){ repo.find(1); repo.save(null); this.repo.find(2);} }"));
        assertTrue(edge(c, "calls", "p.Svc.go()", "p.Repo.find(int)"));
        assertTrue(edge(c, "calls", "p.Svc.go()", "p.Repo.save(T)"));
        assertFalse(edge(c, "calls", "p.Svc.go()", "p.Impl.find(int)"));
        assertTrue(edge(c, "implements", "p.Impl.find(int)", "p.Repo.find(int)"));
        assertTrue(edge(c, "implements", "p.Impl.save(p.Order)", "p.Repo.save(T)"));
    }

    @Test void overrideOfSuperClass() throws Exception {
        ExtractionContext c = run(Map.of(
                M + "Base.java", "package p; public abstract class Base { abstract void run(); void other(){} }",
                M + "Sub.java", "package p; public class Sub extends Base { void run(){ other(); super.other(); } }"));
        assertTrue(edge(c, "implements", "p.Sub.run()", "p.Base.run()"));
        assertTrue(edge(c, "calls", "p.Sub.run()", "p.Base.other()"));
    }

    @Test void innerClassAndLambdaAndAnonymous() throws Exception {
        ExtractionContext c = run(M + "O.java", """
                package p;
                import java.util.function.*;
                class O {
                    void a() { }
                    void b() { }
                    class I { void c() { a(); } }
                    void run() {
                        Runnable r = () -> a();
                        new Thread(new Runnable() { public void run() { b(); } }).start();
                        Function<O, String> f = O::toStr;
                    }
                    static String toStr(O o) { return ""; }
                }
                """);
        assertTrue(edge(c, "calls", "p.O.I.c()", "p.O.a()"));
        assertTrue(edge(c, "calls", "p.O.run()", "p.O.a()"));
        assertTrue(edge(c, "calls", "p.O.run()", "p.O.b()"));
        assertTrue(edge(c, "calls", "p.O.run()", "p.O.toStr(p.O)"));
        assertNull(c.graph.node("p.O.run().run()"));
    }

    @Test void staticImportAndGenerics() throws Exception {
        ExtractionContext c = run(Map.of(
                M + "U.java", "package p; public class U { public static <T> T id(T t){return t;} public static void v(String... a){} }",
                M + "V.java", "package p; import static p.U.id; import static p.U.*; class V { void x(){ id(1); v(\"a\",\"b\"); U.v(); } }"));
        assertTrue(edge(c, "calls", "p.V.x()", "p.U.id(T)"));
        assertTrue(edge(c, "calls", "p.V.x()", "p.U.v(java.lang.String[])"));
    }

    @Test void externalCalls() throws Exception {
        ExtractionContext c = run(Map.of(
                M + "Repo.java", "package p; import org.springframework.data.repository.CrudRepository; public interface Repo extends CrudRepository<Order,Integer> { }",
                M + "Order.java", "package p; public class Order { }",
                M + "S.java", "package p; import javax.persistence.EntityManager; class S { Repo repo; EntityManager em; java.util.List<String> l; void f(){ repo.save(new Order()); em.persist(1); l.add(\"x\"); } }"));
        assertTrue(c.externalCalls.stream().anyMatch(e -> e.method().equals("save") && "p.Repo".equals(e.receiverType()) && e.receiverIsProjectType() && e.callerId().equals("p.S.f()")));
        assertTrue(c.externalCalls.stream().anyMatch(e -> e.method().equals("persist") && "javax.persistence.EntityManager".equals(e.receiverType()) && !e.receiverIsProjectType()));
        assertTrue(c.externalCalls.stream().noneMatch(e -> e.method().equals("add")));
    }

    @Test void lombok() throws Exception {
        ExtractionContext c = run(Map.of(
                M + "D.java", "package p; import lombok.*; @Data @Builder @Slf4j public class D { private String name; void f(){ log.info(\"x\"); } }",
                M + "E.java", "package p; class E { void g(){ D d = D.builder().name(\"a\").build(); d.getName(); d.setName(\"b\"); new D(); } }"));
        assertEquals(0L, c.stats.getOrDefault("callsUnresolved", 0L));
        assertTrue(c.stats.get("callsLombok") >= 5);
    }

    @Test void java22UnnamedVariable() throws Exception {
        ExtractionContext c = run(Map.of(M + "U.java", """
                package p;
                import java.util.*;
                class U {
                    void target() { }
                    void f(Map<String, String> m) {
                        m.computeIfPresent("a", (_, v) -> { target(); return v; });
                        m.forEach((k, _) -> target());
                    }
                }
                """));
        assertEquals(0L, c.stats.getOrDefault("filesFailed", 0L));
        assertTrue(c.graph.hasNode("p.U.target()"));
        assertEquals(4, java.util.stream.StreamSupport.stream(c.graph.nodes().spliterator(), false).filter(n -> n.id.equals("p.U.target()")).findFirst().get().line);
    }

    @Test void java21RecordPatternWithVar() throws Exception {
        ExtractionContext c = run(Map.of(M + "R.java", """
                package p;
                class R {
                    record And(Object left, Object right) { }
                    record Not(Object inner) { }
                    void target() { }
                    void f(Object s) {
                        switch (s) {
                            case And(var left, var right) -> target();
                            case Not(var inner) -> { target(); }
                            default -> { }
                        }
                    }
                }
                """));
        assertEquals(0L, c.stats.getOrDefault("filesFailed", 0L));
        assertTrue(c.graph.hasNode("p.R.target()"));
        assertTrue(c.graph.hasNode("p.R.f(java.lang.Object)"));
    }

    @Test void syntaxErrorDoesNotStop() throws Exception {
        ExtractionContext c = run(Map.of(M + "Bad.java", "package p; class Bad { void f( { }", M + "Good.java", "package p; class Good { }"));
        assertEquals(1L, c.stats.get("filesFailed"));
        assertEquals(1L, c.stats.get("filesParsed"));
        assertTrue(c.graph.hasNode("p.Good"));
        assertFalse(c.warnings.isEmpty());
    }

    @Test void java21Syntax() throws Exception {
        ExtractionContext c = run(M + "N.java", """
                package p;
                sealed interface Shape permits Circle, Sq { }
                record Circle(double r) implements Shape { }
                record Sq(double s) implements Shape { Sq { if (s < 0) throw new IllegalArgumentException(); } }
                class N {
                    String d(Shape s) {
                        String t = \"\"\"
                            hello
                            \"\"\";
                        return switch (s) { case Circle c -> t + c.r(); case Sq q -> t; };
                    }
                }
                """);
        assertEquals(1L, c.stats.get("filesParsed"));
        assertTrue(c.graph.hasNode("p.N.d(p.Shape)"));
        assertTrue(c.graph.hasNode("p.Sq..ctor(double)"));
    }

    @Test void java8Syntax() throws Exception {
        ExtractionContext c = run(M + "L.java", "package p; class L { int var = 1; void f(){ int record = 2; java.util.function.Supplier<Integer> s = () -> record; } }");
        assertEquals(1L, c.stats.get("filesParsed"));
    }

    @Test void qualityLine() throws Exception {
        ExtractionContext c = run(M + "A.java", "package p; class A { void f(){ g(); } void g(){} }");
        String q = Quality.line(c);
        assertTrue(q.startsWith("Quality: files 1 parsed, 0 failed; calls 1 resolved, 0 heuristic, 0 lombok, 0 external, 0 unresolved"), q);
    }

    @Test void skipsBuildFolders() throws Exception {
        ExtractionContext c = run(Map.of("target/generated-sources/X.java", "package p; class X {}", "m1/src/main/java/p/Y.java", "package p; class Y {}",
                "m2/src/main/java/p/build/Z.java", "package p.build; class Z {}"));
        assertFalse(c.graph.hasNode("p.X"));
        assertTrue(c.graph.hasNode("p.Y"));
        assertTrue(c.graph.hasNode("p.build.Z"));
    }

    @Test void fallbackScanWithoutMavenLayout() throws Exception {
        ExtractionContext c = run("code/p/Q.java", "package p; class Q { }");
        assertTrue(c.graph.hasNode("p.Q"));
    }
}
