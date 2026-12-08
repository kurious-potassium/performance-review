# Java notes

Start with the [complete project walkthrough](#complete-project-walkthrough) for the folder map, every source file, request flows, database tables, Temporal, tests and debugging. Earlier lesson notes are retained below.

## Step 1: tools and entry point
- JDK: compiler (`javac`), runtime and development tools.
- JVM: executes bytecode, manages memory and performs runtime optimizations.
- JRE: JVM plus runtime libraries; modern development normally installs a JDK containing the runtime components.
- `.java` is source; compilation produces `.class` bytecode; a JAR packages classes/resources. A Boot executable JAR also includes dependency JARs.
- `package`: namespace, conventionally reflected by directories.
- `import`: allows a short type name; does not install a dependency or execute a module.
- `public class PerformanceReviewApplication`: accessible named class. Public top-level class name matches the filename, including case.
- `{ ... }` delimits a class or method body. Java statements usually end in `;`.
- `public static void main(String[] args)`: launcher entry point; public = accessible, static = no instance needed, void = no return value, String[] = array of strings, args = parameter name.
- `PerformanceReviewApplication.class`: the runtime Class object describing this type; not a constructor call.
- `SpringApplication.run(...)`: static method that bootstraps Spring and returns an application context; we do not need to store it yet.
- `@SpringBootApplication`: annotation combining configuration, auto-configuration and component scanning. It is metadata Spring interprets, not a JavaScript decorator executed in the same way.
- Spring's application context manages objects called beans. Constructor injection will be taught with the first service.
- `java.version=17` configures compilation through the Boot parent. Select JDK 17 separately with JAVA_HOME and PATH.

Enums, interfaces, collections and further reactive operators are deferred until a concrete example needs them. Java 25-specific features will be explained separately.

## Step 2: response record, controller and tests
- `public record HealthResponse(String status) {}`: a data carrier with a generated constructor, `status()` accessor, equals/hashCode/toString. Component fields are private and final; records cannot be subclassed. Immutability is shallow: a mutable object stored in a record could still change; our String is immutable.
- `new HealthResponse("UP")`: constructs an object through the record's canonical constructor. The declaration describes the type; `new` creates an instance.
- `@RestController`: a Spring controller whose handler return values become response bodies (combines Controller and ResponseBody semantics).
- `@GetMapping("/api/health")`: maps GET requests at that path to the method.
- `public Mono<HealthResponse> health()`: public instance method named health, no arguments, returning a Mono whose value type is HealthResponse. Angle brackets specify a generic type argument, not a comparison.
- `return Mono.just(...)`: return a publisher that emits the supplied non-null value then completes when subscribed. Value construction happens before Mono.just runs. Mono can alternatively complete empty or fail; it does not automatically create a background thread. WebFlux owns subscription.
- Imports come from Spring Web (`org.springframework.web.bind.annotation`) and Reactor (`reactor.core.publisher`), not the Java standard library.
- `@WebFluxTest(HealthController.class)`: focused Spring web test; class literal identifies the controller.
- `@Autowired private WebTestClient webTestClient`: Spring supplies a client to a private field in the test. This introduces injection; production constructor injection is the next lesson.
- `@Test`: marks a JUnit test method. Test class/method without public use package-private visibility, which JUnit supports. `void` means no return value; assertions signal failures.
- Fluent method chaining configures and checks a request. `.exchange()` performs it; `.expectStatus()` and `.expectBody()` assert results. JSONPath `$.status` selects the top-level status property.
- Maven `test` scope makes the test starter available to test code, without adding it to the packaged runtime dependencies.

Common mistakes: returning a raw String expecting a JSON object; assuming record accessors are getStatus(); treating records as deeply immutable; wrapping blocking I/O in Mono.just; calling subscribe()/block() in a controller; treating a slice test as proof of real server startup.

## Accelerated submission: code-reading notes
- Constructor injection: a service declares required collaborators as final fields and receives them in its constructor. Spring supplies matching beans. This is similar to Nest constructor injection, but Java has real runtime classes/interfaces and compile-time type checking.
- Records in Models.java are request/response DTOs. Enums constrain role, state and command values. A switch expression in ReviewPolicy returns the next state.
- DatabaseClient binds SQL parameters; TransactionalOperator wraps a reactive publisher in a database transaction. flatMap chains dependent asynchronous work; concatMap preserves sequential database operations.
- Mono.fromCallable(...).subscribeOn(Schedulers.boundedElastic()) offloads BCrypt CPU/blocking integration from request event loops. Merely wrapping a blocking call in Mono.just would not do that.
- ReviewPolicy is a pure domain rule class, separated so transitions can be tested without Spring or a database. No interface is added merely for abstraction.
- Temporal workflow code runs under deterministic replay rules. Workflow.await is durable; Thread.sleep is not appropriate inside a workflow. Blocking I/O belongs to Activities.
- Idempotency is not the same as optimistic locking: a key deduplicates a retried command; a version prevents stale concurrent writers from overwriting newer state.
- Read VERIFICATION.md for technical evidence. These notes do not mark learner mastery.

# Complete project walkthrough

This guide describes the implemented application. Read it alongside the source comments. It does not claim that the deferred syllabus features exist. Start with the structure, trace one request, then read the persistence and Temporal sections.

## 1. Objective and reading order

Understand how a request becomes a safe database change, how that change produces a durable notification, and where to investigate a failure. No new business behavior was added for this explanation pass.

Recommended reading order:
1. `PerformanceReviewApplication.java`, `pom.xml`, `application.yml` — startup and configuration.
2. `domain/Models.java` — the vocabulary and input/output shapes.
3. `api/ReviewController.java`, `security/SecurityConfig.java`, `security/AuthService.java` — HTTP and identity.
4. `domain/ReviewPolicy.java` — who may do what at each stage.
5. `domain/ReviewService.java` — transaction, goals, audit and idempotency.
6. `workflow/ReviewWorkflow.java`, `ReviewWorkflowImpl.java`, `ReviewActivities.java`, `NotificationActivities.java`, `TemporalBridge.java` — background orchestration.
7. Tests and `scripts/demo.py` — evidence and examples.

## 2. Structure: what belongs where

```text
pom.xml                              Maven dependency/build manifest
Dockerfile                           build and run one application image
compose.yml                          connect application + database + Temporal + mail catcher
.env.example                         configuration template, safe to share
.env                                 generated local credentials, private and Git-ignored
src/
  main/
    java/com/example/performancereview/
      PerformanceReviewApplication.java
      api/                           HTTP entry points and error responses
      security/                      password checking and JWT security
      domain/                        DTOs, rules, SQL and application operations
      workflow/                      Temporal integration and SMTP Activities
      config/                        infrastructure bean definitions and demo seeding
      health/                        small responsiveness endpoint
    resources/
      application.yml                Spring configuration included in the JAR
      db/migration/V1__review_schema.sql
  test/java/com/example/performancereview/
      health/                        focused web tests
      domain/                        pure rule tests
      workflow/                      Temporal test-environment tests
scripts/
  setup_env.py                       create local secrets safely
  demo.py                            real HTTP acceptance scenario
  testing/smtp_sink.py                optional local email-capture fixture
  testing/temporal_recovery.py        real Compose recovery scenario
target/                              generated classes, reports, executable JAR and ZIP
```

`src/main/java` is equivalent to the application source under a Node `src/` folder. `src/main/resources` holds files copied into the artifact instead of compiled as Java. `target/` is similar to a generated `dist/` plus test reports; do not edit it as your source of truth.

This is one application, not microservices. Package boundaries organize code inside one JVM. There is no repository interface layer in this version: `ReviewService` and `DirectoryService` execute explicit SQL through `DatabaseClient`. The system does not use JPA entities or Hibernate dirty checking. Manager and senior reviews are columns on the assessment row, not separate review entities/tables.

## 3. Startup and configuration files

### `PerformanceReviewApplication.java`

`main` calls `SpringApplication.run`. Spring creates an application context: a registry that manages configured objects called beans. The root package controls default component scanning, so our subpackages are discovered. Classes annotated `@Service`, `@Component`, `@RestController` and configuration classes participate in that setup.

A single constructor is automatically used for dependency injection; no `@Autowired` annotation is needed on it. This is why `ReviewController` receives `DirectoryService`, `ReviewService` and `AuthService` without calling `new` for them. In NestJS terms, Spring resolves providers through its container.

The embedded Netty server accepts requests after web infrastructure is configured. ApplicationRunner seeding happens during startup, and the scheduled dispatcher attempts worker startup after its initial delay. Not every bean is created in the order its file appears in the folder; dependencies determine ordering. `@DependsOn("flyway")` makes the seeder's schema requirement explicit.

### `pom.xml`

- Parent: Boot's shared dependency/plugin management.
- Coordinates: `groupId`, `artifactId`, `version` identify our artifact.
- `java.version=17`: Java release target, not a command that installs or selects a JDK.
- WebFlux starter: HTTP controllers, reactive handling, JSON support and Netty.
- R2DBC starter/driver: reactive PostgreSQL runtime access and pooling.
- JDBC driver and Flyway: startup SQL migrations only.
- Security/resource-server starters: authentication infrastructure, password encoding and JWT verification.
- Validation: record constraints such as `@NotBlank`.
- Mail: synchronous SMTP client used on Activity threads.
- Actuator: operational health endpoints.
- Springdoc: generated OpenAPI and Swagger UI.
- Temporal SDK: Client, Worker, Workflow and Activity APIs.
- Test-scoped dependencies: JUnit/WebFlux/Temporal/Reactor test facilities, not application runtime dependencies.
- Boot Maven plugin: executable JAR packaging.

Maven is comparable to npm dependency installation plus standardized build phases. `verify` includes compile/test/package phases. `spring-boot:run` is a plugin goal. The parent manages versions, but is not a full npm-style lockfile. Installing a library does not mean every feature of it is used: for example, `reactor-test` is available, but this suite does not currently contain StepVerifier tests.

### `application.yml`

`${DATABASE_PASSWORD}` requires external configuration. `${SMTP_PORT:1025}` supplies a default. YAML indentation establishes nested properties; tabs should not be used for indentation.

The R2DBC pool starts with two connections and allows up to ten. Reusing connections avoids reconnecting for each query. A transaction occupies a connection briefly; this is one reason never to hold a transaction during a human approval wait.

Mail connection/read/write timeouts bound blocking SMTP operations. `app.*` properties are consumed by our classes via `@Value`. Reminder seconds default to 86,400; Compose overrides that with 60 for demos.

Actuator health is different from `/api/health`: the latter always returns UP if its handler runs. Including `prometheus` in endpoint exposure does not install a Prometheus registry; there is no working Prometheus export deployment in this submission.

`.env` is not automatically read by `java -jar`. Compose reads it for interpolation and passes selected environment variables into containers. For local Java, export the file's values in the shell. Never paste the real secrets into notes or source comments.

### `config/DatabaseConfig.java`

`@Configuration` supplies bean definitions. `@Bean(initMethod="migrate")` builds Flyway and asks Spring to call `migrate()` during bean initialization. The SQL migration is loaded from `classpath:db/migration`.

Flyway tracks applied migrations and their checksums. Editing V1 after it has been applied can break startup. The explanation pass therefore preserves the migration byte-for-byte; schema changes should use V2, V3, and so on.

### `config/DemoBootstrap.java`

The conditional configuration exists only when bootstrap is enabled. It returns an `ApplicationRunner` lambda that seeds admin, senior, manager and employee accounts, in parent-before-child order. Fixed demo UUIDs and `ON CONFLICT DO NOTHING` preserve existing accounts on restart. Changing the environment password does not reset existing accounts. The initial demo cycle also is not refreshed each startup after it already exists.

The explicit `.block(Duration...)` calls are on the startup runner, not HTTP event loops. They make startup wait for seed writes. Do not copy this pattern into ordinary reactive controllers.

### `config/OpenApiConfig.java`

Registers an `OpenAPI` object with title/version and a bearer security scheme. This enables the Swagger Authorize input. `@SecurityRequirement` describes API security for documentation; it does not prevent unauthorized calls. `SecurityConfig` and the domain policy provide that enforcement.

## 4. Java syntax used throughout the project

| Syntax | Meaning in this project | Node/TypeScript comparison |
| --- | --- | --- |
| `public` | Accessible outside the package/class | Roughly exposed API, not the same as export |
| `private` | Implementation detail of the class | TypeScript private, with Java access enforcement |
| `final` field | Reference assigned once | Similar intention to a fixed binding; object may still be mutable |
| `static` method | Called on the class without an instance | JavaScript static method |
| `record` | Data carrier with generated constructor/accessors/value equality | Runtime DTO class, not an erased TS interface |
| `enum` | Finite named values | String union/enum idea with Java runtime identity |
| `implements` | Class must satisfy an interface contract | TypeScript implements, with runtime Java types |
| `@Override` | Compiler checks that a method implements/overrides another | No exact JavaScript equivalent |
| `var` | Compiler infers a local variable's fixed type | Type inference, not JavaScript's dynamic var |
| `Long` / `long` | Nullable wrapper / primitive integer | Number-or-null versus a required primitive concept |
| `Integer` | Nullable integer wrapper used for optional ratings | Optional numeric property |
| `UUID` | Strongly typed identifier value | UUID string with a dedicated Java type |
| `LocalDate` | Calendar date | A date-only concept, not an instant |
| `Instant` | Point on the UTC timeline | Epoch-based timestamp idea |
| `List<Goal>` | List constrained to Goal elements | `Goal[]` |
| `Map<String,Object>` | String keys, heterogeneous values | `Record<string, unknown>` approximation |
| `a -> ...` | Lambda passed as behavior | Arrow function |
| `this::withGoals` | Method reference | `a => this.withGoals(a)` approximation |
| `condition ? x : y` | Conditional expression | Ternary operator |
| `""" ... """` | Multiline text block | Template literal without automatic interpolation |
| `try(var env=...)` | Try-with-resources, automatic close | Resource cleanup using try/finally |

`import static Models.*` allows nested names such as `Assessment` instead of `Models.Assessment`. Imports do not install dependencies. Annotations can be interpreted by Spring/validation/Temporal or checked by the compiler; our code uses existing annotations, not custom annotation definitions.

Java enums can be compared with `==`. Compare UUID/String values with `.equals()`, since `==` on general objects compares references. `List.of()` and `Map.of()` create unmodifiable collections and do not accept null elements/values. Records are shallowly immutable: a record could still reference a mutable list.

## 5. HTTP, validation and identity files

### `domain/Models.java`

A final holder class groups nested records/enums; its private constructor prevents a pointless `new Models()`.

| Type | Purpose |
| --- | --- |
| Role / Status / Action | Identity category / persisted stage / requested operation |
| Employee | Safe account response with no password hash |
| EmployeeInput | Admin provisioning input including initial password |
| Login / Token | Credentials in, signed token plus expiry duration out |
| Cycle / CycleInput | Read/write shapes for cycle dates |
| Goal / GoalInput | Stored goal includes generated ID; save input contains content/progress |
| CreateAssessment | Identifies the review cycle; employee identity comes from JWT |
| Command | Action, current version and optional action-specific fields |
| Assessment | Combined main row, goals and reviewer fields |
| Audit | Actor/action/states/version/time metadata |

`@NotBlank` rejects null/empty/whitespace strings. `@NotNull` requires a value. `@Size`, `@Min`, `@Max` constrain size/range but do not by themselves make every nullable field mandatory. `@Valid` causes nested validation. The goal list rejects null entries and validates each goal.

The command uses boxed `Long version`: a missing JSON version remains null and fails validation. A primitive `long` would default to zero. Action-specific rules remain in `ReviewPolicy`: a single general command shape cannot express all conditional requirements using simple field annotations.

### `api/ReviewController.java`

1. Class-level `/api` prefixes endpoint paths.
2. `@RequestBody` converts JSON into a request record.
3. `@Valid` rejects invalid fields before calling the operation.
4. `@PathVariable UUID id` parses the URL identifier.
5. `@RequestHeader` binds the idempotency key.
6. `@AuthenticationPrincipal Jwt jwt` receives the verified token.
7. `actor(jwt)` loads current identity/role/active state from the database.
8. `admin(jwt)` restricts provisioning and directory access.
9. Services perform domain operations; returned publishers become HTTP responses.

`flatMapMany` is used when one authenticated actor leads to many results. Creation endpoints declare HTTP 201. Missing/invalid credentials are rejected earlier by the security filter. The controller does not take actor IDs or roles from untrusted JSON.

All exact routes and payloads are in [API_GUIDE.md](API_GUIDE.md). Important distinction: login and health are public; the other business operations require authentication and their additional role/resource checks.

### `security/SecurityConfig.java`

Four beans provide password encoding, JWT encoding, reactive JWT decoding, and the security filter chain. BCrypt cost 12 hashes passwords; HS256 HMAC signs/verifies JWTs using the configured secret. Signed does not mean encrypted: never put sensitive review content or passwords into token claims.

The decoder checks signature, issuer and timestamps. The filter chain allows explicit public routes, requires authentication elsewhere, and disables form/basic login and session persistence. Header-only bearer authentication is why CSRF protection is disabled here; that choice should be reconsidered for cookie-based browser authentication.

### `security/AuthService.java`

`login` checks the BCrypt byte limit, normalizes email, queries an active account, verifies the password, then creates a token with subject=employee UUID and a one-hour expiry. The output is a `Token` record.

Password verification and token creation run inside `Mono.fromCallable(...).subscribeOn(boundedElastic())`. The database query itself uses a non-blocking driver. Role claims are not trusted from JWTs; endpoints resolve the current role from PostgreSQL. There is no refresh-token flow, login throttling or full OAuth2 authorization-server implementation here.

### `api/ApiErrors.java`

The shared advice acts like an Express error middleware/Nest exception filter for controllers. Validation errors become 400, domain `ResponseStatusException` preserves its status/reason, integrity constraints become a sanitized 409, and unexpected failures become a sanitized 500 with server-side logging.

The private helper returns `ResponseEntity<Map<String,Object>>` to control both status and JSON body. Java Streams transform validation errors into a message; those streams process an in-memory collection and are not Reactor publishers. Authentication failures occur before this advice and may have a different/empty body.

### `health/HealthController.java` and `HealthResponse.java`

A small standalone example: map GET, construct a response record, return `Mono.just`, serialize JSON. It is useful for learning and basic reachability, but does not establish that dependent services are available.

## 6. Reactive programming: how to read the chains

Consider `public Mono<Assessment> get(UUID id, UUID actor, Role role)`:
- `public`: externally accessible instance method.
- `Mono<Assessment>`: a publisher for at most one Assessment, with completion/error signals.
- `get`: method name.
- Parameters: assessment ID, authenticated actor ID and role.
- The method returns a description of work; WebFlux owns the subscription that drives this request.

A Flux can emit zero or many values. Neither Mono nor Flux inherently means a new thread. Many pipelines defer work until subscription, but Java expressions passed into a publisher factory are still evaluated normally. In `Mono.just(new HealthResponse("UP"))`, the record is created before just is called.

| Operator | Meaning here |
| --- | --- |
| map | Transform a value synchronously, e.g. a goal list into a response record |
| flatMap | The next function returns another Mono, e.g. load goals after loading a row |
| flatMapMany | Turn one upstream result into a Flux, e.g. actor -> assessment list |
| concatMap | Process publishers sequentially, preserving order; used for goal inserts |
| collectList | Gather Flux elements into one list inside a Mono |
| switchIfEmpty | Choose an alternate publisher when nothing was emitted |
| defer | Construct the fallback only when it is actually subscribed |
| then | Wait for successful completion, discard the prior value, continue |
| thenReturn | After success, emit a specified value |
| thenMany | After completion, continue with a multi-value publisher |
| as(tx::transactional) | Pass the publisher into the transaction wrapper |

The crucial `defer` example is in `command`: receipt lookup may find an old successful response. We must not evaluate policy/apply code unless there is no receipt. Otherwise a repeated submission could incorrectly fail because the assessment has already moved to the next stage.

Node comparison: promise chains express dependent work; RxJS is the closer publisher/operator comparison. R2DBC is the non-blocking database driver, while BCrypt and SMTP are synchronous operations handled outside request event loops. `subscribeOn` selects where subscription/source work runs; it is not itself a subscription. [Reactor threading guidance](https://projectreactor.io/docs/core/3.8.0/reference/reactor-core-reference-guide-3.8.0.pdf).

## 7. Business rules and persistence files

### `domain/DirectoryService.java`

`employee(Row)` maps columns into a safe DTO. `get` returns one employee or 404. `list` returns at most 500 employees. `create` validates the hierarchy, hashes the password, binds a parameterized INSERT and maps the inserted row. EMPLOYEE requires an active MANAGER parent; MANAGER requires an active SENIOR_MANAGER; ADMIN/SENIOR_MANAGER do not have manager assignments in this version. `cycles` lists at most 100; `createCycle` validates date ordering and inserts.

These functions do not automatically enforce admin access on their own: the controller does that. A future GraphQL/other adapter would need equivalent authorization before calling them.

### `domain/ReviewPolicy.java`

`canView` allows participants and admin. `transition` evaluates actor assignment, version, editable stage and required content, then returns the next state without persisting it.

| Current stage | Actor | Action | Result |
| --- | --- | --- | --- |
| DRAFT / RETURNED | Employee owner | SAVE_DRAFT | Same stage |
| DRAFT / RETURNED | Employee owner | SUBMIT | MANAGER_REVIEW |
| MANAGER_REVIEW | Assigned manager | SAVE_MANAGER | Same stage |
| MANAGER_REVIEW | Assigned manager | RETURN | RETURNED |
| MANAGER_REVIEW | Assigned manager | SUBMIT_MANAGER | SENIOR_REVIEW |
| SENIOR_REVIEW | Assigned senior | SAVE_SENIOR | Same stage |
| SENIOR_REVIEW | Assigned senior | COMPLETE | COMPLETED |
| COMPLETED | Any actor | New edit/approval | Rejected |

Admin read access is not approval authority. A manager role without matching assigned manager ID is insufficient. A repeated already-successful command can return its saved receipt after completion; that is not a new edit bypassing the lock.

### `domain/ReviewService.java`: method-by-method

| Method | Responsibility and important detail |
| --- | --- |
| constructor | Receives dependencies and creates TransactionalOperator |
| instant | Converts PostgreSQL timestamp values to Instant |
| map | Maps the main row, initially with no goals |
| withGoals | Loads goals and builds a new complete record |
| load | Loads one assessment; optional FOR UPDATE; 404 if absent |
| get | Locks/loads within a short transaction and checks read permission |
| list | Filters own/assigned rows, or all for admin; latest 200; loads goals sequentially |
| create | Validates active hierarchy/cycle, inserts once per employee/cycle, writes creation audit |
| command | Locks, checks identity, handles receipt replay/conflict, applies new operation atomically |
| apply | Selects permitted field updates, replaces goals if needed, increments version, writes audit/outbox |
| private audit | Inserts audit metadata within the write transaction |
| public audit | Authorizes read, then lists ordered audit entries |
| hash | SHA-256 fingerprint of normalized command DTO JSON |

A list query loads goals per assessment: this is an intentional simple bounded N+1 implementation, not an optimized batch projection. Single-assessment reads lock while assembling goals to prevent replacement halfway through that read. List reads are not an atomic snapshot of the entire directory.

`create` uses a unique employee/cycle constraint and `ON CONFLICT DO NOTHING`. If inserted, write a creation audit; otherwise load the existing assessment. Hierarchy/cycle validation happens first, so this creation shortcut is subject to the current cycle/hierarchy checks. The command endpoint has the stronger explicit receipt-based retry semantics.

`apply` does not mutate a JPA entity. It builds SQL and publishes the operations in order. Goal replacement deletes and reinserts the full list inside the same transaction; IDs are regenerated. `bindNull` is required for nullable SQL values. Updates, audit, receipt and outbox commit together. Draft saves generate no workflow event, but do increment versions; therefore event versions can have gaps.

### Row locks, versions and idempotency: three separate protections

- **Row lock:** two commands for the same assessment execute their critical sections one after another.
- **Version:** after waiting for the lock, a stale client is rejected rather than applying an outdated decision to the new state.
- **Idempotency key:** the same logical request retried after a network failure returns its original result rather than applying twice.

Example: both clients read version 4. Client A locks, updates to 5, commits. Client B obtains the lock and sees 5; its new command carrying 4 gets 409. If B is actually a retry of A with the same actor/key/body, it sees the stored receipt and gets A's original response instead. Reusing the key with different input gets 409.

The transaction wrapper relies on reactive context to associate database work with the transaction; do not manually subscribe or launch detached work inside it.

## 8. Database migration: every table's purpose

The migration remains unchanged because it is already applied. Read its SQL beside this explanation.

| Table | Why it exists / key constraints |
| --- | --- |
| employees | Identity, password hash, role, active flag and self-referencing manager FK; unique email |
| review_cycles | Named review period; end date cannot precede start |
| assessments | Authoritative stage/content/reviewer snapshots/version; one per employee/cycle; three distinct participants |
| goals | Child content/progress; delete cascades if parent is deleted at DB level; no public delete-parent endpoint |
| audit_events | Append-only through our service code; actor/action/state/version/time, not a tamper-proof external ledger |
| command_receipts | Composite key of assessment/actor/retry key; input fingerprint plus original JSON response |
| workflow_outbox | Durable stage events; unique assessment/version; delivery flag, attempt count and last error class |
| notifications | Delivery deduplication key, recipient/subject, creation time and optional SMTP-success time |

`PRIMARY KEY` identifies rows; `FOREIGN KEY` ensures referenced rows exist; `UNIQUE` prevents duplicates; `CHECK` constrains permitted values. Database checks complement validation if another client writes directly. Optional rating CHECK constraints allow SQL NULL while rejecting out-of-range non-null numbers.

`BIGSERIAL` creates sequence-backed numeric IDs. Sequence numbers can have gaps after rollback; that is normal. `TIMESTAMPTZ` stores timestamp instants, not a user's display-zone preference. Indexes help assigned-review lists, audit lookups and pending outbox scans. The partial outbox index includes only undelivered rows.

## 9. Trace one employee submission end to end

Assume a saved draft at version 1 with a summary and goal. The employee sends:

```http
POST /api/assessments/<id>/commands
Authorization: Bearer <token>
Idempotency-Key: submit-attempt-1
Content-Type: application/json

{"action":"SUBMIT","version":1}
```

```text
Security filter verifies JWT
 -> controller validates JSON and resolves current actor from DB
 -> ReviewService.command enters transaction
 -> SELECT assessment FOR UPDATE; load goals
 -> check read permission and look for command receipt
 -> ReviewPolicy verifies owner + version 1 + editable state + saved content
 -> UPDATE status=MANAGER_REVIEW, version=2
 -> INSERT audit + outbox event
 -> load result and INSERT command receipt
 -> commit database transaction
 -> return response to employee

Separately:
Scheduled dispatcher reads committed outbox
 -> signalWithStart to review-<id>
 -> Temporal accepts the event
 -> mark outbox delivered
 -> Worker executes Workflow code
 -> Activity checks DB status and sends manager email
 -> record notification delivered_at
```

An HTTP success means the business transaction succeeded; it does not mean email has already arrived. If Temporal is unavailable, committed outbox events wait for retry. If SMTP is unavailable, the Activity retries. If the workflow falls behind human actions, obsolete stage requests are skipped using the current DB status. Returning and resubmitting use the same assessment and workflow ID.

## 10. Temporal files and concepts

### The components

The Temporal **Server** durably stores execution history and coordinates tasks. A **namespace** groups/isolates workflows. A **task queue** routes work to registered **Workers**. The Java application contains both the **Client** that sends events and the Workers that execute Workflow/Activity code; these are different responsibilities even though they share a process.

Workflow ID is our stable `review-<assessment UUID>`. Run ID is generated by Temporal for a particular execution. A workflow stub is a client proxy; an Activity stub is a Workflow-side proxy for scheduled Activity execution. Neither is a direct call to a local implementation object.

### `workflow/ReviewWorkflow.java`

The annotated interface defines `run`, signal `changed`, and query `stage`. Signals carry committed version/status changes. Queries read workflow-local progress without mutation; they do not replace the authoritative assessment GET API. There is no REST wrapper for this query in the current controller. Temporal Updates are not implemented.

### `workflow/ReviewWorkflowImpl.java`

State includes a queue of events, last processed version, status and reminder counter. The signal handler queues newer events; the main loop also checks versions to discard duplicates queued before earlier processing finished. `Workflow.await` waits until a signal arrives or a timer expires. A stage event resets reminders and invokes the stage Activity; COMPLETED returns after that Activity succeeds. A timeout invokes a reminder Activity.

The workflow starts only after the first status event, not when an employee creates a draft. Draft-only saves do not signal it. Reminder timing begins relative to processed workflow stages; it is not a wall-clock SLA calculation from the database submission timestamp.

Temporal recreates workflow state from recorded events when replay is needed, rather than saving arbitrary Java heap snapshots. Deterministic workflow decisions allow that reconstruction. Recorded Activity results are reused during replay; retrying a failed or ambiguously completed Activity is a separate operation that can repeat side effects. [Temporal workflow/replay model](https://docs.temporal.io/workflows), [Activity execution and retries](https://docs.temporal.io/activities).

### `workflow/ReviewActivities.java`

Defines the external operation contract, `notifyStage`. Its interface is registered separately from its implementation. Interfaces let the Workflow invoke a Temporal-controlled proxy while tests substitute an Activity implementation that records calls instead of sending email.

### `workflow/NotificationActivities.java`

Loads the current assessment and participant emails. Skips a stage that no longer matches. Chooses manager, employee, senior or all three according to stage. Reminder 3 onward for a manager also includes the senior.

For each recipient, it inserts a notification key, checks prior success, sends email, then records success. Blocking database waits have timeouts and run on Activity threads; synchronous mail does not execute on a Netty event loop.

The external send and DB success marker cannot commit atomically. A crash in between can produce duplicate mail on retry. This is at-least-once behavior, not an exactly-once SMTP guarantee. Messages avoid including the assessment's actual review content.

### `workflow/TemporalBridge.java`

Construction creates gRPC service stubs and a namespace-specific client. The scheduled `dispatch` method:
1. Probes connectivity before worker initialization.
2. Creates a worker factory, registers Workflow/Activity implementations and starts polling.
3. Discards a partially initialized factory if startup fails, allowing the next attempt to build a fresh one.
4. Reads at most 50 pending outbox rows in ID order.
5. Calls `signalWithStart` using the stable workflow ID.
6. Marks delivery only after Temporal accepts the event.
7. On failure, records the attempt/error and stops that batch to preserve ordering.

`@Scheduled(fixedDelay=2000)` waits two seconds after one call finishes. This polling schedule is not durable; the durable work is in PostgreSQL outbox rows. `synchronized` serializes access to this object in one JVM; it is not a multi-instance distributed lock. The deployment is deliberately one dispatcher.

`@PreDestroy` closes workers/client resources when Spring shuts down. A retry after the final workflow already completed is accepted only for a completion event with a confirmed completed execution.

## 11. Docker and scripts, file by file

| File | Explanation |
| --- | --- |
| Dockerfile | Multi-stage build: Maven/JDK compiles and tests; JRE stage runs the JAR as non-root. Healthcheck calls Actuator. EXPOSE documents a port; Compose publishes it. |
| compose.yml | Starts PostgreSQL, Temporal, Mailpit and app. Service names are internal DNS names. A one-shot volume init changes Temporal directory ownership, then exits successfully. Health dependencies order initial startup. |
| .env.example | Shareable template only. The actual .env contains generated local secrets. |
| .gitignore | Excludes generated output, secrets, logs and Python bytecode from source control. |
| .dockerignore | Excludes unneeded/private files from the Docker build context; separate responsibility from Git ignore. |
| scripts/setup_env.py | Creates random secrets with owner-only file permissions and exclusive creation; refuses to overwrite an existing file. |
| scripts/demo.py | Uses real HTTP requests and distinct role tokens; assertions include successful and rejected operations, duplicate keys, concurrent writes and audit completeness. It creates a new cycle each run. |
| scripts/testing/temporal_recovery.py | Temporarily stops Temporal, starts app without it, runs the demo, verifies pending events, restarts Temporal and verifies eventual mail. This changes running services and creates data. |
| scripts/testing/smtp_sink.py | Local minimal SMTP capture for environments without Mailpit; does not relay externally. Not used in the normal Compose stack. |

Inside the app container, `localhost` is the app itself. Use `postgres:5432`, `temporal:7233` and `mailpit:1025`. From your Mac use published localhost ports. The database host port is 55432 in this workspace because your existing PostgreSQL uses 5432. Named volumes preserve database/history across container recreation. `docker compose down -v` deletes volumes; ordinary `down` does not.

Compose's Temporal development server persists its workflow history in SQLite. That does not replace PostgreSQL as the application's business database; these stores serve separate purposes. Mailpit's HTTP UI is on 8025 and SMTP listener on 1025.

## 12. Tests: what each file proves

- `HealthControllerTest`: web slice checks GET/JSON and POST rejection with the security configuration. It does not start the full app or query PostgreSQL.
- `ReviewPolicyTest`: seven pure JUnit tests cover rules using fixtures. UUIDs/Instant.now are fine in these unit-test fixtures; they are not workflow code.
- `ReviewWorkflowTest`: uses the official in-process Temporal service, fake Activities, duplicate signals, an intentional first-attempt failure, and virtual-time reminders. `try` with a resource closes the test environment. `AtomicInteger`/`CopyOnWriteArrayList` safely collect observations across test/Activity threads.
- `scripts/demo.py`: real server + database integration; the printed HTTP count excludes some additional assertions, such as the two concurrent writer outcomes.
- `scripts/testing/temporal_recovery.py`: external-process recovery evidence, complementing the in-process workflow tests.

JUnit asserts behavior, Mockito would provide mock objects, StepVerifier would assert publisher signals, and WebTestClient tests HTTP semantics. The current tests use JUnit/WebTestClient and handwritten Activity implementations; do not claim Mockito or StepVerifier exercises just because related dependencies are available.

## 13. Run, inspect and debug

With Java 17 selected:
```sh
mvn -B -ntp verify
```
This compiles and runs existing tests. It does not start the full database-backed app. To start the configured stack:
```sh
docker compose up --build -d
docker compose ps
curl -i http://localhost:8080/api/health
curl -i http://localhost:8080/actuator/health
```
Read logs without exposing `.env`:
```sh
docker compose logs --tail=100 app
docker compose logs --tail=100 temporal
```
Run the full demonstration deliberately, knowing it creates demo data:
```sh
set -a
. ./.env
set +a
DEMO_STAGE_DELAY=3 python3 scripts/demo.py
```

| Symptom | First files/evidence to inspect |
| --- | --- |
| App fails at startup | application.yml, required env values, DatabaseConfig, Flyway message |
| Login 401 | AuthService, account active flag, correct seeded password |
| Protected request 401 | SecurityConfig, token expiry/issuer/signature and Bearer header |
| Review operation 403 | ReviewController actor resolution, ReviewPolicy assigned IDs |
| Command 409 | Current version/status, idempotency key reuse, database constraint |
| Invalid JSON/400 | Models annotations and action-specific policy |
| Goals not updating | SAVE_DRAFT payload and ReviewService goal replacement |
| State changed but no mail | workflow_outbox delivery flag, Temporal worker/task queue, Activity retries |
| Outbox delivered but no mail | Temporal history and notifications table; delivered only means accepted by Temporal |
| Old-stage email absent | NotificationActivities may correctly skip an obsolete stage |
| Docker database port conflict | POSTGRES_HOST_PORT mapping, not internal postgres:5432 URL |
| Temporal init exited | Exit 0 is expected; inspect the actual temporal service separately |

Use breakpoints in controller methods for request binding, ReviewPolicy for rules, `apply` for SQL preparation, dispatch for event transport and Activity implementation for delivery. Avoid pausing an Activity longer than its timeout and interpreting the resulting retry as an unexplained duplicate.

## 14. Common Node-to-Java mistakes

1. Treating Java imports as dependency installation or module execution.
2. Returning `Mono<Mono<T>>` by using map when the callback returns a publisher.
3. Calling subscribe inside a service, which detaches work/error handling/transaction context.
4. Wrapping blocking work in Mono.just and assuming it moved threads.
5. Assuming @Service means asynchronous or transactional automatically.
6. Assuming a record's list contents are immutable because its reference is final.
7. Treating Java Streams as asynchronous Reactor streams.
8. Trusting client-supplied role/employee ID instead of authenticated identity and resource assignment.
9. Treating an HTTP 200 as proof that background email has already been sent.
10. Treating Workflow replay and Activity retry as the same thing.
11. Editing an applied Flyway migration for comments or schema tweaks.
12. Rebuilding the same JAR file a local process is still reading; run a copy or stop it first.

## 15. Interview questions and self-check

1. **Why can a command succeed when Temporal is unavailable?** The state, audit, receipt and outbox commit atomically; dispatch retries independently.
2. **Why do we need a version if SELECT FOR UPDATE already locks the row?** The lock serializes writers; the version rejects an outdated client decision after it obtains the lock.
3. **Why are Activity side effects idempotent even though replay uses recorded results?** Activity retries or a crash before completion is recorded can repeat the side effect; replay alone is not the only execution path.

Practice before marking independent mastery: trace SUBMIT from controller to email without reading this guide; explain exactly why an identical retry returns its original response; identify which thread runs BCrypt and SMTP; predict which transaction changes roll back if goal insertion fails; show where a different manager is rejected.

## 16. Documentation map and progress

- README.md: overview, setup, links and deployment boundary.
- API_GUIDE.md: route contracts, payloads, state rules and error codes.
- DEMO_GUIDE.md: presentation sequence and recovery demonstrations.
- ARCHITECTURE.md: design decisions, state diagrams, boundaries and delivery semantics.
- JAVA_NOTES.md: this code-reading guide and Java syntax notes.
- NODE_TO_JAVA.md: concise translation of familiar Node/Nest ideas.
- INTERVIEW_NOTES.md: short explanations to practice aloud.
- LEARNING_TRACKER.md: evidence per requirement; implementation does not imply learner mastery.
- PROJECT_ROADMAP.md: original curriculum and remaining teaching sequence.
- VERIFICATION.md: what was actually run and its limits.
- AGENTS.md: instructions future coding sessions should preserve.

This pass adds explanations; it does not add GraphQL, microservices, JPA, Redis, Kafka, Vault or the other deferred technologies. Existing tests can verify that comments did not break compilation; they cannot prove you understand the code. Next suggested lesson: personally trace `ReviewController.command -> ReviewService.command -> ReviewPolicy.transition` using one saved draft.
