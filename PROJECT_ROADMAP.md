# Project roadmap

## Accelerated submission checkpoint — 2026-12-06
User requested the complete backend for a next-day submission. Implemented the core review system in one application: PostgreSQL/R2DBC/Flyway, JWT/security, full review transitions/goals, audit/versioning/idempotency, Temporal outbox/notifications/reminders, Swagger, Docker setup and acceptance scripts. See VERIFICATION.md for evidence. The remaining original technology curriculum below is retained; it has not all been completed. Future teaching should review the submitted code incrementally, beginning with constructor injection and transaction flow rather than rebuilding it.

Each numbered item is a small step; split further whenever a new concept would overload one lesson. Only execute the current step, then wait for **Next**. Testing accompanies features rather than waiting until Phase 9.

## Phase 1 — foundations
1. Environment inspection, Java 17, Maven, minimal Boot application and startup verification — verified.
2. Health-check REST API: record response, RestController, Mono and HTTP smoke/web-layer tests — verified; waiting for Next.
3. Constructor dependency injection with a small service — next.
4. Classes, constructors, interfaces, enums and collections through small project examples.

## Phase 2 — domain and PostgreSQL
1. Review workflow and legal transitions.
2. Employee, hierarchy and cycle schema design.
3. Assessment, goal, review and audit schema design.
4. PostgreSQL Compose setup.
5. Initial migrations.
6. Isolated JPA lesson and blocking pool.
7. R2DBC configuration and reactive pooling.
8. First reactive persistence operation; compare JPA/R2DBC.

## Phase 3 — reactive REST
1. Employee operations.
2. Review cycles.
3. Self-assessment drafts.
4. Goal operations.
5. Employee submission and locking.
6. Manager return and resubmission.
7. Manager review submission.
8. Senior review and completion.
9. Validation and global errors (introduce with first inputs).
10. Transactions, optimistic locking, idempotency and audit (introduce before concurrent transitions).
11. DTO mapping with MapStruct and selective Lombok.
12. OpenAPI; reactive operators taught at first use.

## Phase 4 — security
1. OAuth2/JWT concepts and resource-server setup.
2. Role permissions.
3. Ownership and assigned-reviewer permissions on every transition.
4. Security integration tests. Earlier APIs are local learning scaffolding until secured.

## Phase 5 — Temporal
1. Local Server, namespace and UI.
2. Client, worker and first deterministic workflow.
3. Activities, timeouts, retries and heartbeats.
4. Workflow tests and replay.
5. Submission coordination with transactional outbox before reliability claims.
6. Manager notification.
7. Signals, returns and resubmission.
8. Manager and senior completion.
9. Durable reminders and escalation.
10. Queries and Updates.
11. Idempotency and recovery testing.
12. Versioning and Continue-As-New.

## Phase 6 — GraphQL
1. Schema and queries.
2. Mutations reusing application services.
3. Nested resolvers and DataLoader.
4. Reactive GraphQL client.
5. GraphQL integration tests and authorization parity.

## Phase 7 — microservices
1. Justify boundaries and obtain approval for architectural change.
2. Maven modules.
3. Extract the first justified service.
4. WebClient, Reactor Netty and timeout configuration.
5. Eureka and LoadBalancer.
6. Gateway routing.
7. Service authentication.
8. Resilience4j and distributed consistency.
9. Evaluate further employee/review/worker/notification separation individually.

## Phase 8 — advanced backend
1. Redis reactive caching.
2. Invalidation.
3. @Scheduled and cron (not durable human approval timers).
4. Event messaging: choose Kafka or RabbitMQ only with a concrete need, otherwise isolate.
5. Outbox consumers and idempotency.
6. Spring Cloud Config.
7. Vault and environment secrets.
8. Tracing, Actuator and Micrometer.

## Phase 9 — readiness
1. Review JUnit/Mockito and reactive test coverage.
2. PostgreSQL Testcontainers integration.
3. Temporal failure recovery tests.
4. Cross-service integration.
5. Performance tests.
6. Logging and operational checks.
7. Container images and complete Compose environment.
8. Production configuration and recovery runbook.

## Coverage policy
LEARNING_TRACKER.md inventories manager requirements. Advanced Java concepts are taught when needed; isolated examples cover concepts that do not justify production complexity. Java 25 stays outside Java 17 sources. The separate 958-topic inventory awaits its source file.

## Guided review of the submitted application
The user requested a full file-wise explanation. JAVA_NOTES.md now contains the reading order and complete walkthrough; inline comments explain the implementation in place. Future teaching should follow that reading order, starting with the controller/service/policy command flow, and ask the learner to explain behavior before advancing mastery states.
