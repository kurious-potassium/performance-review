# Shareable Postman API demo

## Files

- `performance-review.postman_collection.json`: Postman Collection v2.1, 43 ordered requests, 61 assertions.
- `local.postman_environment.json`: environment template with blank passwords and tokens.

## Import and run

1. Start the backend using the repository README. Demo seeding must be enabled; the five demo accounts must exist.
2. In Postman, import both JSON files and select **Performance Review - Local (shareable template)** as the environment.
3. Set `baseUrl` to `http://localhost:8080` (no trailing slash), or your backend address.
4. Set `bootstrapPassword` locally to the password used when the demo accounts were originally seeded. Your local `.env` has `BOOTSTRAP_PASSWORD`. Do not publish or share this value. Changing `.env` does not reset existing account passwords.
5. Open Collection Runner, select all requests, run once in their existing order. For a visible notification demo, use a 3000 ms delay between requests. Tokens, user IDs, cycle ID, assessment ID and version are captured automatically.
6. All assertions should pass, including requests deliberately expecting 400, 401, 403 or 409. These responses demonstrate validation, permissions, locking and stale-version protection.

Each full run creates a new demo employee, review cycle and assessment. It does not delete data. Rerun the whole collection for a fresh scenario; arbitrary individual requests depend on earlier captured values and the current assessment stage. Tokens expire after one hour; rerun login requests when needed.

Flow: login → create cycle → create assessment → save draft/goals → submit → manager return → employee correction/resubmission → manager submission → senior completion → audit checks.

All implemented REST business endpoints and all seven command actions are included. There are no separate goal endpoints: SAVE_DRAFT replaces the entire goals list. Temporal notifications execute asynchronously; inspect Mailpit at http://localhost:8025 and Temporal UI at http://localhost:8233. HTTP assertions do not verify email delivery or every possible validation case.

## How the scripts work

Pre-request scripts prepare dates and fresh idempotency keys. Post-response scripts assert HTTP results and save returned values into the environment. These are JavaScript scripts, similar to assertions in a Node API test. `{{assessmentVersion}}` is inserted as a JSON number. The identical-retry request preserves both the original body and key; a new key with the old version demonstrates a 409 conflict.

## Share safely

Share the original JSON templates and this guide, or `performance-review-postman.zip`. They contain no credentials. After running, your active environment contains live tokens, passwords and response data. Do not export and share that populated environment. Provide access credentials separately using your normal secure channel.

## Verification

On 2026-12-08, all 43 requests and 61 assertions passed against the local running backend. A temporary Node compatibility runner executed the collection's pre-request and post-response scripts, resolved variables and made real HTTP requests. This was not a Newman run or a Postman UI import test. The first verification attempt stopped at a cross-context object-comparison issue in the temporary runner; after correcting the runner, the complete scenario passed. No application code changed.
