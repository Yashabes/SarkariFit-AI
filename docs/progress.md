# Development Progress — SarkariFit AI

## Completed Milestones

### v0.1.0 — Backend Foundation & Local Infrastructure (Completed)
- Initialized Spring Boot `3.5.16` backend (`com.sarkarifit`) on Java 21 with pinned Maven Wrapper `3.9.16`, multi-profile config, UTC JVM/JDBC standardization, `compose.yml` (`pgvector/pgvector:pg16`), Flyway `V1`, `/api/v1/health`, RFC 9457 error handling, OpenAPI docs, and Testcontainers test harness.

### v0.2.0 — JWT Authentication & Role-Based Access Control (Completed)
- Added Flyway migration `V2__init_auth_and_users.sql` (`users`, `refresh_tokens`, `email_verification_tokens`, `password_reset_tokens`).
- Implemented `com.sarkarifit.user` (`Role`, `UserEntity`, `UserSummaryResponse`, `UserService`, `GET /api/v1/me`) and `com.sarkarifit.admin` (`GET /api/v1/admin/users`).
- Implemented `com.sarkarifit.auth` (`/api/v1/auth/csrf`, `/register`, `/login`, `/refresh`, `/logout`, `/verify-email`, `/resend-verification`, `/forgot-password`, `/reset-password`):
  - BCrypt (strength 12), HMAC-SHA256 JWT access tokens (`15m`), SHA-256 hashed rotating refresh tokens with family reuse revocation, `HttpOnly` `SameSite=Lax` cookies, explicit CSRF protection for cookie writes, `token_version` invalidation on `logoutAll`/password reset, auth rate limiting (`429`), controlled `AdminBootstrapRunner`, and HTML/plain-text transactional emails via `JavaMailSender`.
- Added `axllent/mailpit:v1.24` service to `compose.yml` for local SMTP capture.
- Added unit and Testcontainers integration tests covering JWT validation, token hashing, rate limiting, admin bootstrap, registration/verification email capture, refresh rotation & replay revocation, CSRF enforcement, logout/reset invalidation, generic auth errors, and `USER`/`ADMIN` RBAC.

## Assumptions & Notes

- Root specification file in repository is `SarkariFit_AI_MASTER_SPEC.md`.
- `JWT_SECRET` has no hardcoded default in `application*.yml` or `compose.yml`; callers must supply a >=32-byte secret via `.env` or environment variables. Integration tests generate an ephemeral random secret per test run.
- Integration tests use an in-memory `CapturingJavaMailSender` test double to verify `MimeMessage` formatting and token links deterministically; live local SMTP capture is configured via Mailpit in `compose.yml`.

## Test & Verification Results (v0.2.0)

| Check | Command | Outcome | Notes |
|---|---|---|---|
| Full test suite + JAR build | `cd backend && .\mvnw.cmd clean package` | **PASSED** | 24/24 tests passed (`HealthServiceUnitTest`: 2, `GlobalExceptionHandlerUnitTest`: 5, `JwtServiceUnitTest`: 2, `TokenHashServiceUnitTest`: 1, `RateLimitingServiceUnitTest`: 1, `AdminBootstrapRunnerUnitTest`: 3, `FlywayMigrationIntegrationTest`: 1, `HealthControllerIntegrationTest`: 3, `AuthSecurityIntegrationTest`: 5, `AuthRateLimitIntegrationTest`: 1); `sarkarifit-backend-0.2.0.jar` built |
| Compose schema validation | `docker-compose config --quiet` (with `DB_PASSWORD` and `JWT_SECRET` set) | **PASSED** | `compose.yml` syntax and interpolation valid including `mailpit` |

## Migration Instructions

1. Ensure PostgreSQL 16 with `pgvector` is running (`docker compose up -d postgres mailpit`).
2. Set `DB_PASSWORD` and `JWT_SECRET` (>=32 characters) in `.env`.
3. Flyway automatically applies `V2__init_auth_and_users.sql` on startup.

## Remaining Tasks / Roadmap

- `v0.3.0`: Candidate profile, multiple qualifications, experience, job & notification preferences, ownership checks, and profile versioning.
- `v0.4.0` – `v0.18.0`: Recruitment/post schema, document ingestion & PDFBox extraction, Spring AI structured extraction, deterministic eligibility engine, recommendations, pgvector RAG, hierarchical summarization, exam/syllabus comparison, scheduled source discovery, amendments/versioning, in-app notifications & email alerts, bookmarks/tracker/calendar, admin moderation, Redis caching & integration hardening.
- `v0.19.0` – `v1.0.0`: React/TypeScript/Vite/Tailwind frontend, Playwright E2E tests, final Docker production-like setup, release checklist.
