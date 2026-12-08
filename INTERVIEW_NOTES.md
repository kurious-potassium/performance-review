# Interview notes

## Step 1
1. What is the difference between JDK, JRE and JVM?
   The JDK supplies development tools and runtime components; the JRE is the runtime environment; the JVM executes bytecode.
2. What does Spring Boot auto-configuration do?
   It conditionally configures Spring components based on dependencies, properties and existing beans. It does not generate your business logic.
3. What is the difference between Maven dependency management and dependencies?
   Dependency management supplies versions/defaults; dependencies actually add libraries to a project.

Answers are reference material, not evidence of independent mastery.

## Step 2
1. Why use a record for a response DTO?
   It expresses a data carrier and generates a constructor, accessors and value-based equality. Its component references are final, but it is not automatically deeply immutable.
2. Does returning Mono make blocking code non-blocking?
   No. Mono is a publisher contract; blocking work still blocks its executing thread unless deliberately integrated appropriately.
3. What does a WebFlux slice test verify?
   Selected web components, routing and serialization with WebTestClient. It does not start a real network server or load all application services.

## Submission discussion questions
1. Why both row locks and versions? A row lock serializes updates at the database; the version rejects a stale client rather than silently applying an old decision after waiting for the lock.
2. How is database-to-Temporal delivery reliable? Assessment, audit and outbox commit together. A separate dispatcher retries outbox events; workflow versions deduplicate repeated signals.
3. Can SMTP be exactly-once? Not with this ordinary SMTP integration. A send-success/database-commit crash window can cause a duplicate; we document at-least-once delivery and use notification keys for normal deduplication.
4. Why not keep a transaction open during approvals? Human delays would hold connections/locks and make failure recovery unsafe. Durable workflow state and short transactions replace that approach.
5. Is this an OAuth2 authorization server? No. It issues local JWTs and configures resource-server token validation. Corporate SSO/OIDC integration remains separate work.
