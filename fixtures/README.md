# Fixtures for the golden test

Test class: `src/test/java/io/codegraph/java/fixture/FixtureGoldenTest.java`.
Run the always-on check: `mvn -q -B package`. It checks the expected files against the fixture source (no extractor).
Run the extractor check: `mvn -q -B test -Dgolden=true`. Add `-Dgolden.open=true` to fail on open points as well.

The expected facts come from `DESIGN.md` and from the fixture source. They never come from extractor output.
`fixtures/tools/gen-expected.js` and `gen-versions.js` build the expected JSON files. They find each line number by a
unique marker text in the source. Run them again after any edit of a fixture file: `node fixtures/tools/gen-expected.js`.

Expected file format: `nodes`, `edges`, `forbiddenEdges`, `forbiddenNodes`, `forbiddenNodePrefixes`, `notes`.
A node field that is absent is not checked. A field with the value null must be null.
An item with `"open": "OP-x"` tests a point that DESIGN.md does not define (see the open points below).

## shop-app (`fixtures/shop-app`, base `src/main/java/com/acme/shop/`)

| Feature | Files |
|---|---|
| `@RestController`, class `@RequestMapping`, Get/Post/Delete mapping | `order/OrderController.java` |
| Route from a `static final String` constant | `order/OrderController.java` (`recent`), `common/ApiPaths.java` |
| MVC `@Controller` that returns a view name | `web/HomeController.java` |
| Controller that implements an interface with the mapping annotations | `customer/CustomerApi.java`, `customer/CustomerController.java` |
| Service interface + `@Service`, constructor injection, `@Autowired` field | `order/OrderService.java`, `order/OrderServiceImpl.java` |
| Second service pair, Lombok `@RequiredArgsConstructor`, calls to Lombok getters/setters | `customer/CustomerService.java`, `customer/CustomerServiceImpl.java` |
| Abstract generic base service, override, `super` call | `common/AbstractCrudService.java`, `catalog/ProductService.java` |
| `@Entity` with `@Table`, without `@Table`, `@ManyToOne`, `@OneToMany` | `order/Order.java`, `order/OrderLine.java`, `customer/Customer.java` |
| `@ManyToMany` + `@JoinTable` | `catalog/Product.java`, `catalog/Category.java` |
| `@Embeddable`, `@MappedSuperclass` | `common/Address.java`, `common/BaseEntity.java` |
| Legacy `javax.persistence` entity and DAO | `customer/LegacyCustomerNote.java`, `dao/LegacyOrderDao.java` |
| Spring Data repository: derived queries, `@Query` JPQL, `@Modifying`, native query, `@Procedure` | `order/OrderRepository.java` |
| Repository on `CrudRepository`, second entity repositories | `customer/CustomerRepository.java`, `catalog/ProductRepository.java` |
| Calls to inherited `save`, `findById`, `deleteById`, `findAll` (closed generic nodes) | `order/OrderServiceImpl.java`, `customer/CustomerServiceImpl.java` |
| `EntityManager`: persist, find, createQuery, createNativeQuery | `dao/LegacyOrderDao.java` |
| `JdbcTemplate`: literal SQL, SQL in a constant, join, dynamic SQL (no edge) | `dao/ReportDao.java` |
| Stored procedures: `SimpleJdbcCall`, `{call ...}` | `dao/StockDao.java` |
| `@Scheduled`, `@KafkaListener`, `@EventListener`, `CommandLineRunner` | `jobs/ReportJob.java`, `jobs/OrderEventListener.java`, `jobs/StartupRunner.java` |
| Lombok `@Data` DTO, `record`, enum with method and constructor | `order/OrderDto.java`, `order/OrderSummary.java`, `order/OrderStatus.java` |
| Nested static class, anonymous class, lambda, method reference | `order/OrderServiceImpl.java` (`Totals`, `describe`, `broadcast`, `summaries`) |
| Overloads (`find(Long)`/`find(String)`, `Fmt.of` x3), static import, varargs, generic method | `order/OrderServiceImpl.java`, `util/Fmt.java`, `util/Strings.java` |
| JUnit 5 tests, Mockito code, test calls to service and controller | `src/test/java/com/acme/shop/**` |
| SQL: tables, foreign keys, SQL-only table, view, procedures | `src/main/resources/schema.sql`, `db/migration/V1__init.sql`, `V2__procs.sql` |
| Main class | `ShopApplication.java` |

The fixture is never built. The Spring, JPA and Lombok jars are not available.
Method ids in the expected file avoid parameter types from Spring and type variables for this reason.

## java-versions (`fixtures/java-versions`)

| Level | File |
|---|---|
| Java 8: anonymous classes, raw types | `Java8Style.java` |
| Java 17: records, sealed interface, text block, `var`, switch expression | `Java17Features.java` |
| Java 21: record patterns, pattern matching for switch | `Java21Features.java` |

Expectation: every file parses (`filesFailed` = 0) and the listed nodes and edges exist.

## Open points (DESIGN.md is not clear)

Each point has a tag in the expected files. The proposal is the value that the expected file uses.

| Tag | Question | Proposal |
|---|---|---|
| OP-const-route | Does a route use a `static final String` constant from the project? | Yes. `@GetMapping(ApiPaths.RECENT)` gives `/api/orders/recent`. Also resolve `A + B` of constants. |
| OP-iface-route | Which route has a controller method whose mapping is on the interface? | Interface class path + interface method path, set on the implementing method: `/api/customers/{id}`. |
| OP-closed-decl | What is the closed generic id when the library jar is missing? Where is `findById` declared? | Declaring type = the direct library supertype in the `extends` clause (`JpaRepository<...>`). Parameter types as in the Spring source (`S`, `ID`). The `CrudRepository.save(S)` id in DESIGN.md is exact and is not open. |
| OP-method-ref | Does a method reference (`this::toSummary`, `OrderDto::of`) give a `calls` edge? | Yes, from the enclosing method, like a lambda call. |
| OP-const-sql | Does SQL in a `static final String` constant give table edges? | Yes, when the constant is a literal in project source. |
| OP-joins | Where do `joins` edges come from? | FK constraints in SQL files and `@ManyToOne` / `@JoinColumn`. Direction: table with the FK column -> referenced table. |
| OP-sql-only-table | Does a table that only exists in SQL get a node? | Yes, `table:audit_log`, `file`/`line` = the `CREATE TABLE` statement. A write by SQL text gives a `writes` edge. |
| OP-proc-tables | Does a procedure node have `reads`/`writes` edges to tables? | Yes, from the procedure body in the SQL file (as in the .NET database graph). |
| OP-summary | Does `summary` keep the final period of the first sentence? | Yes: `Finds one order by id.` |
| OP-implicit-ctor | Do implicit constructors (default, record canonical) get a node? | No. Only constructors that are written in source. |

Points that the fixture does not test, because DESIGN.md gives no rule (not in the expected files):
- Layer of an interface without annotation (`OrderService`), of an enum, of `OrderNotifier`, of `StartupRunner`, of nested types, and of `ShopApplication`. Proposal: interface takes the layer of its single implementation; the rest is `Other`.
- Parameter types from unresolved Spring classes (`Model`) and type variables (`T`). Proposal: write the source text.
- Join table node for `@JoinTable` (`product_category`) and the view `v_order_totals`. Proposal: a Table node for the join table, none for the view.
- A procedure that no code calls (none in the fixture). Proposal: no node.
- Whether `reads`/`writes` of a derived Spring Data query follow the method name prefix. The fixture assumes: find/count/exists/get/read = reads; delete/remove/save = writes.
