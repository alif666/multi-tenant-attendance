# Assignment context

## Goal

Complete the Engineering Assignment dated 29 Nov: build a small multi-tenant attendance SaaS and demonstrate two scale-related capabilities:

1. A complete, tenant-safe change log across legacy write paths.
2. A distributed late-detection scheduler that handles timezones, concurrency, retries, failover, and manual recovery.

## Deadline and working constraint

The submission is due in two calendar days. This is not a commitment to work continuously for 48 hours. Prioritize a working, reviewable backend and protect time for rest.

## Required milestones

### Milestone 0 — Foundation and legacy layer

- One-command local environment, preferably Docker Compose, with database, cache, queue, and four backend instances.
- Seed three tenants, offices in at least four timezones including one DST timezone, about 1,000 employees, office admins, and one week of attendance history with locations.
- API features: employee clock in/out, pending approvals, approve/reject one or bulk, limited self-service profile edits, and admin employee create/update/delete.
- Preserve the specified write styles: repository saves for normal writes, one raw SQL update for bulk approval, queue consumer persistence for punches, and scheduler writes for late marks.
- After this milestone, treat the code as legacy; avoid rewriting it for the change log.

### Milestone 1 — Change log

- Capture creates, updates, and deletes from every write path, including bulk SQL, queue consumer, and scheduler.
- Each log entry includes tenant, entity, record ID, action, changed fields with old/new values, nonblank actor and role (or named system actor), UTC timestamp, channel, and correlation ID.
- Keep logs tenant-isolated, append-only through the application, and queryable with pagination by record, actor, or tenant/time range with entity filter.
- Preserve deleted-record history and document the latency versus delivery-safety trade-off.

### Milestone 2 — Late-detection scheduler

- Every 15 minutes, evaluate office working days and 10:00–18:00 office-local hours, with optional grace period; holidays are out of scope.
- Correctly distinguish an employee who has not arrived yet from one who is late. Handle DST.
- Run across four backend instances with exactly one owner per work unit per run, recovery after instance death, no duplicate late marks per employee/day, bounded retries, run history, manual run/retry, and missed-run catch-up.
- Expose job metadata and run-log APIs. A UI is optional.
- Provide a simple reviewer trigger for concurrency, forced failure, recovery, rerun, and DST scenarios.

### Milestone 3 — README and tests

- README documents exact start/seed/test/scenario commands, both designs and trade-offs, assumptions, scale considerations at roughly one billion users, and next steps.
- Automated tests emphasize core logic, especially timezone handling and no double-processing.

## Acceptance checks to demonstrate

1. Bulk-approving 500 entries creates 500 audit rows with one admin actor and shared correlation ID.
2. A phone change shows old/new values and the employee actor.
3. A queued Clock In audit entry retains the employee actor and identifies the queue consumer channel.
4. Scheduler changes identify the scheduler job as actor.
5. Deleted employee history remains queryable.
6. Tenant A cannot read Tenant B's audit entries.
7. Across three runs and four instances, every due office is checked and no employee is marked late twice.
8. Stopping an instance mid-run lets other instances finish; run history shows recovery.
9. Forced failures retry, become failed/partially failed if exhausted, and a manual rerun completes without duplicates.
10. A DST-change office is evaluated against its correct local 10:00.

## Current planning guidance

- Keep the scope API-only; defer frontend and optional extras.
- Use focused work blocks across the two days, not a continuous 48-hour sprint.
- Prioritize the four-instance environment, complete write-path audit coverage, scheduler idempotency/recovery, timezone correctness, core tests, and reviewer instructions.
- State any simplifications honestly in the README.

## Session update — 2026-11-29: foundation environment and seed

### Completed

- Added root `compose.yaml` for MySQL 8.4, Redis 7.4, Kafka 3.9, four Spring Boot backend containers, and an Nginx load-balancing gateway. `docker compose up --build -d` starts the stack.
- Added a multi-stage Java 21 `attendance-service/Dockerfile` and externalized the datasource settings in `application.properties`.
- Added Flyway's Spring Boot 4 starter and MySQL database module.
- Added migrations for tenant-scoped tenants, offices, office working days, employees, office-admin assignments, and attendance records. Composite tenant-aware foreign keys prevent cross-tenant office/employee relationships.
- Seeded 3 tenants, 5 offices in 5 timezones (including DST zones), Monday-to-Friday schedules, 1,000 employees, 5 office admins, and 5,000 attendance rows with sample punch locations.
- Updated README with verified local start/stop commands, service layout, and seed scope.
- Published MySQL on `127.0.0.1:3306` so host database clients such as IntelliJ can connect; Redis and Kafka remain internal to the Compose network.

### Decisions

- Use five explicitly named backend services so standard `docker compose up --build -d` launches exactly four instances without a separate `--scale` argument.
- Keep MySQL on a persistent Compose volume and internal network only. This prototype allows passwordless root access within the isolated local Compose network; it is not a production security configuration.
- Store attendance instants in UTC `DATETIME(6)` columns and preserve office-local `work_date` plus the office IANA timezone. Seed timestamps are fixture values; production clock-time conversion will be implemented in the API.
- Use synthetic `.example.test` employees and approximate sample coordinates, not real employee or office data.

### Verification

- `docker compose config`: succeeded.
- `docker compose up --build -d`: succeeded; all four backend containers and MySQL, Redis, Kafka, and Nginx reached running state.
- Gradle `bootJar` inside the Docker build: `BUILD SUCCESSFUL`.
- MySQL queries confirmed counts: tenants 3, offices 5, employees 1,000, office admins 5, attendance records 5,000, timezones 5; Flyway versions 1 and 2 both have `success=1`.
- `nginx -t`: succeeded after adding Docker DNS-based upstream resolution.
- `http://localhost:8080/actuator/health`: returned status `UP`.
- Host DB access fix (2026-11-30): published MySQL on `127.0.0.1:3306`; `Test-NetConnection localhost -Port 3306` returned `TcpTestSucceeded=True`, seeded row counts remained present after container recreation, and the app health endpoint still returned `UP`.
- Database credentials: root password now comes from the ignored repository-root `.env`; Compose passes it to both MySQL and the backend containers. The existing persistent volume's root accounts were updated and verified with a password-authenticated MySQL client.
- No automated tests were run in this setup slice.

### Blockers and next task

- No current blockers for the environment and seed slice. The backend has no attendance APIs yet.
- Next: implement the first tenant-scoped attendance and employee API slice, including a consistent simulated tenant/actor context.

## Submission

Use a public Git repository. Include source, migrations, seeded data, tests, and root README. The assignment PDF itself is reference material and should stay out of Git. Commit in meaningful steps because reviewers will inspect history.

## Session update � 2026-11-30: restore application availability

### Completed

- Confirmed the four backend containers, Nginx gateway, MySQL, Redis, and Kafka were configured in Compose. Backend logs showed successful Spring Boot startup, but each instance took about 58�60 seconds to initialize and Nginx returned temporary 502 responses during that startup window.
- Rebuilt and started the complete stack with `docker compose up --build -d` from the repository root.
- Verified `http://localhost:8080/actuator/health` returned status `UP` after startup.

### Verification

- `docker compose up --build -d`: completed successfully; all four backend images built and Compose reported the backend and dependency containers running/healthy.
- Gateway health endpoint: returned JSON with `"status":"UP"` after the backend initialization delay.

### Next task

- Continue with the first tenant-scoped attendance and employee API slice, including a consistent simulated tenant/actor context.

## Session update � 2026-11-30: local IDE database credentials

### Completed

- Diagnosed the IntelliJ test startup failure: the service defaulted to an empty datasource password, while the local MySQL root account requires the value from the ignored repository-root `.env`.
- Updated `attendance-service/src/main/resources/application.properties` to optionally import `.env` from the repository root or current working directory, and to use `MYSQL_ROOT_PASSWORD` as the datasource password fallback. Explicit `SPRING_DATASOURCE_PASSWORD` remains higher priority, so Compose behavior is preserved.
- Confirmed the ignored root `.env` contains a `MYSQL_ROOT_PASSWORD` entry without printing its value.

### Verification

- No tests were run in this change session. The original failure log showed MySQL rejecting `root` with `using password: NO`; rerun the IntelliJ context test to verify the fix.

### Next task

- Continue with the first tenant-scoped attendance and employee API slice, including a consistent simulated tenant/actor context.

## User-provided implementation guardrails

- Organize application code by feature.
- Each feature's `service` folder contains the service interface. Put its implementation in a nested `impl` folder and name it `<Feature>ServiceImpl`.
- Define request and response DTOs for API endpoints; do not expose persistence entities as the API contract.
- Maintain a Postman collection for API verification. Update it whenever endpoints are added or changed, and keep environment-specific credentials out of tracked files.
- Keep the current issue focused on completing Milestone 0's tenant-scoped attendance and employee APIs. Change logging and the distributed scheduler remain later milestones.
- Preserve the required Milestone 0 persistence paths: repository saves for ordinary writes, a single raw SQL bulk-approval update, and Kafka consumer persistence for punches. Once complete, treat these paths as legacy for Milestone 1.

## Session update � 2026-11-30: Milestone 0 issue definition

### Completed

- Created GitHub issue [#1: 2-Milestone 0: Implement tenant-scoped attendance and employee APIs](https://github.com/alif666/multi-tenant-attendance/issues/1).
- Added the user's feature-driven structure, service interface/implementation naming, request/response DTO, Postman maintenance, and guardrail documentation requirements to this local context file.

### Verification

- Searched open repository issues for the proposed issue topic; no duplicate was found.
- Read back the appended guardrails and session note successfully.
- No tests were run; this session changed planning documentation and created an issue only.

### Next task

- Implement the Milestone 0 API work described in issue #1, beginning with simulated tenant/actor context and feature organization.

## 2026-11-30 � Milestone 0 attendance and employee APIs

Completed on branch `2-milestone-0-attendance-employee-api` for GitHub issue #1.

- Added feature-oriented `employee` and `attendance` packages. Each has request/response DTOs and a `service` interface with implementation under `service/impl/*ServiceImpl`.
- Added required identity headers (`X-Tenant-Id`, `X-Actor-Id`, `X-Actor-Role`) and tenant/role/office scoping. Employee self-service only changes first name, last name, and phone. Admin deletion is soft deactivation to retain attendance history.
- Added Kafka-backed clock-in/out event publication and separate idempotent consumer persistence. UTC timestamps are persisted and office timezone determines work date.
- Added tenant/office-scoped pending decisions and one raw SQL bulk approval update.
- Added local Postman v3 collection and environment with all implemented routes, examples, and request chaining. No credentials stored.
- Preserved Docker Compose services, migrations, and seed data. README now documents verified commands and API behavior.

Verification completed:
- `./gradlew test` (Windows wrapper: `.\\gradlew.bat test`) � BUILD SUCCESSFUL, 4 actionable tasks.
- Postman collection lint � no issues; 13 entities; 0 errors and 0 warnings. Environment lint � 1 entity; 0 errors and 0 warnings.
- Postman collection run against Compose � 13 requests, 0 failed; all endpoint responses succeeded, including employee CRUD/profile, punches, pending listing, single decision, and bulk approval.
- Compose was rebuilt and started; MySQL and Kafka healthy and four service instances plus gateway, MySQL, Kafka, and Redis running. Live API smoke verified health, admin employee operations, Kafka-delivered punches and pending state, single decision, and bulk approval. API deletion returned 204; follow-up read confirmed inactive employee.
- Integration tests cover tenant isolation, identity/role validation, profile restrictions, employee operations, attendance decisions, and bulk SQL scope. Punch consumer test checks duplicate idempotency.

Decisions: simulated identity is explicitly documented; admins are restricted to their assigned offices; user deletion is soft; attendance uses Kafka consumer persistence; bulk approval remains a single scoped raw SQL update. Milestone 1 change logging and scheduler work are deferred.

Next task: implement Milestone 1 complete attendance change logging across the required legacy write paths.
\n## 2026-11-30 � Postman app import exports\n\nCompleted: exported all 13 existing requests as one Postman Collection v2.1 JSON at postman/Attendance API.postman_collection.json and the Local environment at postman/Local.environment.json. Preserved request order, headers, bodies, scripts, collection defaults, and environment values. README identifies the JSON files for import and CLI use; removed the redundant Postman v3 YAML requests and environment.\n\nVerification: parsed both exports as JSON; found 13 requests, 11 collection variables, 6 environment variables, and 3 scripts. postman collection lint reported 0 errors and 0 warnings. postman environment lint reported 0 errors and 0 warnings. Did not run the live collection.\n\nNext: implement the complete change log across legacy write paths, then add the distributed late-detection scheduler.\n\n## 2026-11-30 � Kafka access from IDE\n\nCompleted: added a loopback-only Kafka external listener at host localhost:9092, while preserving kafka:9092 for backend containers. Updated README with IDE dependency startup and run configuration guidance. Recreated the Kafka container with the new Compose config.\n\nVerification: docker compose config succeeded; docker compose up -d kafka recreated and started the container; Test-NetConnection localhost -Port 9092 returned True. A later Docker CLI query was denied access to the Docker engine pipe, so broker health and the IDE app health were not confirmed after the change.\n\nNext: restart the IDE application and confirm /actuator/health/readiness; check component details if readiness remains DOWN.\n
## Session update - 2026-11-30: Milestone 0 client

### Milestone 0 readiness check

- Reviewed the repository state: clean `main` before this task; backend routes and DTOs for employee CRUD/self-service, queued punches, pending attendance, individual decisions, and bulk approval are present.
- The preceding Milestone 0 session records a successful Gradle suite (tenant isolation, role checks, CRUD, approval, SQL scope, and punch idempotency), a 13-request Postman run with zero failures, and live Compose API smoke. README marks the API milestone done. No backend changes were needed for this client slice.

### Completed

- Created GitHub issue [#2: 3-Milestone 0: Build the Next.js attendance client](https://github.com/alif666/multi-tenant-attendance/issues/2).
- Created local branch `3-milestone-0-client`.
- Scaffolded `attendance-client/` with Next.js 16.4.6, App Router, TypeScript, ESLint, Tailwind CSS, and `src/` structure.
- Added feature-separated admin and employee workspaces, shared UI and API modules, simulated identity headers, employee create/edit/deactivation, individual and bulk attendance review, profile editing, and location-aware Clock In/Out.
- Added a Next.js API rewrite to proxy backend requests and documented local setup, simulated identity, and location requirements in the client README.

### Verification

- `npm.cmd run lint` in `attendance-client`: passed.
- `npm.cmd run typecheck` in `attendance-client`: passed.
- `npm.cmd run build` in `attendance-client`: passed; `/` and `/_not-found` prerendered.
- No browser end-to-end or live API interaction was run for the client. Backend acceptance evidence above is from the preceding Milestone 0 session.
- GitHub issue created successfully. Remote branch push and commit are pending.

### Next task

- Push the client branch, then continue with the planned Milestone 1 change log work.

### Branch delivery update

- Commit `d92efad` (`Build Milestone 0 Next.js attendance client`) was created and pushed to `origin/3-milestone-0-client`.
- Verified the local branch tracks the remote and both point at `d92efad`; working tree is clean.

## Session update - 2026-11-30: fresh-checkout startup instructions

### Completed

- Added a committed root `.env.example` with a clearly labeled local-only MySQL root password; the actual `.env` remains ignored.
- Moved fresh-checkout startup steps near the top of README: copy the sample env file, start the Docker backend stack, check health, then install and run the web client in a second terminal.
- Clarified that Postman files are available separately for API checks and documented how to stop the Compose stack.

### Verification

- Confirmed `.env` is gitignored and contains a `MYSQL_ROOT_PASSWORD` entry; did not expose or copy its real value.
- Reviewed client `next.config.ts` and confirmed `/api/v1/*` rewrites target `ATTENDANCE_API_BASE_URL` or default to `http://localhost:8080`.
- No tests or startup commands were run; these documentation/configuration changes do not alter application behavior.

### Next task

- Continue Milestone 1: implement tenant-safe change logging across the existing write paths.

## 2026-11-30 - Milestone 1 design discussion and handoff

Branch: `4-milestone-1-change-log`; GitHub issue [#3: Implement the tenant-safe change log](https://github.com/alif666/multi-tenant-attendance/issues/3).

### User questions and decisions

- Change logs record committed business creates, updates, and deletes, not every request. Reads such as listing employees do not create entries. Failed operations that leave data unchanged are not change entries; failed-attempt/security logging is separate and optional.
- Business data and required audit records must not diverge. Proposed reliability model: atomic capture. If audit persistence fails, roll back the business transaction so no accepted change is silently unaudited. This prioritizes durability over making a request succeed when its audit write fails; document the trade-off.
- MySQL triggers are the current design proposal because they can observe repository writes and the required single raw SQL bulk update without adding audit-save calls to legacy services. Row-level triggers can produce one audit row per changed row (500 for the bulk acceptance case) and retain deleted-record history if audit rows store tenant/entity/record IDs without cascading business-record foreign keys.
- A relational audit table fits this assignment's query requirements and current MySQL stack. Use tenant-aware indexes and document archival/partitioning/sharding as volume grows; do not claim the local implementation scales to one billion users.
- Trigger capture still needs trustworthy actor, role/system actor, channel, UTC timestamp, and correlation ID context. The Kafka punch event must carry originating employee and correlation metadata so consumer audit is attributed correctly. Scheduler writes must use a named scheduler actor. Any required Milestone 0 code changes must be minimal and listed with reasons in README.
- Do not use asynchronous fire-and-forget logging as the source of truth: it can silently lose logs after a business commit. A future transactional outbox plus durable downstream storage is a scale option, but still requires an atomic durable write at the business-change boundary.

### Proposed implementation order

1. Add append-only audit schema and a consistent audit-context propagation mechanism.
2. Add and test capture for repository-backed employee/profile/decision writes while preserving existing persistence paths.
3. Verify bulk approval remains one raw SQL update and produces one audit entry per changed row with admin actor and shared correlation ID.
4. Propagate actor/correlation metadata through Kafka and verify consumer-channel audit capture.
5. Add tenant-scoped paginated query APIs (record, actor, and tenant/time range with entity filter), indexes, and deletion-history checks.
6. Add audit failure behavior tests, tenant isolation tests, and the issue's documented tenant load-isolation scenario.
7. Implement the scheduler (not present yet) and audit late marks as a named system actor; verify DST and failure/recovery separately.
8. Update README only after commands, design behavior, trade-offs, and verification results are known.

### Current state and verification

- Issue #3 is open and adds explicit load-isolation and failure-testing/documentation requirements beyond the PDF checklist.
- Inspected employee repository saves, attendance single-decision repository save, one raw SQL bulk update, and Kafka consumer persistence. No audit schema/capture/query API or scheduler exists yet.
- Current branch was `4-milestone-1-change-log`; working tree was clean before this note.
- No code or tests changed for this discussion; no tests run.

### Next task

- Implement the audit schema and context propagation, validating the trigger approach against current MySQL migration and application constraints before extending capture to every existing write path.

## Learning preference for Milestone 1

The user is new to audit logging and wants guided, step-by-step implementation so they can understand, question, and explain the design in interviews. Do not silently implement the whole feature. For each concept, use one concrete scenario, explain plain-language reasoning and trade-offs, map it to inspected repository code, then offer one small next action. Review the user's implementation attempt with specific evidence and the smallest useful correction. Encourage questions and adjust the explanation if something is unclear. Interview preparation should cover rationale, alternatives, trade-offs, and failure cases. Continue using this teaching approach throughout issue #3.

## Session update - 2026-11-30: employee self-service phone audit slice

### Completed

- Added Flyway migration V4 with an `AFTER UPDATE` employee trigger. When the self-service phone capture marker is active and the normalized phone differs, it inserts an `EMPLOYEE`/`UPDATE` audit row with old/new phone values, tenant, employee actor, `EMPLOYEE` role, `HTTP_API` channel, and UTC timestamp. Trigger validation rejects missing or mismatched audit context so the profile write cannot commit without its audit row.
- Kept the existing tenant-scoped employee lookup and repository save. `PATCH /api/v1/employees/me` accepts an optional UUID `X-Correlation-ID` and generates one when absent. The service passes transaction connection metadata to MySQL and flushes a phone-changing entity before clearing the connection-scoped variables; without the flush, Hibernate could defer the update until after trigger context cleanup.
- Added an integration test for normalized old/new values, same-value suppression, tenant field attribution, actor metadata, request correlation ID, and rollback when audit insertion is forced to fail.
- Updated README to identify this as the first partial change-log slice and describe its behavior and verification.

### Decisions

- MySQL user variables carry trigger context on the transaction's database connection and are cleared in `finally`; the phone-changing repository save is flushed while that context is set.
- The trigger captures only when the explicit self-service marker is active. This keeps this slice scoped to the approved plan; admin profile edits, other self-service fields, and other legacy write paths remain unaudited until their respective context propagation is implemented.
- Correlation IDs are UUIDs because the existing audit column is `CHAR(36)`.

### Verification

- `GRADLE_USER_HOME=<repository>/.gradle-user-home .\\gradlew.bat test --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.selfPhoneChangesAreAuditedAtomicallyAndOnlyWhenTheNormalizedValueChanges` — `BUILD SUCCESSFUL`; 1 focused integration test passed against the configured MySQL 8.4 database and Flyway migration V4.
- `GRADLE_USER_HOME=<repository>/.gradle-user-home .\\gradlew.bat test` — `BUILD SUCCESSFUL`; all 11 tests passed.
- `git diff --check` — passed before the final documentation update; rerun after review.
- No HTTP audit query API exists yet. The test confirms the inserted row's tenant and checks that no matching record is returned by a tenant-2-filtered database query; tenant isolation through an API remains future work.

### Blockers and next task

- No blocker for this slice. Continue Milestone 1 by propagating audit context and adding capture for the remaining approved legacy write paths, then implement the tenant-scoped audit query API.

## 2026-11-30 correction - use a repository for the employee phone audit

The first phone-audit implementation used an employee trigger and MySQL session variables. After review, replaced the phone path with a separate `AuditService` interface and `AuditServiceImpl`, backed by `AuditLogRepository.save`. `EmployeeServiceImpl` already owns the transaction; the audit service uses `Propagation.MANDATORY` to require that transaction rather than starting an independent one. The employee update and audit row therefore commit or roll back together. The audit repository exposes only `save`, keeping its application API append-only.

V4 had already been applied to the local database, so it remains unchanged for Flyway checksum compatibility. V5 drops its phone trigger. The later write paths, including bulk SQL, can choose their own capture mechanism based on how they persist.

Verification before the final repository-interface narrowing: `.\\gradlew.bat test` completed with `BUILD SUCCESSFUL` and all 11 tests passing, including the phone audit fields, same-value suppression, and forced audit-insert rollback. Rerun after the repository-interface change. No commit was created; the user is reviewing these changes.

Final verification for the repository implementation: `.\\gradlew.bat test` completed with `BUILD SUCCESSFUL` after narrowing `AuditLogRepository` to the append-only `save` operation. Git index refresh was denied because `.git` is read-only in this workspace; the existing soft-reset changes remain staged and the revision remains unstaged. No commit was created.

## 2026-11-30 - server-generated phone audit operation IDs

### Completed

- Removed `X-Correlation-ID` handling from `PATCH /api/v1/employees/me` and removed the correlation ID parameter from the employee service contract.
- Added `AuditOperationContext`, created by `AuditServiceImpl` with a server-generated UUID. The context is passed to audit row creation, so a future batch can reuse one operation context for every row. It is created only when a normalized phone value actually changes.
- Kept the employee repository save and audit repository save in the same employee transaction. `AuditServiceImpl` still uses `Propagation.MANDATORY`.
- Preserved V4 for Flyway checksum compatibility and retained V5 to drop the trigger introduced by V4; phone capture uses the audit repository, not the trigger.
- Updated the integration test to omit a correlation request header and validate that the stored ID is a valid UUID. Updated README to describe server-owned operation IDs and future batch reuse. No commit created.

### Verification

- `GRADLE_USER_HOME=<repository>/.gradle-user-home .\\gradlew.bat test` from `attendance-service` - `BUILD SUCCESSFUL` in 1m 17s. The phone audit integration suite reported 2 tests, 0 failures/errors; `EmployeeServiceImplTest` reported 3 tests, 0 failures/errors. The full Gradle test task completed successfully, including Flyway startup with the existing V4 and V5 migration.
- `git diff --check` and `git diff --cached --check` - passed.
- One earlier invocation without a repository-local `GRADLE_USER_HOME` failed before build execution because Gradle attempted to create `C:\.gradle`; rerunning with the repository-local Gradle home succeeded.

### Next task

- Continue Milestone 1 by adding audit coverage for the remaining legacy write paths and tenant-scoped audit queries.

## 2026-11-30 - transactional outbox for self-service phone audit

### Completed

- Replaced the phone-change audit table insert with a durable `audit_outbox` insert in the existing employee transaction. Employee update and outbox event still commit or roll back together.
- Added Flyway V6 and an outbox entity with `PENDING`, `DELIVERED`, and `FAILED` states; attempt count, next-attempt UTC time, last error, and delivery timestamp.
- Added a scheduled worker on each service instance. It selects one due event with a pessimistic MySQL row lock using skip-locked behavior, then inserts the audit row and marks the event delivered in the same transaction.
- Added exponential retry delays (15, 30, 60, and 120 seconds), a five-attempt limit, retained failed rows, and a service operation to replay failed events. The README includes an operator SQL replay command.
- Expanded the phone audit integration test for atomic enqueue, successful one-time delivery, outbox insertion rollback, delivery failure/retry, exhausted state, and replay.
- Updated reviewer documentation with the outbox latency and durability trade-off. Preserved the existing staged/unstaged work; no commit created.

### Verification

- Focused phone-audit integration test: `GRADLE_USER_HOME=<repository>/.gradle-user-home .\gradlew.bat test --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.selfPhoneChangesAreAuditedAtomicallyAndOnlyWhenTheNormalizedValueChanges` - `BUILD SUCCESSFUL` after the replay test was adjusted to exhaust all five attempts first.
- Full Gradle suite: `GRADLE_USER_HOME=<repository>/.gradle-user-home .\gradlew.bat test` - `BUILD SUCCESSFUL` (11 tests); Flyway applied V6 against the configured MySQL database.
- One intermediate full-suite run failed because the test attempted replay while the event was correctly still `PENDING`; the test now exercises the five-attempt transition before replay.
- `git diff --check` passed before the final README/context edits; rerun after final review.

### Limitations and next task

- The worker delivery path and failed replay service are implemented, but replay currently has no HTTP admin endpoint; the README documents direct operator SQL for local recovery.
- Audit query API and capture for other legacy write paths are still incomplete. Continue Milestone 1 with those paths and tenant-scoped audit queries.

## 2026-11-30 - transactional outbox for self-service phone audit

### Completed

- Replaced the phone-change audit-table insert with a durable `audit_outbox` insert in the existing employee transaction. Employee update and outbox event commit or roll back together.
- Added Flyway V6 and an outbox entity with `PENDING`, `DELIVERED`, and `FAILED` states; attempt count, next-attempt UTC time, last error, and delivery timestamp.
- Added a scheduled worker on each service instance. It claims a due event with a primary-key scan and MySQL `FOR UPDATE SKIP LOCKED`; audit insertion and marking delivered share one transaction.
- Added retries using the database UTC clock with 15, 30, 60, and 120 second delays, a five-attempt limit, retained failed rows, and failed-event replay. README documents the local operator SQL replay procedure.
- Expanded integration coverage for atomic enqueue, one-time delivery, outbox insertion rollback, delivery failure and backoff, exhausted state, manual replay, and two concurrent workers claiming distinct due events.
- Updated reviewer documentation with the outbox latency and durability trade-off. Preserved the checkout's existing staged/unstaged changes; no commit created.

### Verification

- Focused phone-outbox integration test: `GRADLE_USER_HOME=<repository>/.gradle-user-home .\\gradlew.bat test --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.selfPhoneChangesAreAuditedAtomicallyAndOnlyWhenTheNormalizedValueChanges` - `BUILD SUCCESSFUL`.
- Focused concurrent-worker integration test: `GRADLE_USER_HOME=<repository>/.gradle-user-home .\\gradlew.bat test --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.concurrentWorkersClaimDifferentOutboxEvents` - `BUILD SUCCESSFUL`.
- Full Gradle suite: `GRADLE_USER_HOME=<repository>/.gradle-user-home .\\gradlew.bat test` - `BUILD SUCCESSFUL`, 12 tests; Flyway applied V6 against configured MySQL.
- `git diff --check` and `git diff --cached --check` passed before this context note.
- A first full-suite attempt exposed an invalid replay test setup (replay is for exhausted `FAILED` events); that test now exercises all five attempts before replay. Concurrency verification also led to selecting with a primary-key scan and skipping locked records.

### Limitations and next task

- Replay is available through the service operation and direct local operator SQL; there is not yet an HTTP admin replay endpoint.
- The audit query API and capture for the remaining legacy write paths remain incomplete. Continue Milestone 1 with those write paths and tenant-scoped audit queries.

### Commit update - 2026-11-30

- Committed the outbox and phone-audit work as `5e82fb6` (`Add transactional audit outbox delivery`). The working tree is clean and the branch is one commit ahead of origin; push is pending the user's action.

## 2026-11-30 - transactional outbox for bulk attendance approval

### Completed

- Preserved the single tenant- and office-scoped raw SQL bulk approval update. The service first locks and reads eligible pending IDs using the same scope, then verifies that the update count matches the locked rows.
- Added one batched `audit_outbox` insert per approved attendance row in the same transaction. Events record `PENDING` -> `APPROVED`, the admin actor and role, `HTTP_API` channel, and one server-generated correlation ID shared across the operation.
- Added integration coverage for 500 approvals, 500 delivered audit rows with shared actor/correlation metadata, and rollback when outbox insertion fails. Updated README behavior and test notes. No commit created, per user request.

### Verification

- From `attendance-service`: `GRADLE_USER_HOME=<repository>/.gradle-user-home .\gradlew.bat test --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.bulkApprovingFiveHundredRecordsCreatesActorAttributedAuditRowsWithSharedCorrelation --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.bulkApprovalAndAuditEnqueueRollBackTogetherWhenOutboxInsertFails --tests com.innovace.attendance_service.attendance.service.impl.AttendanceServiceImplTest` - `BUILD SUCCESSFUL` (3 selected tests; 2 existing deprecated API warnings).
- The integration setup drains pending outbox rows until the test operation's events are delivered because the existing worker caps each drain call at 100 events.
- Earlier focused attempts exposed and corrected an overlong test employee number and the worker's 100-event drain limit. `git diff --check` remains to be run after final review.

### Next task

- Continue Milestone 1 by adding audit coverage for the remaining legacy write paths and tenant-scoped audit queries.
- Final review: `git diff --check` passed; the requested implementation remains uncommitted.

### Follow-up - repository boundary for bulk approval eligibility

- Moved the scoped pending-ID `SELECT ... FOR UPDATE` into `AttendanceRepository.findEligiblePendingIdsForUpdate`; it requires an existing transaction. The service now coordinates the repository read, preserved bulk SQL update, count check, and audit enqueue.
- Reran the focused 500-record audit, outbox-failure rollback, and attendance service tests after this refactor: `BUILD SUCCESSFUL` (3 selected tests).
- `git diff --check` passed. No commit created.

### Follow-up - bulk update repository boundary

- Moved the single native SQL bulk update into `AttendanceRepository.bulkApprovePending`, marked as a transaction-required modifying query with flush/clear synchronization. The service now contains only authorization, orchestration, count consistency, and audit coordination.
- Focused 500-record audit, rollback, and service tests passed after the change (`BUILD SUCCESSFUL`, 3 selected tests). `git diff --check` passed. No commit created.

## 2026-11-30 - queued Clock In audit actor and channel

### Completed

- Reused `audit_outbox` and `audit_log_entries` for queued Clock In audit capture. The punch consumer enqueues the audit event in the same transaction as the attendance save.
- Audit rows identify the employee (`USER`, employee ID, `EMPLOYEE` role), use `QUEUE_CONSUMER` as channel, and use the punch event UUID as correlation ID. The saved attendance row ID is the audit record ID. Clock In event time and timestamp/location fields are retained in the audit event.
- New attendance rows are audited as `CREATE`; a row missing its Clock In is audited as `UPDATE`. Duplicate Clock In delivery remains a no-op and does not enqueue another audit event.
- Kept the audit occurrence timestamp tied to the punch event while setting outbox retry eligibility to enqueue time, so a future-dated event timestamp cannot delay its first delivery.
- Updated README behavior and reviewer scenario notes. No schema changes or new audit tables were required.

### Verification

- From `attendance-service`, `GRADLE_USER_HOME=<repository>/.gradle-user-home .\\gradlew.bat test --tests com.innovace.attendance_service.attendance.consumer.PunchPersistenceConsumerTest --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.queuedClockInAuditUsesEmployeeActorAndQueueConsumerChannel` � `BUILD SUCCESSFUL` (3 selected tests; existing deprecation warnings).
- Integration coverage verified the delivered audit row's employee actor, role, `QUEUE_CONSUMER` channel, and event correlation ID. Consumer unit coverage verified replay does not save or audit twice.
- The first integration attempt exposed that the outbox's next-attempt timestamp inherited event time; this was corrected to enqueue time and the focused tests passed on rerun.
- `git diff --check` passed. Changes remain uncommitted.

### Next task

- Continue Milestone 1 with audit coverage for remaining legacy writes and tenant-scoped audit queries; queue Clock Out audit coverage remains part of the broader write-path audit completeness work.

## 2026-12-01 - Deactivation audit and employee history query

### Completed

- Implemented audit outbox capture for employee soft deactivation. A real `active=true` to `active=false` transition is recorded as an `EMPLOYEE` `UPDATE`, with the admin actor and role, `HTTP_API` channel, and a generated correlation ID. Repeating the deactivation remains idempotent and does not create a misleading event.
- Added `GET /api/v1/audit?entityType=EMPLOYEE&recordId={id}&page=0&size=20`. The endpoint requires an admin identity, checks that the employee exists in the tenant and is in an office assigned to the admin, and queries the audit log with tenant/entity/record filters. Results are newest-first and paginated; inactive employee records remain queryable.
- Added the employee audit request after deactivation in the Postman collection and updated the README API behavior and query documentation.
- Added an integration scenario covering prior phone-change history, deactivation values and actor metadata, preserved attendance row, repeated-deactivation idempotency, cross-tenant isolation, and office-assignment isolation.

### Verification

- `GRADLE_USER_HOME=<repo>/.gradle-user-home .\\gradlew.bat test --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.deactivationAuditRemainsQueryableAndTenantScoped` — `BUILD SUCCESSFUL` after correcting the test's expected outbox total (the employee had both the phone-change and deactivation entries).
- `git diff --check` passed. The Postman CLI was not run; README explicitly states that the new fourteenth request has not been verified in a CLI collection run. Earlier verification covers the original 13 requests only.

### Decisions and next task

- The audit history currently supports the requested employee entity filter only and keeps `changedFields` as a JSON string in the response, preserving the stored representation.
- Continue Milestone 1 by auditing the remaining legacy write paths (including Clock Out and scheduler when implemented) and expanding the tenant-scoped audit query as required by the assignment.

## Session update - 2026-12-01: Admin Audit Explorer

### Completed

- Extended `GET /api/v1/audit` with optional entity type, record ID, actor ID, UTC `fromUtc`/`toUtc`, and pagination filters. Results are tenant-scoped and are limited in SQL to employee and attendance records in offices assigned to the requesting admin; only `EMPLOYEE` and `ATTENDANCE` entities are currently queryable.
- Preserved the employee-history authorization behavior: inactive employees remain queryable, while records outside the tenant or assigned offices return not found. The endpoint remains admin-only.
- Added the admin Audit log navigation and explorer with filters, newest-first pagination, refresh, loading, empty, and error states. Employee directory rows open the explorer with that employee's history preselected. Changed fields show readable old/new values; event times display in viewer-local time alongside the stored UTC value.
- Updated README with endpoint filter semantics, UI behavior, and frontend verification commands.
- Added a MySQL-backed integration scenario covering entity, record, actor, UTC range, ordering, pagination, tenant isolation, and assigned-office filtering. Test-created attendance and audit rows are cleaned up.

### Decisions

- UTC filtering is inclusive at `fromUtc` and exclusive at `toUtc`. The client converts local datetime input to UTC; the API receives timezone-free UTC `LocalDateTime` values matching the database's `DATETIME(6)` storage.
- Audit rows are scoped through their employee or attendance record and the admin's office assignments. An employee record filter first verifies the employee belongs to the tenant and an assigned office to preserve the existing not-found behavior.
- JDBC reads use `LocalDateTime` directly for `DATETIME(6)`. An integration run showed `Timestamp` conversion shifted the displayed value by six hours in this environment.

### Verification

- `GRADLE_USER_HOME=<repository>/.gradle-user-home .\\gradlew.bat test --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.deactivationAuditRemainsQueryableAndTenantScoped --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.auditExplorerFiltersPaginateAndRespectAssignedOfficeScope` — `BUILD SUCCESSFUL` (two focused integration tests).
- After the final SQL office-scope predicate adjustment, `GRADLE_USER_HOME=<repository>/.gradle-user-home .\\gradlew.bat test --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.auditExplorerFiltersPaginateAndRespectAssignedOfficeScope` — `BUILD SUCCESSFUL`.
- In `attendance-client`, `npm.cmd run lint`, `npm.cmd run typecheck`, and `npm.cmd run build` — all passed. No browser end-to-end run was performed.
- `git diff --check` — passed.

### Blockers and next task

- No blockers for the approved explorer slice. The existing Postman history request remains compatible; a live Postman CLI collection run was not performed.
- Continue Milestone 1 coverage for remaining legacy write paths, then proceed to the distributed late-detection scheduler and its recovery scenarios.

## Session update - 2026-12-01: responsive Team by office graph

- Fixed the graph grid lines overflowing the Team by office card. The line layer now sizes to the chart container instead of using a fixed right offset of -570px.
- Allowed chart cards and bar columns to shrink within their grid tracks, and made office labels scale slightly on narrow screens.
- No tests or browser resize checks were run for this CSS-only change.
- Next: continue remaining Milestone 1 audit coverage, then the distributed scheduler.

- Follow-up UI adjustment: removed the correlation ID column from the Audit log table per the user's request; the API response continues to retain the field.

## Follow-up - 2026-12-01: issue #3 acceptance review (scheduler excluded)

Reviewed GitHub issue #3, "4-Milestone 1: Implement the tenant-safe change log," against the current implementation and recorded verification. The scheduler-specific criteria are intentionally excluded from this assessment.

### Met or implemented

- Bulk-approving 500 records creates 500 actor-attributed audit entries with a shared correlation ID; the focused integration test verifies this.
- Employee phone changes record old/new values and employee actor metadata.
- Queued Clock In audit records identify the employee and QUEUE_CONSUMER channel. Clock Out remains uncovered.
- Employee history stays queryable after the supported soft-deactivation delete behavior.
- Audit query supports record, actor, entity, UTC time range, and pagination. Focused tests cover ordering, pagination, tenant record isolation, and assigned-office isolation.
- Application audit entries are append-only through the exposed application repository/service behavior.

### Open or partial

- Audit coverage is incomplete: admin employee create/update, single attendance approval/rejection, and queued Clock Out are not captured. README also identifies remaining write paths.
- Required audit payload fields and correlation metadata are present on covered paths only; overall coverage is therefore partial.
- The transactional outbox provides atomic enqueue, asynchronous delivery, retries, replay, and visible failed state. However, enqueue failure causes the business request to fail/roll back, and no request-latency benchmark demonstrates the "not noticeably slowed" criterion.
- Tenant scoping is enforced in query implementation and direct cross-tenant employee history is tested. The filter/pagination combinations are not each tested across tenants.
- The outbox is reusable, but future write paths still require explicit path-specific audit calls; capture is not automatic.
- No per-tenant load-isolation design or load test demonstrates that a busy tenant cannot degrade other tenants.
- The required focused coverage for every legacy write path and exact load-isolation reviewer evidence remain incomplete.

### Next work

Finish audit capture for employee create/update, single attendance decisions, and queued Clock Out; add tenant-filtered query tests and tenant load-isolation evidence; measure request latency and decide whether the outbox enqueue failure behavior satisfies the issue's availability criterion. Then reassess issue #3. Do not include scheduler work in this follow-up until returning to that milestone.

## 2026-12-01 � Milestone 2 issue and branch

### Completed

- Reviewed the Milestone 2 assignment requirements and existing implementation status. Scheduler implementation has not started; Milestone 1 change-log coverage remains in progress.
- Created GitHub issue [#4: 5-Milestone 2: Implement the distributed late-detection scheduler](https://github.com/alif666/multi-tenant-attendance/issues/4) with goal, scope, and acceptance criteria for local-time rules, DST, durable work claims, idempotency, failover, retries, manual recovery, job metadata, run history, reviewer scenarios, and focused tests.
- Created and switched to branch `5-milestone-2-late-detection-scheduler` from `main`.

### Verification

- Confirmed the working tree was clean before branching; starting commit was `f8eb655` (`Fix audit table and chart responsiveness`).
- GitHub issue creation returned issue #4 in the intended repository.
- No scheduler code or tests were changed or run in this issue-planning step.

### Next task

- Implement issue #4's scheduler API and distributed work processing, retaining the required legacy write paths and completing any needed scheduler audit capture.

## 2026-12-01 - Milestone 2 scheduler implementation slice

### Completed

- Added Flyway migration V7 with tenant-scoped durable scheduler runs and office/work-date items, unique run/item keys, claim leases, attempts, retry timestamps, errors, and instance participation.
- Added a 15-minute UTC slot materializer with catch-up from the most recent persisted slot, plus a separate five-second worker loop. Claims use MySQL `FOR UPDATE SKIP LOCKED`; expired leases can be reclaimed, and exhausted expired claims become failed. Each work item and its attendance/audit writes run transactionally.
- Added the office-local late policy using each office's timezone, workday, and `late_after_local_time`. Exactly 10:00 is not late; after cutoff is late. Late attendance creates or updates the unique tenant/employee/work-date record, and scheduler transitions enqueue audit events under system actor `late-detection-scheduler` and channel `SCHEDULER`.
- Updated queued first Clock In handling so a first punch after the office cutoff is stored as `LATE`; a subsequent punch on a no-punch late row returns it to `PENDING`. The audit changed-fields payload now reports the actual old/new status.
- Added admin endpoints for job metadata, scoped run history/details, manual scoped runs, and retrying failed scoped items. Added a one-shot failure-injection endpoint only under `local` or `test` profiles.
- Added the scheduler routes to the Postman v2.1 collection, including local failure injection, and added unit coverage for cutoff boundaries, DST-local cutoff conversion, catch-up after work date, and queued late punches.

### Verification

- Full backend suite: `GRADLE_USER_HOME=<repo>/.gradle-user-home .\\gradlew.bat test` - `BUILD SUCCESSFUL` (18 tests completed before the final focused policy/audit additions; one initial run exposed a missing mock office cutoff and was corrected).
- Final focused run: `GRADLE_USER_HOME=<repo>/.gradle-user-home .\\gradlew.bat test --tests com.innovace.attendance_service.scheduler.service.LateAttendancePolicyTest --tests com.innovace.attendance_service.attendance.consumer.PunchPersistenceConsumerTest` - `BUILD SUCCESSFUL`.
- Queued audit integration: selected `AttendanceApiIntegrationTest.queuedClockInAuditUsesEmployeeActorAndQueueConsumerChannel` together with the consumer tests - `BUILD SUCCESSFUL`.
- `git diff --check` passed. The Postman collection parsed successfully as JSON.
- Scheduler migration was applied during Spring test startup. No four-instance concurrency, forced-retry/recovery, manual recovery, scheduler API, or live DST acceptance scenario was run. Postman CLI validation was not run.

### Decisions and next task

- Work items represent one tenant/office/local work date per scheduled slot. A later slot repeats the office/day check, while the attendance uniqueness constraint makes late marking idempotent.
- Retry delays are 15, 30, 60, and 120 seconds with five maximum claim attempts and a two-minute lease. Exhausted failures are reported as `FAILED` when every item fails and `PARTIAL_FAILED` otherwise.
- README reviewer commands and outcomes remain to be written after exercising the scheduler API and four-instance recovery scenarios. Next: add database-backed claim/recovery and tenant/office API tests, run the four-instance scenarios, then update reviewer documentation with exact verified results.- Additional scheduler endpoint test: `GRADLE_USER_HOME=<repo>/.gradle-user-home .\\gradlew.bat test --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.schedulerMetadataAndRunHistoryRequireAdminIdentity --tests com.innovace.attendance_service.scheduler.service.LateAttendancePolicyTest` - `BUILD SUCCESSFUL`; verified metadata/run-list HTTP responses and employee-role denial.
## 2026-12-01 - Scheduler admin client controls

- Added a Late detection admin navigation page. Admins can inspect scheduler schedule/next-run/retry metadata, trigger a manual scoped run, view recent run and per-office item status/errors/attempts/instances, and retry failed items. The page uses the tenant/admin identity headers through the existing API client; employees do not see the navigation.
- Added typed scheduler API responses and client methods, responsive page styling, and readable local-time display for UTC timestamps.
- Verification: `npm.cmd run lint`, `npm.cmd run typecheck`, and `npm.cmd run build` in `attendance-client` all passed. React lint initially found hook memoization/effect issues; the callback dependencies and mount load were adjusted and lint passed on rerun. No browser end-to-end walkthrough was performed.
- Next: manually exercise the page against the running backend and run the scheduler recovery acceptance scenarios before adding reviewer steps to README.
## 2026-12-01 - Scheduler reviewer triggers and instructions

### Completed

- Added a local/test-only `POST /api/v1/scheduler/late-detection/review-runs` endpoint. Reviewers can scope a durable run to an assigned office and persist shared forced-failure and first-attempt pause controls for any worker.
- Added Flyway V8 columns for those controls and consumed them through the scheduler repository. Forced failures are shared across workers; the one-time pause supports stopping the current lease owner during processing.
- Added `compose.scheduler-review.yaml` to enable the local profile across all four backend services without exposing the trigger in the default profile.
- Updated the Postman collection and README with reviewer commands, polling, database checks, and expected outcomes for all four scheduler scenarios.

### Verification

- Focused Gradle tests passed: `SchedulerReviewControllerIntegrationTest` and `LateSchedulerDstTest` (`BUILD SUCCESSFUL`). The integration test verifies the endpoint persists 5 forced failures and a 90-second pause.
- `docker compose -f compose.yaml -f compose.scheduler-review.yaml config --quiet` succeeded; Docker printed a warning that its user config file was inaccessible.
- `git diff --check` passed with only the LF-to-CRLF warning for `LateSchedulerService.java`.
- The review endpoint has not been exercised against a rebuilt four-container stack. Forced retry exhaustion and manual recovery remain unverified live. Earlier live evidence recorded in this context: three scheduled slots completed all five seeded office work units without duplicate attendance; stopping a lease owner led another backend to complete the item with both owners in run history. The DST policy test passed.

### Next

- Reviewer command: `docker compose -f compose.yaml -f compose.scheduler-review.yaml up --build -d`.
- Run the retry-exhaustion/manual-retry scenario from README if live verification is required; retain honest status until observed.
## 2026-12-01 - Milestone 3 README review

### Completed

- Reviewed the assignment's Milestone 3 documentation requirements and acceptance checklist against the implementation and recorded verification notes.
- Replaced stale README status and next-step text with current milestone status and the remaining audit/scheduler verification work.
- Added a scheduler description covering its 15-minute UTC materializer, five-second workers, MySQL claims and leases, retry schedule, office-local late cutoff, actual Clock In handling, audit writes, and admin endpoints.
- Clarified that `LATE` with a null Clock In is a provisional no-punch-at-check-time state, not a generated Clock In or end-of-day absence classification. Documented the current missed-slot catch-up behavior and its local-date limitation.
- Expanded scale considerations for retention, partitioning/sharding, queue throughput, tenant fairness/isolation, and operations at a hypothetical billion active users; explicitly stated these are not implemented capabilities.
- Updated reviewer scenario notes to distinguish recorded live three-slot and lease-recovery observations from the unverified live forced-retry/manual-recovery scenario. Clarified DST test is fixed-clock automated coverage and the current Postman collection has not had a full CLI run.

### Verification

- `git diff --check` passed. Git emitted existing LF-to-CRLF conversion warnings for the modified scheduler service and `context.md`.
- No tests or live acceptance scenarios were run; this work changed documentation only.

### Decisions and next task

- README describes current behavior and limitations, including no end-of-day `ABSENT` transition and catch-up runs using the current office-local date.
- Next: complete remaining audit write-path coverage, run the current Postman collection, and execute live retry exhaustion followed by manual recovery; keep acceptance claims limited to observed results.

## 2026-12-01 - Live scheduler retry and DST verification

- Rebuilt the four backend images and restarted the stack with `compose.scheduler-review.yaml`. All four backend services became healthy through the gateway; Flyway validated schema version 8 and reported it up to date.
- Created reviewer run 73 for tenant 1 / office 101 with five forced failures. The run reached `FAILED`; its single work item reached attempt 5.
- Called the manual retry endpoint for run 73. It returned `COMPLETED`, with the work item `COMPLETED` at attempt 1. A MySQL check for duplicate attendance employee/day rows for tenant 1 / office 101 / 2026-12-01 returned 0. Flyway V8 reports success=1.
- Reran `..\\gradlew.bat --no-daemon -g ..\\.gradle-user-home test --tests com.innovace.attendance_service.scheduler.service.LateSchedulerDstTest` from `attendance-service`: `BUILD SUCCESSFUL`.
- The live DST date scenario remains impractical to execute against the current wall clock (New York spring-forward date); deterministic scheduler-path coverage used fixed instants immediately before, at, and after 10:00 local on 2026-03-08.
- Updated README status and reviewer instructions with these results. The reviewer-enabled Compose stack remains running with four backend instances.
## 2026-12-01 - Milestone 1 audit completion slice

### Completed

- Created and switched to branch `6-milestone-1-change-log` from a clean `main`; no changes were committed.
- Added transactional outbox capture for admin employee create/update, self-service first-name/last-name/phone changes, single attendance approval/rejection, and queued Clock Out. Employee updates record only changed fields; employee creation records new values against null old values. Clock Out retains the employee actor, `QUEUE_CONSUMER` channel, event timestamp, and punch event correlation ID.
- Added integration coverage for these write paths, tenant isolation across record/actor filters and pagination, employee-create enqueue rollback, and the tenant-backlog latency probe. Extended cleanup for synthetic test rows and serialized shared-database integration tests.
- Updated README with audit behavior, reliability trade-offs, focused test command, and local tenant-backlog measurements. No API routes changed, so Postman request definitions did not need updating.

### Decisions

- Retained the transactional outbox. Business writes and audit enqueue commit atomically; if enqueue fails, the business write rolls back. This protects against accepted unaudited changes but means an outbox write failure can fail the user request. Delivery remains asynchronous, retryable, and query results may lag.
- Added common audit service helpers for future write paths while preserving explicit calls from existing repository, SQL, Kafka, and scheduler paths.
- The local load probe seeds 5,000 synthetic audit rows plus 5,000 pending outbox rows for tenant 2, warms each request path, and compares 20-sample p95 measurements for tenant 1. This is a local regression probe, not production capacity evidence.

### Verification

- Focused Milestone 1 command from the README, selecting employee create/update, single decision, Clock Out, deactivation history, self-service, query filtering, tenant-backlog, 500-row bulk approval, rollback, and punch-consumer tests: `BUILD SUCCESSFUL` (13 tests).
- Tenant-backlog probe in that run: query p95 `46 ms` baseline / `59 ms` loaded; profile-write p95 `67 ms` baseline / `45 ms` loaded. The synthetic load guardrail passed.
- Separate employee create/update plus self-service audit run: `BUILD SUCCESSFUL` (2 integration tests). `git diff --check`: passed.
- Postman CLI collection run was not performed. No live load test or production-scale benchmark was performed.

### Remaining

- The safety-first transactional outbox choice does not satisfy a literal interpretation that logging must never cause a request failure; the chosen rollback behavior is documented.
- The full current Postman collection remains unverified. Scheduler retry/recovery verification remains part of Milestone 2 and is outside this branch's scope.
- Review the uncommitted changes on `6-milestone-1-change-log`; do not commit until the user reviews them.
Additional verification on 2026-12-01: after adding approval as well as rejection assertions and replaying the same Clock Out event to check idempotent audit capture, the selected singleAttendanceDecisionCapturesStatusTransitionAndAdminActor and queuedClockOutAuditUsesEmployeeActorAndQueueConsumerChannel tests passed (BUILD SUCCESSFUL, 2 tests).

Issue tracking update: created GitHub issue [#5: 6-Milestone 1: Complete the tenant-safe change log](https://github.com/alif666/multi-tenant-attendance/issues/5). It is restricted to Milestone 1 change logging; its remaining closeout item is a current end-to-end Postman CLI run.
### Commit session update - 2026-12-01

- User authorized committing the pending Milestone 1 changes on branch `6-milestone-1-change-log`.
- `git diff --check` passed.
- Attempted the README focused Gradle audit checks plus `PunchPersistenceConsumerTest`. Java compilation was up to date, but 10 integration tests failed during Spring context startup because MySQL was unreachable; 3 tests passed. `docker compose ps` confirmed Docker Desktop's Linux engine pipe is unavailable, so the required database services could not be started in this session.
- No fresh end-to-end verification was achieved. Earlier test results in this file remain historical evidence from the prior session.
- Next: start Docker Desktop, rerun the documented focused audit tests, and run the current Postman collection.

## 2026-12-01 - Final audit and Postman verification

### Completed

- Re-ran the documented focused audit integration selections plus `PunchPersistenceConsumerTest` against the live Compose database: `BUILD SUCCESSFUL` (Gradle completed successfully).
- Ran Postman CLI 1.75.0 against the local Compose gateway. The first run exposed that `List Pending` did not set `pending_attendance_id` when the just-created employee clocked in after Dhaka's late cutoff; the subsequent decision request was sent to `/attendance//decision` and returned 404, which previously had no assertion.
- Updated the pending-list script to choose the created employee's pending row when available, otherwise a seeded pending row; added response assertions for single attendance decision and bulk approval.
- Updated `postman/Local.environment.json` defaults to tenant 2 / admin 3 / employee 3 / New York office 201. Updated README to match and to state the current collection outcome.

### Verification

- `postman collection lint "postman/Attendance API.postman_collection.json"`: no issues, 0 errors, 0 warnings.
- `postman environment lint postman/Local.environment.json`: no issues, 0 errors, 0 warnings.
- `postman collection run "postman/Attendance API.postman_collection.json" --environment postman/Local.environment.json --no-report-events --bail`: 20 requests, 0 failed; 6 test scripts, 0 failed; 3 assertions, 0 failed.
- Confirmed four backend containers, Nginx gateway, MySQL, Kafka, and Redis were running during verification.
- Database spot check confirmed queued Clock In/Out timestamps and queue-consumer audit rows were persisted for the test employees. The assignment's DST fixed-clock test and historical scheduler recovery scenarios remain evidenced by earlier runs documented above; they were not repeated in this verification.

### Remaining

- No full unfiltered Gradle suite or new scheduler recovery scenario was run in this session.
- `postman collection run` reports that Postman login is unavailable for publishing run details to Postman cloud; local execution and assertions pass without cloud login.
- `git diff --check` is the final check before committing these documentation and Postman reliability updates.

- Final git diff --check passed; Postman collection and environment lint both passed after the minimal formatting-preserving collection update.
