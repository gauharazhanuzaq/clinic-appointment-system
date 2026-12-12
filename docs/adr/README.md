# Architecture Decision Records

One short file per important decision: the situation, the decision, and what it costs us.
The format is *Context → Decision → Alternatives → Consequences*. Status `Accepted` means the code already works this way.

| # | Decision | Status |
|---|---|---|
| [0001](0001-database-per-service.md) | One PostgreSQL database per service | Accepted |
| [0002](0002-kafka-for-state-changes.md) | State changes travel as Kafka events, REST is for queries | Accepted |
| [0003](0003-transactional-outbox.md) | Transactional outbox for publishing events | Accepted |
| [0004](0004-saga-and-compensation.md) | Saga with compensation instead of distributed transactions | Accepted |
| [0005](0005-jwt-and-internal-token.md) | JWT checked at the gateway and again in each service; internal token for `/internal` | Accepted |
| [0006](0006-resilience4j.md) | Resilience4j circuit breaker, used programmatically | Accepted |
| [0007](0007-api-versioning.md) | `/api/v1` prefix, old paths kept as an alias | Accepted |
| [0008](0008-consumer-retry-and-dlt.md) | Retry then dead-letter topic on every consumer, idempotent handlers | Accepted |

To add a decision: copy the last file, increase the number, fill in the four sections, add a row here. Do not edit an accepted ADR when the decision changes; write a new one that says "supersedes 000X".
