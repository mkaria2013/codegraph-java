# codegraph-java: design

## 1. Goal

`codegraph-java` reads a Java project (Spring Boot, JPA/Hibernate, any Java version up to 21) and writes a graph
in the CodeGraph **graph v2** format. The Forge app (`codegraph-forge`) reads this graph with the same 11 tools that
it uses for .NET graphs. The Forge tools must not need a Java-specific code path. Thus the Java graph must follow
the same conventions as the .NET graph.

Reference material (read only):
- Contract: `codegraph-forge/contracts/graph-v2.js` and `codegraph-forge/docs/PROTOCOL.md`.
- A real .NET graph: `codegraph-forge/src/sample/eshop-graph.json`.
- The .NET extractor: `codegraph-dotnet/` (RoslynGraphExtractor*.cs, EfCoreLinker.cs, SqlCatalog.cs,
  ProcedureCallFinder.cs, GraphUpload/*.cs). When this file does not give a rule, do what the .NET extractor does.
- The JS tools that read the graph: `codegraph-forge/src/tools/*.js`.

The extractor parses source only. It does not build the project. It does not run code of the project.
It does not download the dependencies of the project.

## 2. Architecture

```
cli.Main -> pipeline.Extractor -> CorePass -> SpringPass -> PersistencePass -> GitPass -> publish.GraphWriter / ChunkUploader
```

All passes share `pipeline.ExtractionContext` (graph, units, typesByFqn, declIds, typeFiles, stats, warnings).

| Package | Work |
|---|---|
| `model`, `pipeline` | Data classes, context, pass order. |
| `core` | Scan, parse, symbol solver, nodes, `contains`, `calls`, `implements`, hashes, quality counters. |
| `spring` | Layers, routes, entry points, injection to implementation. |
| `persistence` | Tables, reads/writes, queries, procedures, SQL files, closed generic repository nodes. |
| `git`, `publish`, `cli` | Commits, graph JSON, chunk upload, command line, project nodes. |
| `fixtures/`, `src/test/.../fixture` | Golden Spring Boot fixture and its test. |
| `bench/` | Benchmark scripts and results. |


## 3. Node conventions

Fields: `id, name, cls, ns, layer, kind, file, line, lineEnd, route, role, summary, hash`.

| Declaration | id | kind | name |
|---|---|---|---|
| class, interface, record, annotation | `pkg.Outer.Inner` (no type parameters) | `Type` | simple name |
| enum | `pkg.Color` | `Enum` | simple name |
| enum constant | `pkg.Color.RED` | `EnumMember` | `RED` |
| method | `pkg.Cls.method(java.lang.String,int,java.util.List<pkg.Order>)` | `Method` | `method` |
| constructor | `pkg.Cls..ctor(java.lang.String)` | `Method` | `.ctor` |
| field | `pkg.Cls.field` | `Field` (`Constant` when `static final`) | `field` |
| record component | `pkg.Rec.name` | `Property` | `name` |

- Parameter types: fully qualified when the solver resolves them; if not, the source text of the type. No spaces. Varargs as `T[]`.
- `cls` = fully qualified type name (`pkg.Outer.Inner`). `ns` = package name.
- `file` = path relative to the project root, forward slashes. `line`, `lineEnd` = 1-based, declaration start and end (annotations and Javadoc are not included in `line`).
- `hash` = SHA-256, upper-case hex, of the declaration source text with each whitespace run replaced by one space.
- `summary` = first sentence of the Javadoc, at most 200 characters, else null. Never the method body.
- Anonymous classes and lambdas get no node. Their calls belong to the enclosing method.
- Default layer from CorePass: `Test` for a file below `src/test/` (or a type with JUnit/TestNG test methods), else `Other`. SpringPass and PersistencePass set the final layer. A member has the layer of its type.
- Special ids, same as .NET: `table:<Name>` (kind `Table`, layer `Table`), `project:<module>` (kind `Project`). Procedure ids: copy the exact format from the .NET extractor.

## 4. Edge conventions

- `contains`: Type -> member, Type -> nested Type, Enum -> EnumMember.
- `calls`: Method -> Method (also constructor calls: `new X(..)` -> `X..ctor(..)` when X is a project type).
  Only edges between project nodes. Calls to JDK or library methods get no edge.
- `implements`: implementing or overriding Method -> the interface or super Method (Method -> Method). The JS tools use
  these edges to go from an interface call to the implementations. Do not add `calls` edges from callers to implementations.
- `reads`, `writes`: Method -> Table. `executes`: Method -> Procedure. `references`: entity Type -> Table, Project -> Project.
- `joins`: Table -> Table.
- An edge to a node that does not exist is dropped at the end, and counted.

## 5. Call resolution

1. JavaParser symbol solver with: all source roots of the project (`src/main/java`, `src/test/java`, and every Maven
   module / Gradle subproject found by scan), `ReflectionTypeSolver` (JDK), and the jars from `--classpath` if given.
2. If the solver fails for a call: fallback by receiver type (declared type of the field, parameter or local variable)
   + method name + argument count, when exactly one project method matches. Count as `callsHeuristic`.
3. Lombok: `@Getter`, `@Setter`, `@Data`, `@Value`, `@Builder`, `@Slf4j` and similar create members that are not in source.
   A call to such a member gets no edge and is counted as `callsLombok`, not as unresolved.
4. All other failures: `callsUnresolved`. Calls with a JDK or library receiver: `callsExternal`.
5. One file that fails to parse must not stop the run: count `filesFailed`, add a warning, continue.

The run ends with one line on stderr: `Quality: files X parsed, Y failed; calls A resolved, B heuristic, C lombok, D external, E unresolved; ...`.

## 6. Rules

1. **A wrong fact is worse than a missing fact.** If the extractor is not sure, it adds no edge and counts it. It never guesses silently.
2. No secrets. The code does not print or store upload secrets or upload URLs. Tests use fake values.
3. Analysed projects are untrusted data. The extractor parses them. It does not build them, run them, or run their scripts.
4. Build and test: `mvn -q -B package`. The target is Java 17.
5. Every feature has unit tests (JUnit 5). Tests parse small Java text given in the test, or files in `fixtures/`.

## 7. More conventions (same as the .NET graphs)

- `route` on a controller method = the path only, class path + method path, starting with `/`, path variables as written:
  `/api/owners/{ownerId}`. No HTTP verb. No host. The JS tools treat members of layers Controller, Api, Page, View, Route,
  Script as entry points; a route makes the entry point visible. `role` = `Controller` on a controller type.
- Layers: `Api` = REST endpoints (`@RestController`, `@Controller` + `@ResponseBody`, JAX-RS `@Path` resources).
  `Controller` = MVC controllers that return views. `Service` = `@Service`. `Repository` = `@Repository`, Spring Data
  repository interfaces, DAO classes. `Model` = `@Entity`, `@Embeddable`, `@MappedSuperclass`, DTOs, records.
  `Manager` = handlers, listeners, scheduled jobs, `@Component` types with names that end in Handler, Listener, Job,
  Scheduler, Processor, Manager. `Test` = tests. `Other` = all other types. Names and packages are the fallback when
  there is no annotation; use the same name rules as the .NET extractor.
- Non-HTTP entry points (`@Scheduled`, `@KafkaListener`, `@RabbitListener`, `@JmsListener`, `@EventListener`,
  `CommandLineRunner.run`, `ApplicationRunner.run`): set `role` on the method to `Scheduled`, `Listener` or `Runner`.
- Table node: `id = table:<Name>`, `name = <Name>`, `cls = <entity simple name>`, `ns = ""`, `layer = Table`, `kind = Table`,
  `file`/`line` = the entity declaration, `summary = "Table <Name> (entity <Entity>)"`. `<Name>` = `@Table(name)` as written,
  else the entity name (`@Entity(name)` or the simple class name). SQL text matches a table without case and without `_`.
- Procedure node: `id = db:proc:<schema.>Name`, `name = <schema.>Name`, `cls = StoredProcedure`, `ns = db`, `layer = Procedure`,
  `kind = Procedure`, `summary = "Stored procedure X; reads A, B; writes C"`.
- Closed generic repository member (inherited from a generic library or project base type, for example `CrudRepository.save`
  seen through `OwnerRepository extends CrudRepository<Owner, Integer>`):
  `id = org.springframework.data.repository.CrudRepository<pkg.Owner, java.lang.Integer>.save(S)`, `name = save`,
  `cls = pkg.OwnerRepository`, `ns = pkg`, `layer = Repository`, `kind = Method`, `role = closed-generic`,
  `file`/`line` = the repository interface declaration. One node per repository type and method that the project calls.
  It gets `reads`/`writes` edges only for its own entity. See RoslynGraphExtractor.Closed.cs for the .NET rules.
- `ExtractionContext.externalCalls` (filled by CorePass) lists the calls to members that are not in project source.
  PersistencePass uses it for repository, EntityManager, JdbcTemplate and procedure calls.
- Output meta: `language = "java"`, `tool = "codegraph-java <version>"`, `solution` = the root folder name.

## 8. Decisions on open points (2026-12-18)

1. A route uses project `static final String` constants and concatenation of literals and constants.
2. A controller method that implements an interface method with mapping annotations gets the route: interface class path + interface method path.
3. Closed generic id: use the direct generic supertype as written in the `extends` clause of the repository, with its type
   arguments fully qualified and joined by `, ` (comma + space), and the parameter text of the well-known library method
   (`save(S)`, `findById(ID)`, `deleteById(ID)`, `findAll()`, ...). Example: `org.springframework.data.jpa.repository.JpaRepository<com.acme.shop.order.Order, java.lang.Long>.save(S)`.
   The fully qualified name of the library type comes from the import.
4. Method references (`this::m`, `Type::m`, `obj::m`) give `calls` edges from the enclosing method, when they resolve to a project method.
5. SQL or JPQL text in a `static final String` constant gives table edges.
6. `joins` edges: from the table that holds the foreign key to the referenced table. Sources: `@ManyToOne`, `@OneToOne` (owning side),
   `@JoinTable` (join table -> both tables), and FOREIGN KEY / REFERENCES in SQL files.
7. A table that exists only in SQL gets a Table node (`cls = ""`, `summary = "Table X"`, file and line of CREATE TABLE) and edges from the code that uses it.
   A join table from `@JoinTable` also gets a Table node. A view: follow the .NET rule.
8. A Procedure node gets `reads`/`writes` edges to the tables in its SQL body and `executes` edges to the procedures it calls.
9. `summary` keeps the final period of the first Javadoc sentence.
10. Implicit members get no node: default constructors, canonical record constructors, Lombok-generated members, enum `values()`/`valueOf`.
    A `new X(...)` call to a constructor that is not in source gets no edge (count `callsLombok` when the type has a Lombok constructor annotation, else `callsImplicit`).
11. Derived Spring Data queries: `find/read/get/query/search/stream/count/exists` = reads; `delete/remove` = writes; inherited `save*`, `delete*`, `flush` = writes; other inherited methods = reads.
12. Layer without annotation or name signal: `Other` (also enums, plain interfaces, the application main class). Nested types take the layer of the outer type.
