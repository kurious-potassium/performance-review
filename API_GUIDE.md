# API guide

All paths except login, health and OpenAPI require `Authorization: Bearer <token>`.

| Method/path | Access | Purpose |
| --- | --- | --- |
| POST /api/auth/login | Public | Issue a one-hour JWT |
| GET /api/me | Active account | Current employee identity |
| GET /api/employees | Admin | Directory (maximum 500 records) |
| POST /api/employees | Admin | Create an account and hierarchy assignment |
| GET /api/cycles | Active account | Cycles (maximum 100 records) |
| POST /api/cycles | Admin | Create a review cycle |
| POST /api/assessments | Employee | Create/get own draft for a cycle |
| GET /api/assessments | Active account | Own/assigned assessments; admin sees all (latest 200) |
| GET /api/assessments/{id} | Participant/admin | Assessment, goals and both reviews |
| POST /api/assessments/{id}/commands | Assigned stage actor | Save or transition an assessment |
| GET /api/assessments/{id}/audit | Participant/admin | Ordered change history |

Lists are bounded for this submission; pagination is a future production enhancement. Directory CRUD currently covers create/read; account removal, reassignment and password-reset administration are outside this submission. Assignment snapshots on an assessment cannot be changed mid-review.

## Create employee
Create a senior manager first, then manager, then employee. Admin and senior manager have no managerId. Managers require a SENIOR_MANAGER parent; employees require a MANAGER parent. Emails are case-normalized and unique.

```json
{"name":"Alex","email":"alex@example.test","password":"<12+ characters, at most 72 UTF-8 bytes>","role":"EMPLOYEE","managerId":"<manager UUID>"}
```
Roles: EMPLOYEE, MANAGER, SENIOR_MANAGER, ADMIN. Password hashes are never returned.

## Create cycle and assessment

```json
{"name":"Annual review","startsOn":"2026-01-01","endsOn":"2026-12-31"}
```

```json
{"cycleId":"<cycle UUID>"}
```
Cycle dates are inclusive. Creation requires an active cycle and a valid three-person hierarchy. Existing assessments may finish after the cycle closes so a pending human review is not stranded. Repeating creation returns the same employee/cycle assessment and does not duplicate the creation audit.

## Commands
Every command requires a nonempty `Idempotency-Key` header (1–100 letters/digits or `. _ : -`) and the assessment's current `version`.

Save the employee draft, replacing the entire goal list atomically:
```json
{"action":"SAVE_DRAFT","version":0,"summary":"Delivered project milestones","goals":[{"title":"Reliability","description":"Reduce errors by 20%","progress":80}]}
```
Goal IDs are regenerated on replacement. Add/update/delete a goal by submitting the revised complete goal list. A draft can be empty; submission requires a nonblank saved summary and at least one goal. Up to 30 goals, progress 0–100, title 200 characters, description 4,000 characters, summary/feedback 10,000 characters.

Submit the saved content:
```json
{"action":"SUBMIT","version":1}
```
Manager saves optional review progress:
```json
{"action":"SAVE_MANAGER","version":2,"feedback":"Evidence reviewed so far","rating":3}
```
Return to employee:
```json
{"action":"RETURN","version":3,"feedback":"Please add measurable outcomes"}
```
Employee uses SAVE_DRAFT followed by SUBMIT again. Manager completes review:
```json
{"action":"SUBMIT_MANAGER","version":6,"feedback":"Verified the outcomes","rating":4}
```
Senior draft/final review:
```json
{"action":"SAVE_SENIOR","version":7,"feedback":"Review in progress","rating":4}
```
```json
{"action":"COMPLETE","version":8,"feedback":"Approved","rating":5}
```
Versions above are illustrative: always use the version from the last response. Final manager/senior submissions require feedback and a rating 1–5 in that command. Transition commands do not update the employee summary/goals; save those first. Draft saves retain their current status. Review feedback saves replace the supplied stage's feedback/rating; absent optional review fields clear those fields.

## State and permissions

```text
DRAFT --employee SUBMIT--> MANAGER_REVIEW
MANAGER_REVIEW --manager RETURN--> RETURNED
RETURNED --employee SUBMIT--> MANAGER_REVIEW
MANAGER_REVIEW --manager SUBMIT_MANAGER--> SENIOR_REVIEW
SENIOR_REVIEW --senior COMPLETE--> COMPLETED
```
Only the employee can edit DRAFT/RETURNED. Only the assigned manager can edit MANAGER_REVIEW. Only the assigned senior can edit SENIOR_REVIEW. COMPLETED is locked. Admin can inspect but cannot bypass approval rules. Participant visibility includes the assessment and both review drafts; this demo does not implement confidential manager-only drafts.

## Idempotency and concurrency
Reusing the same key and identical command returns the original response snapshot, even if the assessment has since advanced. It does not add another audit/event. Reusing the key with different content returns 409. Use a new key for a genuinely new command. On a network timeout, retry with the same key/body. On a stale-version conflict, reload and consciously reconcile before issuing a new command.

## Errors
- 400: invalid inputs, missing command key, incomplete submission, invalid hierarchy/cycle.
- 401: missing/invalid/expired token, invalid login or inactive account.
- 403: wrong actor/role or unrelated assessment.
- 404: unknown assessment/account.
- 409: stale version, locked stage, duplicate record or conflicting idempotency key.
- 500: unexpected error; logs include request ID without returning database details.

Validation/controller errors have status, message, path, timestamp and requestId. Authentication failures are handled by Spring Security before controller advice and may have an empty response body.
