# ADR-0001: One PostgreSQL database per service

Status: Accepted

## Context
Four services own different data (users, appointments, schedules and slots, notifications). The course requires independent services. We run one PostgreSQL container locally to keep Docker Compose light.

## Decision
Each service has its **own database** on the shared server: `identity_db`, `appointment_db`, `schedule_db`, `notification_db` (created by `infra/postgres/init-databases.sql`) and its own schema, managed by Flyway migrations. Other services' data is referenced **by id only**; there are no cross-database foreign keys and no service connects to another service's database. Data from another service comes through REST (`/internal/**`) or Kafka events.

## Alternatives considered
* **One shared database and schema:** simpler joins and transactions, but any schema change can break another team's service, and the services stop being independently deployable.
* **A separate PostgreSQL container per service:** the strongest isolation, but four database containers use a lot of memory on a student laptop. One server with four databases gives the same logical isolation.

## Consequences
* (+) A team can change its tables without coordinating; a migration cannot break another service.
* (+) The boundary is enforced: reading another service's data requires an API.
* (−) No joins across services and no cross-service transaction: a booking checks the slot and the doctor through REST and stores only their ids. This is why we need a saga ([ADR-0004](0004-saga-and-compensation.md)).
* (−) Stored ids can become stale (a deleted doctor). We accept this and verify the ids when the appointment is created.
* (−) One server is a single point of failure locally; production would use separate servers.
