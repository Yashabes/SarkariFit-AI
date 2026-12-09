# Development Progress — SarkariFit AI

## Completed Milestones

### v0.1.0 — Backend Foundation & Local Infrastructure (Completed)
- Initialized Spring Boot `3.5.16` backend (`com.sarkarifit`) on Java 21 with pinned Maven Wrapper `3.9.16` (`mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`).
- Configured multi-profile YAML properties (`application.yml`, `application-local.yml`, `application-docker.yml`, `application-test.yml`, `application-prod.yml`) with UTC standardization, `open-in-view: false`, and Hibernate `ddl-auto=validate`.
- Added Docker infrastructure: `compose.yml` (`pgvector/pgvector:pg16` + multi-stage `backend/Dockerfile`), `backend/.dockerignore`, `.env.example`, and `.gitignore`.
- Added Flyway baseline migration `V1__init_extensions_and_system_metadata.sql` enabling `vector` and `pgcrypto` extensions and creating `system_metadata`.
- Implemented `GET /api/v1/health` (`HealthController`, `HealthService`, `HealthResponse`), Actuator probes (`/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness`), OpenAPI docs (`/v3/api-docs`, `/swagger-ui.html`), RFC 9457 error handling (`GlobalExceptionHandler`, `ApiErrorCode`, `SarkariFitException`), `PageResponse`, and `CorrelationIdFilter`.
- Created unit tests (`HealthServiceUnitTest`, `GlobalExceptionHandlerUnitTest`) and Testcontainers integration tests (`FlywayMigrationIntegrationTest`, `HealthControllerIntegrationTest`).

## Assumptions & Notes

- Root specification file in repository is `SarkariFit_AI_MASTER_SPEC.md` (referenced alongside `PROJECT_SPEC.md` instructions).
- Spring Boot `3.5.16` (with Flyway `11.7.2`, PostgreSQL driver `42.7.11`, Testcontainers `1.21.4`, and `springdoc-openapi-starter-webmvc-ui` `2.8.8`) was selected to maintain full Java 21 support and compatibility with Spring AI `1.0.x` in upcoming milestones.
- `compose.yml` intentionally fails fast if `DB_PASSWORD` is unset to avoid hardcoded default credentials.

## Test & Verification Results (v0.1.0)

| Check | Command | Outcome | Notes |
|---|---|---|---|
| Compose schema validation | `docker-compose config --quiet` (with `DB_PASSWORD` set) | **PASSED** | `compose.yml` syntax and interpolation valid |
| Unit tests + JAR build | `cd backend && .\mvnw.cmd clean package "-Dtest=*UnitTest"` | **PASSED** | 7/7 unit tests passed (`HealthServiceUnitTest`: 2, `GlobalExceptionHandlerUnitTest`: 5); `sarkarifit-backend-0.1.0.jar` built |
| Full test suite (with Testcontainers) | `cd backend && .\mvnw.cmd clean test` | **PASSED** | 11/11 tests passed without `JAVA_TOOL_OPTIONS` (`HealthServiceUnitTest`: 2, `GlobalExceptionHandlerUnitTest`: 5, `HealthControllerIntegrationTest`: 3, `FlywayMigrationIntegrationTest`: 1) |

## Migration Instructions

1. Ensure PostgreSQL 16 with `pgvector` (`pgvector/pgvector:pg16`) is running (`docker compose up -d postgres`).
2. Flyway automatically applies `V1__init_extensions_and_system_metadata.sql` on application startup (`spring.flyway.enabled=true`).
3. Verify `vector` and `pgcrypto` extensions and `system_metadata` table are created, and confirm `GET /api/v1/health` returns `200 OK` with `"database": "UP"`.

## Remaining Tasks / Roadmap

- `v0.2.0`: JWT authentication, rotating hashed refresh tokens, email verification/reset lifecycle, local SMTP capture (Mailpit), RBAC (`USER`, `ADMIN`).
- `v0.3.0`: Candidate profile, qualifications, experiences, preferences, ownership checks, profile versioning.
- `v0.4.0` – `v0.18.0`: Recruitment/post schema, document ingestion & PDFBox extraction, Spring AI structured extraction, deterministic eligibility engine, recommendations, pgvector RAG, hierarchical summarization, exam/syllabus comparison, scheduled source discovery, amendments/versioning, in-app notifications & email alerts, bookmarks/tracker/calendar, admin moderation, Redis caching & integration hardening.
- `v0.19.0` – `v1.0.0`: React/TypeScript/Vite/Tailwind frontend, Playwright E2E tests, final Docker production-like setup, release checklist.
