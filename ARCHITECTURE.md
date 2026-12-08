# Architecture

## Submission scope and decisions
User authorized accelerated completion on 2026-12-06, superseding the one-step-per-turn teaching cadence for this delivery. Keep a single application, Java 17, Maven and Spring Boot 4.0.10. API/controller, domain services, persistence, security and workflow code are separated by package, not network boundaries.

## Request/transaction flow
```mermaid
flowchart LR
  Client --> JWT[JWT verification]
  JWT --> API[REST controller]
  API --> Policy[Role / assignment / state / version]
  Policy --> DB[(PostgreSQL via R2DBC)]
  DB --> Audit[Audit + idempotency receipt + outbox]
  Audit --> Dispatch[Scheduled outbox dispatcher]
  Dispatch --> Temporal[Temporal workflow]
  Temporal --> Activity[Notification Activity]
  Activity --> SMTP[SMTP / Mailpit]
```

## State machine
```mermaid
stateDiagram-v2
  [*] --> DRAFT
  DRAFT --> MANAGER_REVIEW: Employee submits
  MANAGER_REVIEW --> RETURNED: Manager returns
  RETURNED --> MANAGER_REVIEW: Employee resubmits
  MANAGER_REVIEW --> SENIOR_REVIEW: Manager submits
  SENIOR_REVIEW --> COMPLETED: Senior completes
  COMPLETED --> [*]
```

## Persistence and concurrency
DatabaseClient issues parameterized SQL over a pooled R2DBC connection. TransactionalOperator provides one transaction for assessment/goals, audit, command receipt and outbox changes. A row lock serializes commands per assessment; a version comparison and conditional update reject stale clients. Network calls to Temporal/SMTP do not occur in this transaction. Unique employee/cycle and receipt keys enforce creation/command idempotency.

The command receipt stores a hash of the command and its exact response snapshot. A retry returns that snapshot, not whatever state happens to be current later. The active actor is resolved from PostgreSQL for every authorized operation, so roles are not trusted solely from a stale JWT.

Flyway uses JDBC during application startup. BCrypt runs on boundedElastic for request operations. Demo bootstrap blocks only the startup runner. Temporal Activities use blocking SMTP and bounded database waits on Activity worker threads; the outbox's synchronous client runs on Spring's scheduler. No manual subscribe or blocking calls exist in reactive controllers/services.

## Temporal
- One workflow per assessment: ID `review-<UUID>`; namespace default; task queue `performance-review`.
- Outbox rows are ordered, retried after connection failures, and marked delivered only after signalWithStart is accepted.
- Signals carry monotonic assessment versions and stages; duplicates/old versions are ignored.
- Workflow code uses deterministic state, Workflow.await timers and Activity calls; it performs no database/network operations directly.
- Activities fetch authoritative state, skip obsolete stage requests, and retry SMTP failures. Query `stage` exposes orchestration progress.
- Completion closes the workflow; retries after a completed execution are acknowledged only for the completion outbox event and verified completed workflow status.
- Reminder cadence defaults to 24 hours, 60 seconds in Compose. Third and later manager reminders include the senior manager.
- Activity start-to-close timeout 60 seconds; retry backoff 2 seconds up to 5 minutes; schedule-to-close timeout seven days. An outage beyond seven days requires operational workflow recovery (inspect/reset in Temporal UI); this is not silently treated as delivered email.

## Delivery semantics and limitations
SQL writes are atomic. Database-to-Temporal is at-least-once with signal deduplication. SMTP is at-least-once: notification records prevent ordinary repeat delivery, but a crash after SMTP accepts a message and before its success record commits can duplicate email. Exactly-once external email delivery is not claimed.

The deployment runs one application/outbox dispatcher. Horizontal scaling requires an outbox leasing/claiming strategy, worker concurrency review and operational tests. Workflows have no Continue-As-New/version migration implementation yet; add those before extremely long/repeated review lifetimes or incompatible workflow changes. No database transaction waits for human approval.

Cycle boundaries gate draft creation, not final completion. Hierarchy assignments are snapshotted when creating the assessment. Review drafts are visible to all participants. Lists have documented maximum sizes; future pagination is needed for large directories.

## Security / operations
Stateless JWT HMAC verification and issuer/expiry validation; local login uses BCrypt. JWT signing secret, database credentials, SMTP credentials and bootstrap password come from environment. Demo credentials are generated locally, never stored in source. Admin provisions accounts and cycles but cannot approve another person's assessment. CSRF is disabled for header-only bearer-token APIs; no cookie/session login is enabled.

Before public deployment: HTTPS, enterprise identity integration or hardened authentication/rate limits, password reset/revocation policy, external secret management, backup/restore verification, production Temporal, SMTP TLS, metrics/alerts, retention policies, pagination and load/security testing. Swagger and demo bootstrap should be disabled or restricted. Compose is local-only and binds published ports to 127.0.0.1.

## Compatibility references
- Boot: https://docs.spring.io/spring-boot/4.0/system-requirements.html
- Springdoc 3.0.x / Boot 4.0.x: https://springdoc.org/ (using 3.0.3; compiled and /v3/api-docs verified)
- Temporal Java SDK 1.31.0: https://github.com/temporalio/sdk-java (compiled and tested)
- Temporal CLI development server: https://github.com/temporalio/cli (local CLI 1.10.1, server 1.32.2 verified)
- Spring Cloud deferred: https://spring.io/projects/spring-cloud/

## Docker startup corrections
The host already had PostgreSQL on 5432, so the database host mapping is configurable with POSTGRES_HOST_PORT; this workspace uses 55432. Internal application traffic remains postgres:5432. A one-shot root init container assigns /data to Temporal UID 1000, then the Temporal service runs as non-root. The application depends on Temporal's cluster-health check. Worker initialization also probes the service and discards a partially started WorkerFactory after failure, allowing retries to create a fresh factory.
