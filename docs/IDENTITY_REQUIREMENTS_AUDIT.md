# Requirements audit — Identity / Security Lead

Status: source review only. `Implemented` means code/config/test source exists, NOT verified execution. Scope is the uploaded project and course requirements sections 3, 4, 6.2.

| Requirement | Status | Evidence / remaining action |
|---|---|---|
| 2 JPA entities and 1:N | Implemented | UserAccount, LoginRecord, V2 migration. |
| 6 REST endpoints | Implemented | 6 distinct public operations, not counting aliases or internal endpoints. |
| Paged + filtered search | Implemented | GET /api/v1/users; role, active, q, page, size. |
| Domain rule + test | Implemented | Doctor specialization, inactive account login restriction; UserAccountTest. |
| Layering and mapping | Partial | Controller, service, entity, repositories and DTO mapper distinct; original flat user package retained, no separate pure domain/persistence models. |
| Java 21 / Maven / Spring Boot 3.x | Partial / team | Java 21 and multi-module Maven; original parent Boot 4.2.0 does not meet 3.x. |
| dev/test/docker, typed config | Partial | Profiles and typed IdentityProperties for security, Spring typed datasource/server settings; other modules still need coordination. |
| No secrets | Partial | Identity signing key and internal credential from env, admin from env. Demo placeholders only; original Git history not audited and other services retain defaults. |
| Constructor injection | Implemented | Identity services and configuration; conditional bean in schedule already exists / conditional downstream filter. |
| /api/v1, status/Location | Implemented for Identity | Legacy aliases retained; other service routes still unversioned. |
| DTO validation, shared error format | Implemented in source | Common advice and shared security responses; invalid/forbidden tests. |
| OpenAPI / aggregated Swagger | Partial / team | Identity security scheme and springdoc; aggregated UI missing; richer examples outstanding. |
| HTTP collection | Partial / team | Identity scenario added, full team demo not prepared here. |
| PostgreSQL, Flyway, ddl-auto validate | Implemented in source | V1 and V2, no schema auto-creation. No static seed migration; admin uses env bootstrap instead. |
| Transactions, no list N+1 | Implemented in source | Transaction boundaries; page users and login records separately; no lazy associations serialized. |
| Optimistic locking | Implemented in Identity | UserAccount @Version; double booking belongs to Appointment/Schedule. |
| Value objects / context map / glossary | Partial / team | Identity aggregate rules; domain-specific value objects not needed for simple credentials but team architecture docs incomplete. |
| REST timeouts + circuit breaker | Partial / team | Existing 2s/3s clients preserved; no Resilience4j added; team needs at least one circuit breaker + fallback. |
| Kafka topics / DLT / compensation | Team | Identity is not producer/consumer, no Kafka test needed for Identity. Existing team flow not run. |
| JWT issue / BCrypt / 3 roles | Implemented in source | HS256, password hashing, env ADMIN bootstrap. |
| Each service validates token | Implemented in source | Identity Spring Security; shared servlet filter in the other three; all internal calls use separate bearer. |
| Gateway missing/invalid JWT | Implemented in source | Exact public auth exceptions; business routes protected, header sanitization; test source added. |
| Roles, @PreAuthorize, ownership | Implemented in source | Identity method security; Appointment existing ownership checks; Schedule ownership extended. Other services use shared filter rather than annotations. |
| CORS | Implemented in source | Identity and gateway use named env origin; run browser preflight to verify. |
| Mockito unit tests | Added, not run | IdentityServiceTest, UserAccountTest (domain pure), JwtTokensTest. |
| @WebMvcTest 401/403 | Added, not run | IdentityControllerTest. |
| PostgreSQL Testcontainers | Added, not run | IdentityPostgresTest. |
| Multi-stage Dockerfile | Implemented in source | Original Identity Dockerfile, curl installed for healthcheck. |
| Compose fresh clone | Unverified / team | Appointment startup configuration and missing package declaration corrected; Prometheus absent, other service readiness and images unverified. |
| Actuator, metrics, logs | Partial | Identity readiness includes db; custom login counter, structured logs with correlation id; no Prometheus scrape server in original compose. |
| Contribution / PR / tag / defence | Not assessable | Original ownership in TEAM.md; student must review changes, commit own work, PR review and demonstrate. No Git history changes generated. |

Validation environment: Java 21 available. Maven and Docker unavailable; Maven Central DNS lookup fails. Do not treat static checks as a successful build. Run `mvn -pl identity-service -am verify` with Docker first, then `mvn verify`, then full Compose demo. Any compile errors must be fixed against the team-approved parent version.
