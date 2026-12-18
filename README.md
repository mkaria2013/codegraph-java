# codegraph-java

Java extractor for [CodeGraph](https://github.com/mkaria2013/codegraph-forge), the Forge app that lets Jira and Rovo
answer questions about a codebase from a call graph, without reading the source files.

`codegraph-java` reads a Java project (Spring Boot, JAX-RS, Micronaut, JPA/Hibernate, MyBatis) from source and writes the same graph format that
the .NET extractor ([codegraph-dotnet](https://github.com/mkaria2013/codegraph-dotnet)) writes. The Forge app stores
both. The Rovo agent "CodeGraph Navigator" then answers the same questions for Java and for .NET:

- Who calls this method, and from which HTTP routes?
- What does this endpoint call, down to the tables it reads and writes?
- Which entry points use this table?
- What does this Jira issue change, and what can it break?

## How it works

```
Java sources -> core pass -> Spring pass -> persistence pass -> git pass -> graph JSON -> signed upload to Forge
```

- **Source only.** The extractor parses `.java`, `.sql`, `hbm.xml` and MyBatis mapper `.xml` files. It does not build the project, does not
  run its code and does not download its dependencies. Any Java version up to 21 is read, and the Java 22 unnamed variable `_`; no matching JDK is needed.
- **A wrong fact is worse than a missing fact.** When the extractor is not sure about a call or a table, it adds no
  link and counts the case in the `Quality:` line.
- Annotations are matched by name, so the Spring and JPA jars are not needed on the class path.

## What it reads

| Area | Supported |
|---|---|
| Code | Classes, interfaces, enums, records, methods, constructors, fields, constants; call links; interface-to-implementation links; Lombok getters, setters and builders |
| Spring | `@RestController`, `@Controller`, `@RequestMapping` and the `@GetMapping` family, routes from constants and from API interfaces, `@Service`, `@Repository`, `@Component`, `@Scheduled`, listeners and runners |
| JAX-RS (Quarkus, Dropwizard, Jakarta REST) | `@Path` with `@GET`, `@POST` and the other verbs, API interfaces, sub-resource locators (a `@Path` method that gives another resource class) |
| Micronaut | `@Controller("/path")` with `@Get`, `@Post`, `@Put`, `@Delete`, `@Patch` |
| JPA / Hibernate | `@Entity`, `@Table`, inheritance, `@SecondaryTable`, `@JoinTable`, `@ElementCollection`, relations as table joins, `hbm.xml` classes |
| Spring Data | Derived query methods, `@Query` (JPQL and native), `@Modifying`, named queries, `@Procedure`, inherited `save` / `findById` / `delete` per repository |
| MyBatis | Mapper XML files (`select`, `insert`, `update`, `delete`, `include`, dynamic tags) and the `@Select`, `@Insert`, `@Update`, `@Delete` annotations |
| Other data access | `EntityManager`, Hibernate `Session`, Criteria, `JdbcTemplate`, `NamedParameterJdbcTemplate`, `JdbcClient`, `SimpleJdbcCall`, plain JDBC with constant SQL |
| SQL files | Tables, foreign keys, views, procedures and functions with the tables they read and write (Flyway and Liquibase SQL included) |
| Git | The last 300 commits with changed files, for the Jira issue impact panel |

## Requirements

- Java 17 or later to run the tool.
- Maven 3.9 to build it.
- Memory: the default heap is enough for small and medium projects. For a project of about 7,000 files use `-Xmx6g`.

## Build

```powershell
mvn -q -B package
```

The result is `target/codegraph-java-0.1.0.jar` (one file, all libraries inside).

## Use

Write a graph file and look at the summary:

```powershell
java -jar target/codegraph-java-0.1.0.jar C:\path\project --out graph.json
```

Publish to the Forge app. Open the **CodeGraph** admin page in Jira. It shows the upload URL and creates the upload
secret. Set both in the terminal, then publish:

```powershell
$env:CODEGRAPH_UPLOAD_URL = "<upload URL from the admin page>"
```

```powershell
$env:CODEGRAPH_UPLOAD_SECRET = "<secret from the admin page>"
```

```powershell
java -jar target/codegraph-java-0.1.0.jar C:\path\project --publish --product my-shop --source my-shop-api
```

`--product` is the id that the Rovo agent uses to tell codebases apart. `--source` names one repository inside a
product. Publishing the same source again replaces its graph.

All options:

```
java -jar codegraph-java.jar <projectRoot> [options]
  --out FILE         write the graph JSON file
  --product ID       product id (needed with --publish)
  --source ID        source id (needed with --publish)
  --publish          upload the graph to the Forge app
  --url-file FILE    file with the upload URL (or env CODEGRAPH_UPLOAD_URL)
  --classpath LIST   jar files, separated by ';' (better symbol resolution)
  --no-git           do not read git commits
  --no-tests         do not read test sources (smaller graph; test coverage is then not shown)
  --max-commits N    number of commits to read (default 300)
  --verbose          more output
```

Exit codes: 0 = done, 1 = failure, 2 = bad arguments or missing URL or secret. The secret is never printed and never
written to a file.

## Results on open-source projects

Measured on 2026-12-19 with `bench/run-all.sh`. The precision check takes a random sample of graph facts and
verifies each one against the source text with an independent script.

| Project | Java files | Extract time | Routes | Tables | Calls correct | Routes correct | Database links correct |
|---|---|---|---|---|---|---|---|
| spring-petclinic | 50 | 3 s | 17 | 7 | 276 of 276 | 17 of 17 | 7 of 7 |
| Shopizer 3.2.5 | 1,197 | 14 s | 299 | 90 | 300 of 300 | 299 of 299 | 200 of 200 |
| Apache Fineract 1.16.1 | 7,107 | 81 s | 971 | 278 | 300 of 300 | 300 of 300 | 195 of 200 |
| ThingsBoard 4.4.2 | 7,008 | 91 s | 933 | 109 | 300 of 300 | 300 of 300 | 190 of 200 |

- The flagged database links on Fineract and ThingsBoard use table names held in constants, or inherited tables. The
  check script cannot follow those. Seven of the fifteen were checked by hand and all seven were correct.
- Every tool answer was equal to a full reference walk of the graph (40 of 40 questions per project; 36 of 36 on petclinic).
- No file failed to parse in any of the four projects.

### Wider run on ten more projects

A second run checks that the extractor finishes on projects with other frameworks. Each project was extracted once,
with no change to its files. All ten finished with exit code 0, and every Java file parsed (18,567 of 18,567).

| Project | Stack | Java files | Time | Nodes | Routes | Tables | Table links |
|---|---|---|---|---|---|---|---|
| mybatis/jpetstore-6 | Spring MVC, MyBatis | 45 | 3 s | 578 | 22 | 13 | 36 |
| spring-boot-realworld-example-app | Spring Boot, MyBatis XML | 116 | 3 s | 715 | 19 | 7 | 80 |
| macrozheng/mall | Spring Boot, MyBatis XML | 523 | 8 s | 17,259 | 246 | 76 | 948 |
| quarkus-quickstarts | Quarkus, JAX-RS | 648 | 5 s | 2,547 | 284 | 26 | 8 |
| dropwizard | Dropwizard, JAX-RS | 932 | 17 s | 9,975 | 42 | 6 | 12 |
| micronaut-starter | Micronaut | 886 | 6 s | 7,934 | 12 | 0 | 0 |
| BroadleafCommerce | Spring MVC, Hibernate | 2,987 | 19 s | 35,036 | 96 | 180 | 148 |
| Keycloak | JAX-RS sub-resources, JPA | 8,868 | 78 s | 123,611 | 426 | 106 | 644 |
| halo | Spring WebFlux functional routes | 1,516 | 17 s | 15,894 | 0 | 1 | 0 |
| Jenkins | Stapler, no database | 2,046 | 25 s | 30,178 | 0 | 0 | 0 |

- The 1,053 MyBatis table links of mall, realworld and jpetstore were each checked against the mapper XML text
  (table name present in the statement, read or write kind equal): 1,053 of 1,053 correct.
- The 426 Keycloak routes were each checked against the annotations in the source. Known routes of the Keycloak
  Admin REST API are equal, for example `/admin/realms/{realm}/users/{user-id}`.
- halo and Jenkins do not declare routes with annotations (see Known limits). Their call graphs are complete.
- This run checks that the extractor finishes and that the new links are correct. It does not repeat the random
  sample precision check of the first table.

Token saving for "who calls X", on 20 random service and repository methods with 2 to 30 callers per project. The
ratio is the tokens an agent reads with a text search (the first 400 lines of each file that contains the name)
divided by the tokens of the CodeGraph answer:

| Project | CodeGraph answer (median tokens) | Median saving |
|---|---|---|
| Shopizer | 934 | 193x |
| ThingsBoard | 841 | 239x |
| Apache Fineract | 863 | 359x |

On a very small project the saving is small (spring-petclinic: 3 methods in the sample, 43x).

## Known limits

- Calls that the extractor cannot resolve get no link. On the two large projects about 72,000 calls are counted as
  unresolved; most are in test code or are chained calls on library types.
- SQL that is built at run time (for example with a `StringBuilder`) gives no table link. The case is counted as `sqlDynamic`.
- Routes that are not declared with annotations give no route: Spring WebFlux `RouterFunction` routes, servlets,
  Jenkins Stapler, Struts. The call graph of such a project is still complete.
- A JAX-RS sub-resource that more than one locator gives shows its shortest path as the route. A locator whose
  type is known only at run time gives no route.
- A MyBatis statement whose table name is a `${...}` substitution gives no table link.
- Not read: MongoDB and other non-JPA repositories, JPQL in XML files, annotations on getters instead of fields,
  a `@ManyToMany` relation without `@JoinTable`.
- Kotlin and Groovy sources are not read.

## Tests

```powershell
mvn -q -B test -Dgolden=true
```

The golden test extracts the hand-written project in `fixtures/shop-app` and compares the graph with a list of
expected facts and a list of facts that must not occur.

## Design

`DESIGN.md` gives the node and edge rules and the decisions that keep the Java graph equal in shape to the .NET graph.
