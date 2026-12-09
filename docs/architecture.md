# Architecture — SarkariFit AI

## Architectural Style

SarkariFit AI is built as a **modular monolith** in a single Spring Boot (Java 21) application using **package-by-feature** boundaries under `com.sarkarifit`:

- Implemented in `v0.1.0`:
  - `com.sarkarifit.config` — Typed configuration (`AppProperties`), UTC `ClockConfig`, `OpenApiConfig`.
  - `com.sarkarifit.common` — Shared REST health check (`HealthController`, `HealthService`, `HealthResponse`), pagination envelope (`PageResponse`), RFC 9457 error handling (`GlobalExceptionHandler`, `ApiErrorCode`, `SarkariFitException`), request correlation filter (`CorrelationIdFilter`), and baseline `SystemMetadataEntity`.
- Planned feature packages (added incrementally per milestone):
  - `auth`, `user`, `profile`, `recruitment`, `document`, `ai`, `eligibility`, `recommendation`, `discovery`, `notification`, `tracker`, `admin`, `storage`.

## Key Design Decisions (v0.1.0)

1. **Spring Boot `3.5.16` + Java 21:** Chosen for long-term Java 21 support and compatibility with Spring AI `1.0.x` in upcoming extraction and RAG milestones (`v0.6.0`, `v0.9.0`).
2. **PostgreSQL 16 + `pgvector` (`pgvector/pgvector:pg16`):** Single database engine for relational transactional state and future vector embeddings, avoiding separate vector infrastructure.
3. **Flyway Governance + Hibernate `ddl-auto=validate`:** All schema changes are authored as forward-only SQL migrations in `src/main/resources/db/migration`. Hibernate validates entity mappings at startup without mutating schemas.
4. **UTC Clock Injection:** A centralized `Clock.systemUTC()` bean ensures deterministic testing of timestamps and future age/eligibility cutoff rules.
5. **RFC 9457 Problem Details + Sanitized Errors:** All errors return consistent `application/problem+json` payloads with machine-readable `errorCode`, UTC `timestamp`, and `requestId` correlation, never exposing stack traces or internal exception details.
6. **Profile Separation & Fail-Fast Secrets:** `application.yml` and `application-prod.yml` require externalized database credentials with no hardcoded passwords. `application-local.yml` supports `optional:file:.env[.properties]` for developer ergonomics.
7. **Docker-First Multi-Stage Backend Build:** `backend/Dockerfile` builds with Maven Wrapper + JDK 21 and runs as a non-root user on JRE 21 with an explicit readiness healthcheck.
