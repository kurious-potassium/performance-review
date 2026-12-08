# Performance Review Management System

Java 17 / Spring Boot 4.0.10 backend for employee self-assessment, reporting-manager review, return/resubmission and senior-manager completion. The user requested an accelerated submission on 2026-12-06; the original step-by-step learning roadmap remains in PROJECT_ROADMAP.md.

## Implemented
- JWT login, BCrypt passwords, active-account checks and role/resource authorization.
- Admin-created employees with employee → manager → senior hierarchy; review cycles.
- Self-assessment drafts with editable goals (title, description, progress).
- Submission locks; manager draft feedback/ratings, return for corrections, resubmission, manager lock, senior draft/final review and final lock.
- PostgreSQL via reactive R2DBC with pooling; Flyway SQL migration at startup.
- Transactional audit history, optimistic versions, row locks, idempotent command receipts.
- Durable outbox → Temporal workflow; signals, query, Activities, retries, timers, reminders and manager escalation after three reminders.
- SMTP notifications; local Mailpit inbox. Completion mail goes to all three participants.
- OpenAPI/Swagger, validation, sanitized API errors, Actuator, structured log fields.
- Automated web/state-machine/Temporal tests and a repeatable real-HTTP integration script.

## Fastest demo: Docker Compose
Requires a running Docker Engine with Compose, internet for images/build dependencies, and Python 3 for setup/demo scripts.

```sh
python3 scripts/setup_env.py
docker compose up --build -d
docker compose logs -f app
```
Wait for the application startup message. Initial image downloads/build can take several minutes.

- Swagger: http://localhost:8080/swagger-ui.html
- OpenAPI JSON: http://localhost:8080/v3/api-docs
- Basic responsiveness: http://localhost:8080/api/health
- Infrastructure health: http://localhost:8080/actuator/health
- Temporal UI: http://localhost:8233
- Mailpit captured emails: http://localhost:8025

Compose provisions demo accounts only. Passwords are generated in your ignored `.env` file; never commit it.

| Email | Role |
| --- | --- |
| admin@example.test | ADMIN |
| senior@example.test | SENIOR_MANAGER |
| manager@example.test | MANAGER |
| employee@example.test | EMPLOYEE |
| other@example.test | EMPLOYEE (negative authorization test) |

All seeded accounts use `BOOTSTRAP_PASSWORD` from `.env`. Existing accounts are not overwritten by seeding. Changing the environment password does not change already-created accounts.

Run the repeatable demonstration (creates a new cycle each run):

```sh
set -a
. ./.env
set +a
DEMO_STAGE_DELAY=3 python3 scripts/demo.py
```
`DEMO_STAGE_DELAY=3` leaves time for stage emails to appear before the next transition. For a reminder demonstration, submit and leave the assessment in MANAGER_REVIEW for at least 60 seconds. The third reminder also includes the senior manager. In ordinary configuration reminders default to 24 hours; Compose shortens this to 60 seconds for demonstrations.

Stop while preserving data:
```sh
docker compose down
```
Do not add `-v` unless you intentionally want to delete the persisted demo data.

## Run Java locally with container infrastructure

```sh
python3 scripts/setup_env.py  # only if .env does not already exist
set -a
. ./.env
set +a
docker compose up -d postgres temporal mailpit
export JAVA_HOME=$(/usr/libexec/java_home -v 17)  # macOS; choose JDK 17 appropriately elsewhere
export PATH="$JAVA_HOME/bin:$PATH"
export BOOTSTRAP_ENABLED=true
mvn -B -ntp verify
java -jar target/performance-review-0.0.1-SNAPSHOT.jar
```
All three dependencies use localhost defaults in this mode. If `.env` sets `POSTGRES_HOST_PORT` to a different port, also set the local Java connection URLs before starting:
```sh
export DATABASE_R2DBC_URL="r2dbc:postgresql://localhost:${POSTGRES_HOST_PORT:-5432}/performance_review"
export DATABASE_JDBC_URL="jdbc:postgresql://localhost:${POSTGRES_HOST_PORT:-5432}/performance_review"
```
The containerized application always uses the internal database port 5432. For a backend-only check without Temporal, set `TEMPORAL_ENABLED=false`; transitions still commit outbox events, but notifications/reminders wait until a worker is enabled. This is a diagnostic mode, not the full demo.

For an existing PostgreSQL instance, set `DATABASE_R2DBC_URL`, `DATABASE_JDBC_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`. JDBC is used only by startup migrations; request persistence is R2DBC. No JPA/JDBC work runs on WebFlux request threads.

## Login and Swagger
POST `/api/auth/login` with `{"email":"employee@example.test","password":"<BOOTSTRAP_PASSWORD>"}`. Copy `accessToken` into Swagger's **Authorize** dialog (the token alone), or send `Authorization: Bearer <token>` with curl. Tokens expire after one hour.

See **DEMO_GUIDE.md** for a presentation sequence and **API_GUIDE.md** for every operation and payload. Login is local credential authentication issuing JWTs; this application is an OAuth2 resource server, not a full OAuth2 authorization server or corporate SSO implementation.

## Build and tests

```sh
mvn -B -ntp verify
mvn -B -ntp -Dtest=ReviewPolicyTest,ReviewWorkflowTest,HealthControllerTest test
```
Stop a locally running application before rebuilding its JAR, or run it from a separate copied artifact. Replacing a JAR while it is running can break lazy class loading.

The unit/web/Temporal test suite does not require PostgreSQL, Docker or an external Temporal server. `scripts/demo.py` tests an actual running application backed by PostgreSQL. Temporal workflow tests use the official in-process test service and virtual time.

See **VERIFICATION.md** for exact executed results and limits. The full Docker image build and Compose stack were subsequently started successfully. The local PostgreSQL port was occupied, so this workspace uses POSTGRES_HOST_PORT=55432 in .env. A one-shot initialization container assigns the Temporal volume to UID 1000; Temporal itself runs as its non-root user.

## Understand the code

Read [the complete file-by-file walkthrough](JAVA_NOTES.md#complete-project-walkthrough). Java classes, tests, configuration and scripts now include inline explanations. The already-applied migration is explained in the guide without modifying its Flyway checksum.

## Source map
- `domain/Models.java`: request/response records and enums.
- `domain/ReviewPolicy.java`: pure permission/state-transition rules.
- `domain/ReviewService.java`: reactive persistence, transactions, goals, audit and idempotency.
- `domain/DirectoryService.java`: hierarchy, accounts and cycles.
- `api/`: REST endpoints, validation and errors.
- `security/`: JWT verification/issuance and password hashing.
- `workflow/`: Temporal workflow, Activities and outbox dispatcher.
- `config/`: migrations, opt-in demo seeding and OpenAPI.
- `src/main/resources/db/migration/`: schema.
- `scripts/demo.py`: executable acceptance scenario.

## Deployment boundary
This is a submission-ready backend demonstration, not a claim of a production security/compliance review. Compose uses Temporal's persistent development server and a local mail catcher. Use a managed/production Temporal service, real SMTP with TLS, HTTPS, an external identity provider or hardened authentication, backups, secret management, rate limiting and deployment monitoring for production. Run one application/dispatcher instance with this configuration. See ARCHITECTURE.md for delivery semantics and scaling limitations.

The original technology syllabus is broader than this application. GraphQL, JPA lessons, microservices/Eureka/Gateway, Redis, Kafka, Vault, Config, MapStruct/Lombok and several advanced Temporal topics remain explicitly tracked rather than being represented as completed.

## Postman collection

Import the [API collection](postman/performance-review.postman_collection.json) and [environment template](postman/local.postman_environment.json). Follow the [Postman guide](postman/README.md) to run 43 ordered requests covering the full review flow. The shared templates contain no credentials.
