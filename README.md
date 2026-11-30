# Multi-Tenant Attendance

Implementation of the Engineering Assignment dated 29 Nov: a small multi-tenant attendance service with a cross-path change log and a distributed late-detection scheduler.

> Project status: foundation and Milestone 0 attendance/employee APIs are implemented. Change log coverage is in progress; the distributed scheduler remains.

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
| Change log coverage and query API | In progress | Employee phone changes, soft deactivation, queued Clock In events, and bulk attendance approvals use the transactional MySQL outbox with retryable delivery; other write paths remain. Admin audit explorer supports tenant and assigned-office scoped filters. |
| Distributed scheduler and recovery | Not started | |
| Automated tests and reviewer triggers | In progress | Focused API and service tests cover Milestone 0; change-log and scheduler scenarios remain. |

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

`PATCH /api/v1/employees/me` does not accept a client correlation ID. The audit layer creates a server-generated UUID operation context and saves a normalized phone-change event to `audit_outbox` in the same transaction as the employee repository save. Employee deactivation uses the same transaction and records `active: true` → `false`; repeating deactivation creates no duplicate event. If either write fails, the request transaction rolls back. Each service instance polls the outbox and claims due events using MySQL row locks with `SKIP LOCKED`; audit insertion and marking the event delivered are one transaction. Thus the response waits for the durable employee-plus-outbox write, while the audit query table may lag briefly. Failed deliveries retry with exponential backoff for at most five attempts; exhausted rows stay visible as `FAILED`. The service exposes a failed-event replay operation. For local operator recovery, inspect `audit_outbox` and reset a selected failed row with:

```sql
UPDATE audit_outbox
SET status = 'PENDING', attempt_count = 0, next_attempt_at_utc = UTC_TIMESTAMP(6), last_error = NULL
WHERE id = <event_id> AND status = 'FAILED';
```

The server-generated operation UUID and actor, role, and channel `HTTP_API` are retained in both the outbox and delivered audit row. Sending the already-normalized phone creates no event. A queued Clock In uses the same transactional outbox: the consumer writes attendance and its audit event atomically, records the employee as actor, sets channel `QUEUE_CONSUMER`, and uses the punch event ID as its correlation ID. Duplicate Clock In deliveries do not create additional audit events. Bulk approval keeps its single tenant- and office-scoped SQL update. It locks and reads eligible pending IDs first, then batch-inserts one `ATTENDANCE` audit event per updated row in the same transaction. Every event uses the approving admin, role `ADMIN`, channel `HTTP_API`, status change `PENDING` → `APPROVED`, and one shared server-generated correlation ID. The endpoint returns after the approval and outbox rows commit; audit log rows appear as the worker delivers them.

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

The verified test suite covers tenant/role checks, profile field restrictions, employee CRUD, attendance decisions, tenant-scoped bulk SQL, punch consumer persistence and Clock In auditing, self-service phone outbox behavior, and bulk approval auditing. The queued Clock In scenario verifies the delivered audit row retains the employee actor, `QUEUE_CONSUMER` channel, and punch event correlation ID. The bulk-audit integration scenario approves 500 records and verifies 500 delivered audit rows with the same admin actor and correlation ID; a separate scenario verifies approval rollback when outbox insertion fails. Outbox behavior tests also cover retry, replay, and concurrent workers claiming distinct events. The HTTP integration test uses the real MySQL schema and consumer; live Kafka delivery was also exercised through the Compose gateway.

The standard Postman collection and environment exports are `postman/Attendance API.postman_collection.json` and `postman/Local.environment.json`. Import both files, then select **Local** as the active environment. The collection includes 14 API requests, request chaining scripts, and collection defaults; environment-specific values can be edited in Postman without adding credentials to Git. Use the same JSON files with the Postman CLI:

```sh
postman collection lint "postman/Attendance API.postman_collection.json"
postman environment lint postman/Local.environment.json
postman collection run "postman/Attendance API.postman_collection.json" --environment postman/Local.environment.json --no-report-events --bail
```

The existing verified run executed the original 13 requests with zero failures. The collection now also queries employee audit history after deactivation; this new request has not yet been run in the Postman CLI. The collection creates a unique test employee and removes it from active service before querying its history. It uses seeded tenant 1 admin employee 1 and office 101 by default; change its variables to test another tenant. Never add real credentials to the collection or environment.

## Tests

The Gradle test command and expected successful result are documented above.

## Reviewer scenarios

Use the Postman collection run above to demonstrate the API flows. For Kafka verification, confirm the created employee's Clock In/Out appears in the admin pending list before approving it, and verify the Clock In audit row identifies that employee with channel `QUEUE_CONSUMER`. For tenant isolation, switch `tenant_id` and `admin_id` to a different seeded tenant and verify the first tenant's employee IDs are returned as not found.

## Design decisions and trade-offs

The phone-change path uses a transactional outbox rather than inserting the audit row synchronously in the request. This makes the audit log eventually consistent by a short polling interval, but keeps delivery failures out of the request after a durable outbox write. The employee update and outbox insertion still fail together if MySQL cannot commit either. Each delivery atomically inserts the immutable audit row and marks the outbox event delivered; `SKIP LOCKED` lets four instances claim different events. Retries use 15, 30, 60, and 120 second delays and stop after five failed attempts. Failed rows remain inspectable and can be replayed. The outbox is not a substitute for a future tenant-scoped audit query API or capture on other legacy write paths.

## Assumptions

- Office hours are 10:00–18:00 in the office timezone, on configured working days. Holidays are out of scope.
- Authentication may be simulated, as allowed by the assignment.
- Any additional assumptions or deliberate simplifications will be listed here.

## Scale considerations

Document how data growth and retention, database and queue load, and tenant isolation would need to evolve around one billion active users. This prototype is not a claim that its local setup supports that production scale.

## Next steps

Implement the complete change log across the now-established legacy write paths, then add the distributed late-detection scheduler. Follow-up work beyond the assignment baseline may include a scheduling UI, tamper-evident audit records, sensitive-field masking, metrics, or load testing.
