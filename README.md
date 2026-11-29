# Multi-Tenant Attendance

Implementation of the Engineering Assignment dated 29 Nov: a small multi-tenant attendance service with a cross-path change log and a distributed late-detection scheduler.

> Project status: planning/setup. Replace this section with verified implementation details and exact commands as work progresses. Do not claim a scenario works until it has been run successfully.

## Assignment scope

- **Foundation:** seed tenants, offices, employees, and attendance history; expose attendance and employee APIs; run four backend instances with the database, cache, and queue.
- **Change log:** capture actor-attributed changes across repository writes, bulk SQL, queue consumer, and scheduler; provide tenant-scoped paginated queries.
- **Scheduler:** evaluate lateness in each office's timezone; coordinate work across instances; support retries, recovery, run history, and manual reruns.
- **Tests and submission:** cover concurrency, idempotency, tenant isolation, and timezone behavior; document reproducible reviewer commands.

## Status

| Area | Status | Notes |
|---|---|---|
| Environment and four instances | Not started | |
| Seed data and attendance APIs | Not started | |
| Change log coverage and query API | Not started | |
| Distributed scheduler and recovery | Not started | |
| Automated tests and reviewer triggers | Not started | |

## Prerequisites

To be completed with the chosen implementation stack.

## Run locally

Commands to start the environment, apply migrations, seed data, and run the service will be added here after implementation.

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

List follow-up work beyond the assignment baseline, such as a scheduling UI, tamper-evident audit records, sensitive-field masking, metrics, or load testing.
