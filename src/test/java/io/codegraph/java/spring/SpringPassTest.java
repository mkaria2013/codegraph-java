package io.codegraph.java.spring;

import io.codegraph.java.model.GraphNode;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpringPassTest {
    private static TestProject run(String... pathAndSource) {
        Map<String, String> files = new LinkedHashMap<>();
        for (int i = 0; i < pathAndSource.length; i += 2) files.put(pathAndSource[i], pathAndSource[i + 1]);
        TestProject p = TestProject.of(files);
        new SpringPass().run(p.ctx);
        return p;
    }

    private static String layer(TestProject p, String id) { return p.byId(id).layer; }

    // ---------------------------------------------------------------- layers

    @Test void jaxSubResourceLocators() {
        TestProject p = run("src/main/java/a/R.java", """
            package a;
            @Path("/admin") class Root {
                @Path("realms/{realm}") RealmResource realm() { return new RealmResource(); }
                @Path("any") Object dynamic() { return new Other(); }
                @Path("mixed") Object mixed(boolean b) { if (b) return new Other(); return new Lonely(); }
                @GET @Path("info") String info() { return ""; }
            }
            class RealmResource {
                @Path("users") UsersResource users() { return new UsersResource(); }
                @Path("groups") Groups groups() { return null; }
                @GET String get() { return ""; }
            }
            class UsersResource {
                @GET @Path("{id}") String one() { return ""; }
                @POST String create() { return ""; }
                String helper() { return ""; }
            }
            interface Groups { @GET @Path("count") String count(); }
            class GroupsImpl implements Groups { public String count() { return ""; } }
            class Other { @GET @Path("x") String x() { return ""; } }
            class Lonely { @GET @Path("y") String y() { return ""; } }
            """);
        assertEquals("/admin/info", p.byId("a.Root.info()").route);
        assertEquals("/admin/realms/{realm}", p.byId("a.RealmResource.get()").route);
        assertEquals("/admin/realms/{realm}/users/{id}", p.byId("a.UsersResource.one()").route);
        assertEquals("/admin/realms/{realm}/users", p.byId("a.UsersResource.create()").route);
        assertNull(p.byId("a.UsersResource.helper()").route);
        assertEquals("/admin/realms/{realm}/groups/count", p.byId("a.GroupsImpl.count()").route);
        assertEquals("/admin/any/x", p.byId("a.Other.x()").route);
        assertNull(p.byId("a.Lonely.y()").route);
        assertEquals("Api", p.byId("a.UsersResource").layer);
    }

    @Test void micronautRoutes() {
        TestProject p = run("src/main/java/a/M.java", """
            package a;
            @Controller("/pets") class PetController {
                @Get("/{id}") String one() { return ""; }
                @Post String add() { return ""; }
                @Put(uri = "/{id}/name") String rename() { return ""; }
                String helper() { return ""; }
            }
            @Controller("beanName") class SpringMvc {
                @GetMapping("/home") String home() { return ""; }
            }
            """);
        assertEquals("/pets/{id}", p.byId("a.PetController.one()").route);
        assertEquals("/pets", p.byId("a.PetController.add()").route);
        assertEquals("/pets/{id}/name", p.byId("a.PetController.rename()").route);
        assertNull(p.byId("a.PetController.helper()").route);
        assertEquals("/home", p.byId("a.SpringMvc.home()").route);
    }

    @Test void stereotypeLayers() {
        TestProject p = run("src/main/java/a/All.java", """
            package a;
            @org.springframework.web.bind.annotation.RestController class Api1 { void m() {} int f; }
            @Controller class Mvc { }
            @Controller @ResponseBody class MvcBody { }
            @Service class Svc { }
            @Repository class Repo1 { }
            @Component class Plain { }
            @Configuration class Conf { }
            @Entity class Ent { }
            @Embeddable class Emb { }
            @MappedSuperclass class Sup { }
            record Rec(String name) { }
            @Path("/x") class Jax { }
            @jakarta.ws.rs.Path("/y") class Jax2 { }
            class Helper { }
            @ControllerAdvice class Advice { }
            """);
        assertEquals("Api", layer(p, "a.Api1"));
        assertEquals("Api", layer(p, "a.Api1.m()"));
        assertEquals("Api", layer(p, "a.Api1.f"));
        assertEquals("Controller", layer(p, "a.Mvc"));
        assertEquals("Api", layer(p, "a.MvcBody"));
        assertEquals("Service", layer(p, "a.Svc"));
        assertEquals("Repository", layer(p, "a.Repo1"));
        assertEquals("Other", layer(p, "a.Plain"));
        assertEquals("Other", layer(p, "a.Conf"));
        assertEquals("Model", layer(p, "a.Ent"));
        assertEquals("Model", layer(p, "a.Emb"));
        assertEquals("Model", layer(p, "a.Sup"));
        assertEquals("Model", layer(p, "a.Rec"));
        assertEquals("Model", layer(p, "a.Rec.name"));
        assertEquals("Api", layer(p, "a.Jax"));
        assertEquals("Api", layer(p, "a.Jax2"));
        assertEquals("Other", layer(p, "a.Helper"));
        assertEquals("Manager", layer(p, "a.Advice"));
        assertEquals("Controller", p.byId("a.Api1").role);
        assertEquals("Controller", p.byId("a.Mvc").role);
        assertNull(p.byId("a.Svc").role);
    }

    @Test void nameFallbackAndNegativeControllerAdviceHelper() {
        TestProject p = run("src/main/java/a/b/Names.java", """
            package a.b;
            class OwnerController { }
            class ControllerAdviceHelper { }
            class OrderServiceImpl { }
            class OrderHandler { }
            class NightlyJob { }
            class OwnerRepo { }
            class OwnerDao { }
            class OwnerDto { }
            class Service { }
            class Plain { }
            """);
        assertEquals("Controller", layer(p, "a.b.OwnerController"));
        assertEquals("Controller", p.byId("a.b.OwnerController").role);
        assertEquals("Other", layer(p, "a.b.ControllerAdviceHelper"));
        assertNull(p.byId("a.b.ControllerAdviceHelper").role);
        assertEquals("Service", layer(p, "a.b.OrderServiceImpl"));
        assertEquals("Manager", layer(p, "a.b.OrderHandler"));
        assertEquals("Manager", layer(p, "a.b.NightlyJob"));
        assertEquals("Repository", layer(p, "a.b.OwnerRepo"));
        assertEquals("Repository", layer(p, "a.b.OwnerDao"));
        assertEquals("Model", layer(p, "a.b.OwnerDto"));
        assertEquals("Other", layer(p, "a.b.Service"));
        assertEquals("Other", layer(p, "a.b.Plain"));
    }

    @Test void packageFallback() {
        TestProject p = run(
            "src/main/java/a/service/Foo.java", "package a.service; class Foo { void m() {} }",
            "src/main/java/a/domain/Entities.java", "package a.domain.entities; class Bar { }",
            "src/main/java/a/api/Thing.java", "package a.api; class Thing { }");
        assertEquals("Service", layer(p, "a.service.Foo"));
        assertEquals("Service", layer(p, "a.service.Foo.m()"));
        assertEquals("Model", layer(p, "a.domain.entities.Bar"));
        assertEquals("Other", layer(p, "a.api.Thing"));
        assertNull(p.byId("a.service.Foo").role);
    }

    @Test void testsStayTest() {
        TestProject p = run("src/test/java/a/FooTest.java", """
            package a;
            @Service class FooTest { @GetMapping("/x") void m() {} }
            """);
        assertEquals("Test", layer(p, "a.FooTest"));
        assertEquals("Test", layer(p, "a.FooTest.m()"));
        assertNull(p.byId("a.FooTest.m()").route);
    }

    @Test void metaAnnotation() {
        TestProject p = run("src/main/java/a/Meta.java", """
            package a;
            @Service @interface DomainService { }
            @DomainService class Pricing { }
            @interface Chained { }
            @RestController @interface Rest { }
            @Rest @interface Rest2 { }
            @Rest2 class Deep { @GetMapping("/d") void m() {} }
            """);
        assertEquals("Service", layer(p, "a.Pricing"));
        assertEquals("Api", layer(p, "a.Deep"));
        assertEquals("/d", p.byId("a.Deep.m()").route);
    }

    @Test void nestedTypes() {
        TestProject p = run("src/main/java/a/Nest.java", """
            package a;
            @Service class Outer {
                static class Inner { void m() {} }
                @Entity static class Ent { }
                interface Cb { }
            }
            """);
        assertEquals("Service", layer(p, "a.Outer.Inner"));
        assertEquals("Service", layer(p, "a.Outer.Inner.m()"));
        assertEquals("Model", layer(p, "a.Outer.Ent"));
        assertEquals("Service", layer(p, "a.Outer.Cb"));
    }

    @Test void springDataRepositories() {
        TestProject p = run("src/main/java/a/Repos.java", """
            package a;
            interface OwnerRepository extends CrudRepository<Owner, Integer> { }
            interface Base extends JpaRepository<Owner, Integer> { }
            interface Derived extends Base { }
            interface Thing extends org.springframework.data.repository.PagingAndSortingRepository<Owner, Integer> { }
            interface Plain2 extends Comparable<Owner> { }
            class Owner { }
            """);
        assertEquals("Repository", layer(p, "a.OwnerRepository"));
        assertEquals("Repository", layer(p, "a.Base"));
        assertEquals("Repository", layer(p, "a.Derived"));
        assertEquals("Repository", layer(p, "a.Thing"));
        assertEquals("Other", layer(p, "a.Plain2"));
        assertEquals("Other", layer(p, "a.Owner"));
    }

    // ---------------------------------------------------------------- routes

    @Test void springRoutes() {
        TestProject p = run("src/main/java/a/Owners.java", """
            package a;
            @RestController
            @RequestMapping("/api/owners/")
            class OwnerController {
                @GetMapping("/{ownerId}") void get() {}
                @PostMapping void create() {}
                @PutMapping(path = "{id}") void put() {}
                @DeleteMapping(value = {"/x", "/y"}) void del() {}
                @PatchMapping("//p//") void patch() {}
                @RequestMapping(value = "/any", method = RequestMethod.GET) void any() {}
                void helper() {}
                private void priv() {}
            }
            @RestController class Root { @GetMapping("/") void root() {} @GetMapping void none() {} }
            """);
        assertEquals("/api/owners/{ownerId}", p.byId("a.OwnerController.get()").route);
        assertEquals("/api/owners", p.byId("a.OwnerController.create()").route);
        assertEquals("/api/owners/{id}", p.byId("a.OwnerController.put()").route);
        assertEquals("/api/owners/x", p.byId("a.OwnerController.del()").route);
        assertEquals("/api/owners/p", p.byId("a.OwnerController.patch()").route);
        assertEquals("/api/owners/any", p.byId("a.OwnerController.any()").route);
        assertNull(p.byId("a.OwnerController.helper()").route);
        assertEquals("/", p.byId("a.Root.root()").route);
        assertEquals("/", p.byId("a.Root.none()").route);
        assertEquals(8L, p.ctx.stats.get("routes"));
        assertEquals(0L, p.ctx.stats.get("routesUnresolved"));
    }

    @Test void constantsAndConcatenation() {
        TestProject p = run(
            "src/main/java/a/Paths.java", """
                package a;
                public final class Paths { public static final String BASE = "/api"; public static final String V1 = BASE + "/v1"; }
                """,
            "src/main/java/a/C.java", """
                package a;
                import static a.Paths.V1;
                @RestController
                @RequestMapping(Paths.BASE)
                class C {
                    static final String LOCAL = "/local";
                    @GetMapping(LOCAL) void a() {}
                    @GetMapping(Paths.V1 + "/x") void b() {}
                    @GetMapping(V1) void c() {}
                    @GetMapping(value = LOCAL + "/" + "z") void d() {}
                }
                """);
        assertEquals("/api/local", p.byId("a.C.a()").route);
        assertEquals("/api/api/v1/x", p.byId("a.C.b()").route);
        assertEquals("/api/api/v1", p.byId("a.C.c()").route);
        assertEquals("/api/local/z", p.byId("a.C.d()").route);
    }

    @Test void unresolvedConstantGivesNoRoute() {
        TestProject p = run("src/main/java/a/U.java", """
            package a;
            @RestController class U {
                @GetMapping(Other.MISSING) void a() {}
                @GetMapping("${app.base}/x") void b() {}
                @GetMapping("/ok") void c() {}
                static final String NOT_CONST = compute();
                @GetMapping(NOT_CONST) void d() {}
            }
            """);
        assertNull(p.byId("a.U.a()").route);
        assertNull(p.byId("a.U.b()").route);
        assertEquals("/ok", p.byId("a.U.c()").route);
        assertNull(p.byId("a.U.d()").route);
        assertEquals(3L, p.ctx.stats.get("routesUnresolved"));
        assertEquals(1L, p.ctx.stats.get("routes"));
    }

    @Test void unresolvedClassPathBlocksMethods() {
        TestProject p = run("src/main/java/a/U.java", """
            package a;
            @RestController @RequestMapping(Missing.BASE) class U { @GetMapping("/a") void a() {} }
            """);
        assertNull(p.byId("a.U.a()").route);
        assertEquals(1L, p.ctx.stats.get("routesUnresolved"));
    }

    @Test void jaxRsRoutes() {
        TestProject p = run("src/main/java/a/R.java", """
            package a;
            import javax.ws.rs.*;
            @Path("/loans")
            class LoanApiResource {
                @GET @Path("{loanId}") void one() {}
                @POST void create() {}
                @Path("sub") void locator() {}
                void other() {}
            }
            """);
        assertEquals("Api", layer(p, "a.LoanApiResource"));
        assertEquals("Controller", p.byId("a.LoanApiResource").role);
        assertEquals("/loans/{loanId}", p.byId("a.LoanApiResource.one()").route);
        assertEquals("/loans", p.byId("a.LoanApiResource.create()").route);
        assertNull(p.byId("a.LoanApiResource.locator()").route);
        assertNull(p.byId("a.LoanApiResource.other()").route);
    }

    @Test void inheritedFromInterface() {
        TestProject p = run("src/main/java/a/I.java", """
            package a;
            @RequestMapping("/pets")
            interface PetsApi {
                @GetMapping("/{id}") String get(Integer id);
                @PostMapping String add(String name);
            }
            @RestController class PetsController implements PetsApi {
                public String get(Integer id) { return null; }
                public String add(String name) { return null; }
                public void extra() {}
            }
            """);
        assertEquals("Other", layer(p, "a.PetsApi"));
        assertNull(p.byId("a.PetsApi.get(java.lang.Integer)").route);
        assertEquals("/pets/{id}", p.byId("a.PetsController.get(java.lang.Integer)").route);
        assertEquals("/pets", p.byId("a.PetsController.add(java.lang.String)").route);
        assertNull(p.byId("a.PetsController.extra()").route);
        assertEquals(2L, p.ctx.stats.get("routesInherited"));
    }

    // ---------------------------------------------------------------- roles

    @Test void entryPointRoles() {
        TestProject p = run("src/main/java/a/E.java", """
            package a;
            @Component class Jobs {
                @Scheduled(fixedRate = 5) void tick() {}
                @KafkaListener(topics = "t") void onMsg(String s) {}
                @RabbitListener(queues = "q") void onRabbit(String s) {}
                @JmsListener(destination = "d") void onJms(String s) {}
                @EventListener void onEvent(Object e) {}
                void plain() {}
            }
            @Component class Boot implements CommandLineRunner { public void run(String... args) {} void run() {} }
            @Component class Boot2 implements org.springframework.boot.ApplicationRunner { public void run(ApplicationArguments a) {} }
            class NotRunner { void run(String s) {} }
            """);
        assertEquals("Scheduled", p.byId("a.Jobs.tick()").role);
        assertEquals("Listener", p.byId("a.Jobs.onMsg(java.lang.String)").role);
        assertEquals("Listener", p.byId("a.Jobs.onRabbit(java.lang.String)").role);
        assertEquals("Listener", p.byId("a.Jobs.onJms(java.lang.String)").role);
        assertEquals("Listener", p.byId("a.Jobs.onEvent(java.lang.Object)").role);
        assertNull(p.byId("a.Jobs.plain()").role);
        assertEquals("Runner", p.byId("a.Boot.run(java.lang.String[])").role);
        assertNull(p.byId("a.Boot.run()").role);
        assertEquals("Runner", p.byId("a.Boot2.run(ApplicationArguments)").role);
        assertNull(p.byId("a.NotRunner.run(java.lang.String)").role);
        assertEquals("Manager", layer(p, "a.Jobs"));
        assertEquals("Manager", layer(p, "a.Boot"));
        assertEquals("Other", layer(p, "a.NotRunner"));
    }

    // ---------------------------------------------------------------- http edges

    private static final String CONTROLLER = """
        package s;
        @RestController @RequestMapping("/inventory")
        class InventoryController {
            @GetMapping("/items/{id}") String item(Long id) { return null; }
            @GetMapping("/items") String list() { return null; }
            @PostMapping("/items") String create(String x) { return null; }
            @GetMapping("/dup") String dup1() { return null; }
            @GetMapping("/dup") String dup2() { return null; }
        }
        """;

    @Test void feignEdgeWhenUnique() {
        TestProject p = run(
            "src/main/java/s/InventoryController.java", CONTROLLER,
            "src/main/java/s/Client.java", """
                package s;
                @FeignClient(name = "inventory", path = "/inventory")
                interface InventoryClient {
                    @GetMapping("/items/{id}") String item(@PathVariable Long id);
                    @PostMapping("/items") String create(String x);
                    @GetMapping("/dup") String dup();
                    @GetMapping("/nothing") String nothing();
                }
                @Service class OrderService {
                    InventoryClient client;
                    void place() { client.item(1L); client.dup(); }
                }
                """);
        assertEquals("Other", layer(p, "s.InventoryClient"));
        assertNull(p.byId("s.InventoryClient.item(java.lang.Long)").route);
        List<String> http = p.http();
        assertTrue(http.contains("s.InventoryClient.item(java.lang.Long) -> s.InventoryController.item(java.lang.Long)"), http.toString());
        assertTrue(http.contains("s.OrderService.place() -> s.InventoryController.item(java.lang.Long)"), http.toString());
        assertTrue(http.contains("s.InventoryClient.create(java.lang.String) -> s.InventoryController.create(java.lang.String)"), http.toString());
        // two candidates for /dup, none for /nothing: no edge
        assertEquals(3, http.size(), http.toString());
        assertEquals(1L, p.ctx.stats.get("httpAmbiguous"));
    }

    @Test void feignVerbMustMatch() {
        TestProject p = run(
            "src/main/java/s/InventoryController.java", CONTROLLER,
            "src/main/java/s/Client.java", """
                package s;
                @FeignClient(name = "inventory")
                interface Client { @PutMapping("/inventory/items") String wrong(); @GetMapping("/inventory/items") String right(); }
                """);
        assertEquals(List.of("s.Client.right() -> s.InventoryController.list()"), p.http());
    }

    @Test void restTemplateAndWebClient() {
        TestProject p = run(
            "src/main/java/s/InventoryController.java", CONTROLLER,
            "src/main/java/s/Caller.java", """
                package s;
                @Service class Caller {
                    RestTemplate rest; WebClient web;
                    void a() { rest.getForObject("http://inventory/inventory/items/5", String.class); }
                    void b(String id) { rest.getForEntity("/inventory/items/" + id, String.class); }
                    void c() { rest.postForObject("/inventory/items", "x", String.class); }
                    void d() { web.get().uri("/inventory/items").retrieve(); }
                    void e() { rest.getForObject("https://api.example.com/inventory/items", String.class); }
                    void f(String base) { rest.getForObject(base + "/inventory/items", String.class); }
                    void g() { rest.getForObject("/inventory/dup", String.class); }
                    void h() { rest.getForObject("/other/place", String.class); }
                    void i() { rest.exchange("/inventory/items", HttpMethod.POST, null, String.class); }
                }
                """);
        List<String> http = p.http();
        assertTrue(http.contains("s.Caller.a() -> s.InventoryController.item(java.lang.Long)"), http.toString());
        assertTrue(http.contains("s.Caller.b(java.lang.String) -> s.InventoryController.item(java.lang.Long)"), http.toString());
        assertTrue(http.contains("s.Caller.c() -> s.InventoryController.create(java.lang.String)"), http.toString());
        assertTrue(http.contains("s.Caller.d() -> s.InventoryController.list()"), http.toString());
        assertTrue(http.contains("s.Caller.i() -> s.InventoryController.create(java.lang.String)"), http.toString());
        assertEquals(5, http.size(), http.toString());
    }

    @Test void literalRouteBeatsVariableRoute() {
        TestProject p = run(
            "src/main/java/s/C.java", """
                package s;
                @RestController class C {
                    @GetMapping("/owners/{id}") void byId() {}
                    @GetMapping("/owners/new") void form() {}
                }
                """,
            "src/main/java/s/K.java", """
                package s;
                @Service class K {
                    RestTemplate rest;
                    void a() { rest.getForObject("/owners/new", String.class); }
                    void b() { rest.getForObject("/owners/7", String.class); }
                }
                """);
        assertEquals(List.of("s.K.a() -> s.C.form()", "s.K.b() -> s.C.byId()"), p.http());
    }

    @Test void layerCounters() {
        TestProject p = run("src/main/java/a/All.java", "package a; @Service class A {} @Service class B {} @Entity class E {}");
        assertEquals(2L, p.ctx.stats.get("layer.Service"));
        assertEquals(1L, p.ctx.stats.get("layer.Model"));
    }

    @Test void runTwiceKeepsResult() {
        TestProject p = run("src/main/java/a/A.java", "package a; @RestController class A { @GetMapping(\"/x\") void m() {} }");
        new SpringPass().run(p.ctx);
        GraphNode n = p.byId("a.A.m()");
        assertEquals("/x", n.route);
    }

    @Test void classImplementingApiInterfaceWithoutStereotype() {
        TestProject p = run("src/main/java/a/J.java", """
            package a;
            @Path("/loans") interface LoansApi { @GET @Path("{id}") String one(Long id); }
            class LoansImpl implements LoansApi { public String one(Long id) { return null; } }
            @RequestMapping("/pets") interface PetsApi { @GetMapping("/{id}") String get(Long id); }
            class PetsImpl implements PetsApi { public String get(Long id) { return null; } }
            @FeignClient(name = "x") @RequestMapping("/f") interface FooClient { @GetMapping("/a") String a(); }
            class FooFallback implements FooClient { public String a() { return null; } }
            interface Plain { @GetMapping("/z") String z(); }
            class PlainImpl implements Plain { public String z() { return null; } }
            """);
        assertEquals("Api", layer(p, "a.LoansImpl"));
        assertEquals("/loans/{id}", p.byId("a.LoansImpl.one(java.lang.Long)").route);
        assertEquals("Controller", layer(p, "a.PetsImpl"));
        assertEquals("/pets/{id}", p.byId("a.PetsImpl.get(java.lang.Long)").route);
        assertEquals("Other", layer(p, "a.FooFallback"));
        assertNull(p.byId("a.FooFallback.a()").route);
        assertEquals("Other", layer(p, "a.PlainImpl"));
        assertNull(p.byId("a.PlainImpl.z()").route);
    }
}
