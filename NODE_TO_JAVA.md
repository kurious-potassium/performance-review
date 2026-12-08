# Node.js to Java

| Node.js concept | Java/Spring comparison |
| --- | --- |
| Node runtime | JVM executes compiled Java bytecode |
| TypeScript compiler plus tooling | JDK includes javac and runtime tools; not an exact equivalence |
| package.json dependencies and scripts | pom.xml dependencies and Maven lifecycle/plugins |
| npm registry | Maven Central |
| node_modules | Shared Maven cache, normally ~/.m2/repository |
| npm lockfile | No direct equivalent here; Boot parent manages versions, but a POM is not a complete dependency lockfile |
| NestFactory.create(AppModule) | SpringApplication.run(Application.class, args) |
| Nest application container | Spring application context containing managed beans |
| app.listen(...) | Embedded server is started by Boot auto-configuration |
| JS import | Java import resolves type names; dependency installation belongs to Maven |

Java compilation checks static types before startup. A starter is a coordinated dependency bundle, not generated application code. Step 2 introduces Mono.just; Flux and reactive composition remain pending.

## Step 2: health endpoint
Express equivalent:
```javascript
app.get('/api/health', (req, res) => res.json({ status: 'UP' }));
```
In Java, HealthResponse is a concrete runtime data type, unlike a TypeScript interface erased at runtime. Spring converts its instance to JSON. NestJS `@Controller` / `@Get` are close routing comparisons.

RxJS `of({ status: 'UP' })` is a closer analogy for Mono.just than a Promise. Mono allows zero or one value and Spring subscribes to it. Returning Mono does not itself start a background task. A Promise usually represents already-started work; reactive work can be deferred, although Mono.just captures an already-evaluated value.

JUnit `@Test` corresponds roughly to Jest `test(...)`; WebTestClient HTTP assertions resemble Supertest. @WebFluxTest supplies a focused framework test context, with no real socket.

## Submitted backend comparisons
| Node/Nest concept | Implementation here |
| --- | --- |
| Nest injectable service | @Service with explicit constructor injection |
| class-validator DTOs | Jakarta @Valid and constraints on record components |
| Prisma transaction | R2DBC TransactionalOperator around the complete reactive operation |
| SQL parameterized query | DatabaseClient.sql(...).bind(...) |
| Auth guard and ownership service | Spring Security JWT filter plus database actor/resource checks |
| bcrypt worker/offloading | PasswordEncoder work on boundedElastic |
| Bull/BullMQ job | Temporal is a durable workflow with replay, signals and timers rather than only a queued function |
| Jest + Supertest | JUnit + WebTestClient and executable Python HTTP acceptance checks |

The SQL transaction ends before any Temporal client call. This is the same outbox principle you would use with PostgreSQL in a Node service. The Temporal Java SDK uses annotated interfaces and deterministic workflow classes; external mail/database work is in Activity implementations.
