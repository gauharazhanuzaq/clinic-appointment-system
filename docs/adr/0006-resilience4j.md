# ADR-0006: Resilience4j circuit breaker, used programmatically

Status: Accepted

## Context
Appointment calls Schedule and Identity synchronously. If one of them hangs, every booking waits for the full timeout and threads pile up.

## Decision
* Both clients use **timeouts** (connect 2 s, read 3 s) and a **Resilience4j circuit breaker** (`schedule`, `identity`): the circuit opens at 50% failures over the last 10 calls (at least 5), stays open for 10 s, then lets 3 probe calls through.
* **Only infrastructure failures count** (timeout, refused connection, 5xx → `ServiceUnavailableException`). A 404 or 409 is a valid business answer and never opens the circuit.
* **Fallbacks are meaningful, not just an error:**
  * Schedule open → immediate 503 `SCHEDULE_CIRCUIT_OPEN`; the booking is `FAILED`, nothing to release.
  * Schedule `release` unavailable → the cancellation is kept and the release is retried later.
  * Identity open → an account verified in the last 30 minutes is still accepted; an unknown one gets 503 `IDENTITY_UNAVAILABLE`; an account Identity said does not exist is never accepted.
* The library is used **directly** (`CircuitBreakerRegistry` bean, `breaker.executeSupplier(...)`) with `resilience4j-micrometer` for metrics, not through annotations.

## Alternatives considered
* **`resilience4j-spring-boot` starter with `@CircuitBreaker`:** less code, but it adds AOP proxies and auto-configuration that must match the exact Spring Boot generation; direct use has fewer moving parts and is easy to unit test.
* **Spring Cloud CircuitBreaker abstraction:** an extra layer for one implementation.
* **Only timeouts and retries:** no fast failure when the dependency is down.

## Consequences
* (+) Fast failure and recovery; state and failure rate are in Prometheus (`resilience4j_circuitbreaker_*`); `CircuitBreakerTest` checks open, half-open and close against a fake server without Docker.
* (−) The Identity fallback can accept an account that was deactivated within the last 30 minutes. The window is configurable (`clinic.resilience.verified-account-ttl-minutes`).
* (−) The cache is in memory: it is lost on restart and is not shared between instances.
