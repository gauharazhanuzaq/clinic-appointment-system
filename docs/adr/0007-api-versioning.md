# ADR-0007: `/api/v1` prefix, old paths kept as an alias

Status: Accepted

## Context
The first version of the API used `/api/appointments`, `/api/rooms` and so on. An incompatible change later would break existing clients, and one service (Notification) already used `/api/v1`.

## Decision
* The public API is versioned in the path: **`/api/v1/...`** in all services.
* Controllers map both paths, `@RequestMapping({"/api/v1/appointments", "/api/appointments"})`, so the old URLs keep working. New clients and the docs use `/api/v1`; the old paths are *legacy* and may be removed in a later version.
* The gateway routes both prefixes. The role rules in the gateway and in `DownstreamSecurityFilter` treat `/api/v1/x` exactly like `/api/x`.
* `/internal/**` is **not** versioned: it is private to our services and changes together with them.
* `POST` that creates a resource answers `201 Created` with a `Location` header (`/api/v1/appointments/42`).
* A breaking change later means a new `/api/v2` next to `/api/v1`.

## Alternatives considered
* **Header or media-type versioning:** cleaner URLs, but harder to try in a browser or in Swagger.
* **Rename without an alias:** simpler code, but it breaks every existing client, test and `.http` file at once.

## Consequences
* (+) Clients can adopt `/api/v1` at their own pace; Swagger shows both.
* (−) Every endpoint exists twice; the path rules must be normalized in two places (gateway and `common`). `AppointmentSecurityTest` checks both paths.
