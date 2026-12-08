# Submission demonstration

## Before presenting
1. Start Docker Desktop/Engine.
2. `python3 scripts/setup_env.py` (once).
3. `docker compose up --build -d`.
4. Open Swagger at http://localhost:8080/swagger-ui.html, Mailpit at http://localhost:8025 and Temporal UI at http://localhost:8233.
5. Export `.env` variables and run `DEMO_STAGE_DELAY=3 python3 scripts/demo.py`. This is repeatable and prints the created assessment ID.

## Five-minute explanation
“This is a Java 17 reactive Spring Boot backend. PostgreSQL owns the business state. Every change checks the assigned actor and current version. State changes, audit history and outbox messages commit together. Temporal receives those events and durably handles stage notifications and reminders. No transaction stays open while waiting for a person.”

## Live sequence
1. Log in as employee; create a draft and save goals.
2. Submit. Show status MANAGER_REVIEW, the manager notification, and Temporal workflow `review-<assessmentId>`.
3. Attempt employee edit: show 409 (locked).
4. Log in as manager; return with feedback. Show RETURNED and employee notification.
5. Employee edits and resubmits.
6. Manager submits feedback/rating. Show SENIOR_REVIEW and senior notification.
7. Senior completes. Show COMPLETED and three completion messages.
8. Read `/api/assessments/{id}/audit` and show ordered versions.
9. Explain that the demo script also checks a different employee gets 403, retries do not duplicate writes, and concurrent writers cannot overwrite one another.

Use the generated token in Swagger Authorize each time you change role. The Python script runs the same flow automatically and checks expected HTTP status codes.

## Durable reminder/recovery demonstration
Leave an assessment in MANAGER_REVIEW for 60 seconds in Compose; a reminder appears in Mailpit. After three reminders the senior manager is included. Stop the application and restart it: PostgreSQL/Temporal volumes preserve state and pending workflow timers. Do not delete volumes.

Stop Temporal temporarily, submit a review, and inspect the outbox: the HTTP command still commits. Restart Temporal; the dispatcher retries pending events. Obsolete approval emails are skipped if the assessment has already advanced. Completion notifications are still delivered. SMTP delivery is at-least-once; a crash after sending but before recording success can produce a duplicate email.

## Honest scope statement
The end-to-end review system is implemented and verified locally. It is a single-service submission with durable workflows, not the entire original 958-topic curriculum. We deliberately defer distributed services, GraphQL and unrelated infrastructure. The supplied Compose stack is for demonstration, with a Temporal development server and a mail catcher, not production hosting.

## Useful commands
```sh
mvn -B -ntp verify
docker compose logs --tail=100 app
docker compose exec postgres psql -U review -d performance_review -c "SELECT status,delivered,attempts,last_error FROM workflow_outbox ORDER BY id DESC LIMIT 10;"
docker compose exec postgres psql -U review -d performance_review -c "SELECT recipient,subject,delivered_at FROM notifications ORDER BY created_at DESC LIMIT 10;"
```

If login fails after changing `.env`, remember seeding preserves existing account passwords. Use the original bootstrap password; environment changes are not a password-reset feature. If port 8080 is occupied, change the published app port and set `API_URL` for the demo script.
