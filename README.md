# Multi-Tenant Attendance

Implementation of the Engineering Assignment dated 29 Nov: a small multi-tenant attendance service with a cross-path change log and a distributed late-detection scheduler.

> Project status: foundation environment and database seed are in place. Attendance APIs, change logging, and the distributed scheduler remain to be implemented.

## Assignment scope

- **Foundation:** seed tenants, offices, employees, and attendance history; expose attendance and employee APIs; run four backend instances with the database, cache, and queue.
- **Change log:** capture actor-attributed changes across repository writes, bulk SQL, queue consumer, and scheduler; provide tenant-scoped paginated queries.
- **Scheduler:** evaluate lateness in each office's timezone; coordinate work across instances; support retries, recovery, run history, and manual reruns.
- **Tests and submission:** cover concurrency, idempotency, tenant isolation, and timezone behavior; document reproducible reviewer commands.

## Status

| Area | Status | Notes |
|---|---|---|
| Environment and four instances | Done | Docker Compose starts MySQL, Redis, Kafka, four Spring Boot instances, and an Nginx gateway. |
| Seed data and attendance APIs | In progress | Flyway creates the tenant-safe schema and seeds the foundation dataset; APIs are not started. |
| Change log coverage and query API | Not started | |
| Distributed scheduler and recovery | Not started | |
| Automated tests and reviewer triggers | Not started | |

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

Inspect the running services with:

```sh
docker compose ps
```

Stop the services while retaining the MySQL volume with:

```sh
docker compose down
```

The seed currently creates three tenants, five offices in five timezones, Monday-to-Friday schedules, 1,000 employees, one admin employee per office, and attendance rows with sample coordinates for the configured office workdays in the last seven calendar days. Seed timestamps are UTC fixture values; office-local time conversion belongs in the attendance API and scheduler logic.

## Tests

Exact test commands and expected results will be added here after implementation.

## Reviewer scenarios

Document exact commands or API calls for each required acceptance check, including expected output, once implemented.

## Design decisions and trade-offs

Document the change-log capture/delivery design and its latency versus durability trade-off; tenant isolation; scheduler work ownership, failover, retries, and idempotency; timezone and DST handling; and why these choices fit a legacy multi-tenant system.

## Assumptions

- Office hours are 10:00–18:00 in the office timezone, on configured working days. Holidays are out of scope.
- Authentication may be simulated, as allowed by the assignment.
- Any additional assumptions or deliberate simplifications will be listed here.

## Scale considerations

Document how data growth and retention, database and queue load, and tenant isolation would need to evolve around one billion active users. This prototype is not a claim that its local setup supports that production scale.

## Next steps

Implement tenant-scoped attendance and employee APIs, then add change logging and the distributed late-detection scheduler. Follow-up work beyond the assignment baseline may include a scheduling UI, tamper-evident audit records, sensitive-field masking, metrics, or load testing.
