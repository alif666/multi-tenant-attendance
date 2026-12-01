# Multi-Tenant Attendance

Implementation of the Engineering Assignment dated 29 Nov: a small multi-tenant attendance service with a cross-path change log and a distributed late-detection scheduler.

> Project status: foundation and attendance APIs are implemented. Milestone 1 change-log paths, tenant-scoped queries, and focused regression checks are implemented; the local backlog probe is not a production capacity benchmark. Scheduler implementation and recovery controls are present, with verification status listed below. This is an assignment prototype, not a production-scale service.

## Run locally

Requirements: Docker Desktop with Docker Compose v2, Node.js 20.9 or newer, and npm. Clone the repository before following these steps.

### 1. Run the backend

Open a terminal in the repository root and create the local environment file from the committed sample:

```sh
cp .env.example .env
```

In PowerShell, use `Copy-Item .env.example .env`. The sample password is for local development only; `.env` is ignored by Git.

Start MySQL, Redis, Kafka, all four backend instances, and the Nginx gateway:

```sh
docker compose up --build -d
```

On the first run, Docker downloads the required images and builds the backend image. Wait for startup and confirm `http://localhost:8080/actuator/health` returns `UP`.

### 2. Run the frontend

Keep the backend running. Open a second terminal in the repository root, then run:

```sh
cd attendance-client
npm install
npm run dev
```

Open `http://localhost:3000`. The frontend sends API requests to the backend at `http://localhost:8080` by default. The Postman collection and environment in `postman/` can be used to check the API without the frontend.

### Stop the backend

From the repository root, run `docker compose down` to stop the services while keeping the database volume. Run `docker compose down -v` to remove the local database volume too.

## Assignment scope

- **Foundation:** seed tenants, offices, employees, and attendance history; expose attendance and employee APIs; run four backend instances with the database, cache, and queue.
- **Change log:** capture actor-attributed changes across repository writes, bulk SQL, queue consumer, and scheduler; provide tenant-scoped paginated queries.
- **Scheduler:** evaluate lateness in each office's timezone; coordinate work across instances; support retries, recovery, run history, and manual reruns.
- **Tests and submission:** cover concurrency, idempotency, tenant isolation, and timezone behavior; document reproducible reviewer commands.

## Status

| Area | Status | Notes |
|---|---|---|
| Environment and four instances | Done | Docker Compose starts MySQL, Redis, Kafka, four Spring Boot instances, and an Nginx gateway. |
| Seed data and attendance APIs | Done | Feature-driven employee and attendance APIs use tenant-scoped identity headers; punches persist through Kafka. |
| Change log coverage and query API | Implemented with a safety-first outbox trade-off | Employee create/update/deactivation, self-service changes, single/bulk attendance decisions, queued Clock In/Out, and scheduler updates use the transactional MySQL outbox. Admin audit explorer supports tenant and assigned-office scoped filters. |
| Distributed scheduler and recovery | Verified | Durable office/date work, claims, retries, tenant-scoped APIs, and local reviewer controls are implemented. Three scheduled runs, lease-owner recovery, and forced retry exhaustion followed by manual recovery have been observed live. |
| Automated tests and reviewer triggers | Verified | Reviewer steps are documented below. The live retry/manual-recovery scenario and focused fixed-clock DST cutoff test passed. |

## Prerequisites

- Docker Desktop with Docker Compose v2.
- Java 21 is used to build the backend image; Docker downloads the build and runtime images on first start.

## Run locally

From the repository root, start the complete local environment with one command:

```sh
docker compose up --build -d
```

This starts MySQL 8.4, Redis 7.4, single-node Kafka 3.9, four backend instances, and an Nginx gateway. The API is available at `http://localhost:8080`; the health endpoint is `http://localhost:8080/actuator/health`. Flyway applies the schema and seed migrations automatically as the backend starts. MySQL is published only on host loopback at `127.0.0.1:3306` for local database clients; Redis and Kafka are available to the application on the Compose network and are not published to host ports.

For an IDE database connection, use MySQL at `localhost:3306`, database `attendance`, user `root`, and the password configured as `MYSQL_ROOT_PASSWORD` in the ignored root `.env` file.

To run the backend from an IDE, start only its dependencies with `docker compose up -d mysql redis kafka`, then set `SPRING_KAFKA_BOOTSTRAP_SERVERS=localhost:9092` in the IDE run configuration. Kafka exposes a loopback-only host listener for the IDE and keeps `kafka:9092` for backend containers. Port `8080` must be free for the IDE app; the full Compose stack's gateway uses it.

Inspect the running services with:

```sh
docker compose ps
```

Stop the services while retaining the MySQL volume with:

```sh
docker compose down
```

The seed currently creates three tenants, five offices in five timezones, Monday-to-Friday schedules, 1,000 employees, one admin employee per office, and attendance rows with sample coordinates for the configured office workdays in the last seven calendar days. Seed timestamps are UTC fixture values; office-local time conversion belongs in the attendance API and scheduler logic.

## Distributed late-detection scheduler

Each backend has a UTC cron tick every 15 minutes and a worker tick every five seconds. The cron materializes a durable run per tenant and slot, then creates one work item per tenant/office/local work date. MySQL's unique keys prevent duplicate runs/items; workers claim items in short transactions using `FOR UPDATE SKIP LOCKED`, a two-minute lease, and an instance identifier. If a worker stops, another can reclaim its expired lease. Work attempts are bounded at five, with retry delays of 15, 30, 60, and 120 seconds. Run and per-office item history is stored in `late_scheduler_runs` and `late_scheduler_work`.

For each item, the worker checks the configured office working day and evaluates the current instant in that office's IANA timezone against its configured `late_after_local_time` (seed default 10:00). At or before the cutoff, no late mark is made; after it, active employees without a Clock In receive an attendance row with `status=LATE` and a null `clock_in_at_utc`. The scheduler does not invent a Clock In time. If a Clock In arrives later, the queue consumer records its actual UTC timestamp and location on that attendance record and changes it to `PENDING` for review. A worker run after cutoff can mark a person late; this does not by itself establish whether they will remain absent for the whole day. There is no end-of-day `ABSENT` transition in this prototype.

Late marks and scheduler audit-outbox events are written transactionally with the work item. Attendance uniqueness by tenant, employee, and work date prevents a second attendance row for repeat checks. The admin endpoints under `/api/v1/scheduler/late-detection` expose job metadata, visible run history/details, manual runs, and retry of failed items. The admin client has a Late detection page. Access is limited by tenant and assigned office. A failure/pause review endpoint is available only in `local` and `test` profiles.

**Catch-up limitation:** missed 15-minute slots are materialized from the last persisted slot, but each created run's work date is calculated from the office's current local date when materialization happens. Thus catch-up recreates missed slot records and checks the current office date; it does not replay each slot against a historical office date. Holidays are out of scope. Working-day schedules are the source of truth.

## Milestone 0 API

All API routes use the simulated identity headers `X-Tenant-Id`, `X-Actor-Id`, and `X-Actor-Role` (`EMPLOYEE` or `ADMIN`). The actor must exist in the specified tenant. `ADMIN` additionally requires an office-admin assignment, and admin operations are limited to assigned offices. This is an assignment-only simulation, not production authentication.

| Method and route | Access | Behavior |
|---|---|---|
| `GET /api/v1/employees` | Admin | List employees in the admin's assigned offices. |
| `GET /api/v1/employees/{employeeId}` | Admin | Read an employee in the same tenant and an assigned office. |
| `POST /api/v1/employees` | Admin | Create an employee in an assigned office. |
| `PUT /api/v1/employees/{employeeId}` | Admin | Update employee details in an assigned office. |
| `DELETE /api/v1/employees/{employeeId}` | Admin | Deactivate the employee (`active=false`) while retaining FK-linked attendance history. |
| `GET /api/v1/employees/me` | Employee | Read the current employee profile. |
| `PATCH /api/v1/employees/me` | Employee | Edit only `firstName`, `lastName`, and `phone`; other fields are rejected. |
| `POST /api/v1/attendance/clock-in` | Employee | Queue a Clock In with server UTC time and location; returns `202` with `QUEUED`. |
| `POST /api/v1/attendance/clock-out` | Employee | Queue a Clock Out with server UTC time and location; returns `202` with `QUEUED`. |
| `GET /api/v1/attendance/pending` | Admin | List pending entries for assigned offices. |
| `PATCH /api/v1/attendance/{attendanceId}/decision` | Admin | Approve or reject one pending entry with `{"decision":"APPROVED"}` or `{"decision":"REJECTED"}`. |
| `POST /api/v1/attendance/bulk-approve` | Admin | Approve selected pending entries using one tenant- and office-scoped SQL update; returns the updated count. |

Code is organized by feature. Each feature keeps its service interface in `service`, its `<Feature>ServiceImpl` in `service/impl`, and separate request/response DTOs. Punch events are keyed by employee and office-local work date so Clock In/Out order is preserved; the Kafka consumer idempotently persists them to the UTC attendance schema.

`PATCH /api/v1/employees/me` does not accept a client correlation ID. HTTP operations receive a server-generated UUID correlation ID. Employee creation records the new field values with null old values; admin updates record only changed fields with old/new values; employee deactivation records `active: true` → `false` and repeated deactivation creates no duplicate event. Self-service edits to first name, last name, and phone record old/new values with the employee actor. These events are inserted into `audit_outbox` in the same transaction as the employee repository save. Single attendance decisions similarly capture `PENDING` → `APPROVED` or `REJECTED`; bulk approval retains its single tenant- and office-scoped SQL update and writes one audit event per row under one shared correlation ID. The queued punch consumer persists Clock In and Clock Out and their corresponding audit event in the same transaction. Both punch events retain the employee actor, use `QUEUE_CONSUMER`, and use the punch event ID as correlation ID. Duplicate punch delivery does not create a duplicate audit event. If a business write or its durable audit enqueue fails, the transaction rolls back; the API therefore favors complete audit history over accepting an unaudited change. The request waits for the business-plus-outbox commit, while the audit query table may lag briefly. Each service instance polls and claims due outbox events using MySQL row locks with `SKIP LOCKED`; audit insertion and marking the event delivered are one transaction. Failed deliveries retry with exponential backoff for at most five attempts; exhausted rows stay visible as `FAILED`. The service exposes a failed-event replay operation. For local operator recovery, inspect `audit_outbox` and reset a selected failed row with:

```sql
UPDATE audit_outbox
SET status = 'PENDING', attempt_count = 0, next_attempt_at_utc = UTC_TIMESTAMP(6), last_error = NULL
WHERE id = <event_id> AND status = 'FAILED';
```

Audit entries are append-only through application behavior. The transactional outbox ensures that an accepted business write cannot commit without its corresponding durable audit event; it does not promise that every request succeeds if the outbox cannot be written. Audit log delivery is asynchronous and retryable, so query results can lag the committed business change.

Audit capture uses shared service helpers for consistent old/new payloads, actor metadata, and operation correlation. A new write path still needs an explicit audit call inside its existing transaction; the raw SQL, Kafka, and scheduler paths keep their specialized persistence and capture calls.

`GET /api/v1/audit` is admin-only and tenant-scoped. Optional filters are `entityType` (`EMPLOYEE` or `ATTENDANCE`), `recordId`, `actorId`, `fromUtc`, and `toUtc`, with `page` (default `0`) and `size` (default `20`, maximum `100`). UTC time filtering includes `fromUtc` and excludes `toUtc`; results are newest-first. Every result is restricted to an employee or attendance record in one of the admin's assigned offices. Supplying an employee entity and record ID preserves the employee-history behavior: an employee outside the tenant or assigned offices returns not found, and inactive employees remain queryable. The response includes `items` and pagination totals; each item's `changedFields` is a JSON string with old/new values. The query table can lag until the outbox worker delivers a change.

The admin client includes an **Audit log** navigation section with entity, record, actor, and date/time filters, pagination, refresh, loading, empty, and error states. Date/time controls accept the viewer's local time and convert it to UTC for filtering; event times show both local time and the stored UTC value. **Audit history** on an employee row opens the explorer with that employee preselected. The API remains the security boundary and does not accept a tenant filter from the client.

## Client checks

From `attendance-client`, run the frontend checks with:

```sh
npm run lint
npm run typecheck
npm run build
```

The admin Audit log page supports employee and attendance filters, actor ID, record ID, UTC date range filtering, pagination, and assigned-office scoped results. Employee rows link to history for that record.

## Tests and Postman

Start the Compose dependencies before running the backend tests:

```sh
docker compose up --build -d
cd attendance-service
.\gradlew.bat test
```

The backend audit integration tests cover employee create/update, self-service profile edits, deactivation history, individual decisions, bulk approval, queued Clock In/Out, tenant filtering, and transactional rollback when audit enqueue fails. A tenant-isolation probe seeds 5,000 synthetic audit rows and 5,000 pending outbox rows for tenant 2, then compares warmed tenant 1 query and profile-write request p95 latency before and after the backlog. Its guardrail is no more than 5× baseline or 100 ms above baseline, whichever is larger. One local run measured query p95 at 46 ms baseline and 59 ms under backlog, and profile-write p95 at 67 ms baseline and 45 ms under backlog. The probe uses three warm-up requests and 20 samples per phase on the local integration stack; it is a regression check, not a production capacity benchmark. Run the focused audit coverage with:

```powershell
cd attendance-service
$env:GRADLE_USER_HOME = "$PWD\.gradle-user-home"
.\gradlew.bat test --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.adminEmployeeCreateAndUpdateCaptureChangedFieldsAndActor --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.singleAttendanceDecisionCapturesStatusTransitionAndAdminActor --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.queuedClockOutAuditUsesEmployeeActorAndQueueConsumerChannel --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.deactivationAuditRemainsQueryableAndTenantScoped --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.selfPhoneChangesAreAuditedAtomicallyAndOnlyWhenTheNormalizedValueChanges --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.auditExplorerFiltersPaginateAndRespectAssignedOfficeScope --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.tenantTwoAuditBacklogDoesNotLeakOrMateriallySlowTenantOneRequests --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.bulkApprovingFiveHundredRecordsCreatesActorAttributedAuditRowsWithSharedCorrelation --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.bulkApprovalAndAuditEnqueueRollBackTogetherWhenOutboxInsertFails --tests com.innovace.attendance_service.AttendanceApiIntegrationTest.employeeCreateAndAuditEnqueueRollBackTogetherWhenOutboxInsertFails
```

The focused integration command above covers the API and outbox scenarios. Run the separate Kafka consumer unit tests with:

```powershell
cd attendance-service
$env:GRADLE_USER_HOME = "$PWD\.gradle-user-home"
.\gradlew.bat test --tests com.innovace.attendance_service.attendance.consumer.PunchPersistenceConsumerTest
```

The standard Postman collection and environment exports are `postman/Attendance API.postman_collection.json` and `postman/Local.environment.json`. Import both files, then select **Local** as the active environment. The collection includes 14 API requests, request chaining scripts, and collection defaults; environment-specific values can be edited in Postman without adding credentials to Git. Use the same JSON files with the Postman CLI:

```sh
postman collection lint "postman/Attendance API.postman_collection.json"
postman environment lint postman/Local.environment.json
postman collection run "postman/Attendance API.postman_collection.json" --environment postman/Local.environment.json --no-report-events --bail
```

The current collection linted cleanly and completed all 20 requests with zero failures using Postman CLI 1.75.0 against the local Compose stack. It creates a unique test employee and deactivates it before querying its history. The Local environment defaults to seeded tenant 2 admin employee 3 and New York office 201; the pending-list script selects a seeded pending record if the test employee clocks in after the office's late cutoff. Change the environment values to test another tenant. Never add real credentials to the collection or environment.

## Tests

The Gradle test command and expected successful result are documented above.

## Reviewer scenarios

The Postman collection includes **Create Local Scheduler Review Run**. The matching review endpoint is available only when Spring's `local` or `test` profile is active. Start the local stack with that endpoint enabled:

```powershell
docker compose -f compose.yaml -f compose.scheduler-review.yaml up --build -d
```

Use the Postman **Local** environment (`tenant_id=2`, `admin_id=3`, `office_id=201`). The review endpoint creates a durable run for an office assigned to that admin. `forcedFailures` and `pauseFirstAttemptSeconds` are stored with the run so any of the four workers can execute the scenario. Both controls are restricted to 5 failures and a 90-second pause, and the endpoint is absent from the default profile.

### Three scheduled runs across four instances

Keep all four backend services running and wait for three 15-minute scheduled slots. From a fresh slot baseline, this takes about 30 minutes. Query the run and item ledgers:

```sql
SELECT scheduled_at_utc, tenant_id, status, total_items, completed_items, failed_items, instances
FROM late_scheduler_runs
WHERE trigger_type = 'SCHEDULED'
ORDER BY scheduled_at_utc DESC, tenant_id DESC
LIMIT 12;

SELECT r.scheduled_at_utc, w.tenant_id, w.office_id, w.work_date,
       w.status, w.attempt_count, w.lease_owner
FROM late_scheduler_runs r
JOIN late_scheduler_work w ON w.run_id = r.id
WHERE r.trigger_type = 'SCHEDULED'
ORDER BY r.scheduled_at_utc DESC, w.tenant_id, w.office_id
LIMIT 30;

SELECT tenant_id, employee_id, work_date, COUNT(*)
FROM attendance_records
GROUP BY tenant_id, employee_id, work_date
HAVING COUNT(*) > 1;
```

Recorded live verification in `context.md` reports three scheduled slots completed all five seeded office work units without duplicate attendance. The query above is the reviewer reproduction; confirm each slot has five completed units, each office appears once, and the duplicate query returns no rows. The `instances` JSON identifies workers that participated, but does not prove all four workers participated in every slot. Confirm all four `backend-*` services are up with `docker compose ps`.

### Stop one instance during a claimed item

In Postman, set `scheduler_forced_failures` to `0` and `scheduler_pause_seconds` to `90`, then send **Create Local Scheduler Review Run**. Poll **Get Late Scheduler Run** until its item is `CLAIMED`; note `lease_owner` and `lease_until_utc`. The owner prefix is the container hostname. Map it to a Compose service and stop it:

```powershell
1..4 | ForEach-Object {
  $service = "backend-$_"
  $container = (docker compose ps -q $service).Trim()
  "${service}: $(docker exec $container hostname)"
}
docker compose stop backend-N
```

Replace `backend-N` with the service whose hostname matches `lease_owner`. After the lease expires (120 seconds), poll the run detail until another instance owns the item or it completes. Expected: the run finishes `COMPLETED`, the item shows `attempt_count` 2 or higher, and the run's `instances` list includes both owners. This recovery outcome has been observed live previously, as recorded in `context.md`. Restore the stopped worker with `docker compose start backend-N`.

### Exhaust retries, then recover manually

Set `scheduler_forced_failures` to `5` and `scheduler_pause_seconds` to `0`, then send **Create Local Scheduler Review Run**. The shared run counter forces all five attempts to fail across any workers; retries wait 15, 30, 60, and 120 seconds. Poll **Get Late Scheduler Run** until it reports `FAILED` (about four minutes). Send **Retry Failed Scheduler Items** for that run, then poll until it reports `COMPLETED`. The injected failures are exhausted before the manual retry, so the completed work is not failed again. This sequence was verified live on run 73: it reached `FAILED` at attempt 5, then completed after manual retry at attempt 1. The attendance uniqueness query for tenant 1, office 101, and 2026-12-01 returned zero duplicate employee/day rows.

### DST cutoff

Run the focused scheduler-path test with its fixed New York spring-forward clock. It checks the configured 10:00 local cutoff just before, exactly at, and just after the transition-day cutoff. `LateSchedulerDstTest` passed; this is automated fixed-clock coverage, not a live Compose DST run:

```powershell
cd attendance-service
.\gradlew.bat test --tests com.innovace.attendance_service.scheduler.service.LateSchedulerDstTest
```

For the existing API/Postman flows, use the collection run above. For Kafka verification, confirm the created employee's Clock In/Out appears in the admin pending list before approving it, and verify the Clock In audit row identifies that employee with channel `QUEUE_CONSUMER`. For tenant isolation, switch `tenant_id` and `admin_id` to another seeded tenant and confirm the first tenant's employee IDs return not found.

## Design decisions and trade-offs

Audit capture adds an outbox insert to the business transaction. This adds database work to the request and makes the log eventually consistent by a short polling interval; it favors durability because a business change rolls back if the outbox insert fails. Each delivery atomically inserts the immutable audit row and marks the outbox event delivered; tenant-prefixed indexes and `SKIP LOCKED` let workers claim distinct events. Retries use 15, 30, 60, and 120 second delays and stop after five failed attempts. Failed rows remain inspectable and can be replayed. The local tenant-load probe reports measured p95 deltas under its synthetic conditions; it does not establish production latency or capacity.

The scheduler uses MySQL as the durable coordination point so any healthy backend can claim pending or expired work. A claim is exclusive while its lease is valid; processing and attendance/audit writes share a transaction. If processing takes longer than the lease, another worker may reclaim the item, so transactional attendance uniqueness and status checks provide the final duplicate protection. A stopped worker can delay recovery until the lease expires.

## Assumptions

- Office hours are 10:00–18:00 in the office timezone, on configured working days. Holidays are out of scope.
- The scheduler uses each office's configured `late_after_local_time` cutoff (seeded as 10:00); it does not infer a Clock In timestamp. `LATE` with a null Clock In means no punch was present when checked after cutoff. End-of-day absence classification is not implemented.
- Scheduled slots are UTC quarter-hours. Office local date is derived at run creation; missed-slot catch-up currently uses the current local date rather than each missed slot's historical date.
- Authentication may be simulated, as allowed by the assignment.

## Scale considerations

The local deployment has one MySQL database, one Kafka broker, one Redis instance, four application containers, and a small synthetic seed. It has not been load-tested and does not support a claim of one billion active users. At that scale, the architecture would need at least:

- **Data growth and retention:** partition attendance and audit data by time and tenant/shard; define retention, archival, and deletion policies; move old audit history to cheaper immutable storage while preserving indexed retrieval. Keep hot attendance indexes narrow and plan archival before partitions approach operational limits.
- **Database capacity:** shard tenants across database clusters, route each tenant consistently, use replicas for read-heavy history queries, and isolate high-volume tenants onto dedicated capacity. Run schema changes and backfills shard by shard. Avoid a single global database as the write bottleneck.
- **Queue and worker load:** partition punch events by tenant/employee key to preserve ordering, scale consumers by partition count, monitor lag, and use bounded retries plus a dead-letter/replay path. Scheduler work should be partitioned by tenant/office ranges with database claims scoped to those partitions; a single scheduler table/index would itself need sharding or partitioning.
- **Tenant isolation and fairness:** carry tenant identity in every key and query, enforce it at routing and storage boundaries, test cross-tenant access continuously, and apply per-tenant quotas, concurrency limits, and separate queues/capacity so one noisy tenant cannot starve others.
- **Operations:** deploy across multiple regions with explicit data residency and failover policy, monitor per-tenant latency/error/queue-lag/claim-age metrics, and test restore, resharding, and regional recovery. Keep identity/authentication production-grade instead of simulated headers.

These are design directions, not implemented or measured capabilities of this prototype.

## Next steps

The Milestone 1 write paths, tenant-scoped query API, focused audit tests, and local tenant-backlog probe are implemented. The full current Postman collection has not been rerun end-to-end. The transactional outbox is intentionally safety-first: a failed durable enqueue rolls back the business change, so the API does not accept an unaudited write. The scheduler's live retry-exhaustion/manual-recovery scenario remains a separate Milestone 2 verification item. Follow-up work beyond the assignment baseline may include end-of-day absence classification, historical-date catch-up, tamper-evident audit records, sensitive-field masking, metrics, and production-scale load testing.
