# Changelog

All notable changes to SarkariFit AI will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.15.0] - 2026-12-11

- Added verified-recipient email delivery for matches, relevant amendments and cancellations, with HTML and plain-text alternatives, official links and subscription controls.
- Added daily and weekly digests, 7/3/1-day deadline reminders, bounded SMTP retries and durable delivery-attempt records.

## [0.14.0] - 2026-12-11

- Added transactional PostgreSQL outbox, deterministic match delivery, optional conditional alerts and relevant amendment or cancellation alerts.
- Added owner-scoped pagination, unread count, read/unread and mark-all-read APIs. Replaying delivery preserves the original inbox item and its read state.

## [0.13.0] - 2026-12-11

- Added administrator-confirmed amendment linkage, audited before/after catalog snapshots, per-post differences and fingerprint-checked activation. A verified cancellation withdraws the original job.
- Added durable refresh of prior candidate evaluations and revised official retrieval indexes. Identical embedding inputs can reuse vectors from the same post and index configuration.
- Added Flyway V14 and integration coverage for the amendment workflow.

## [0.12.0] - 2026-12-11

### Added

- Extended administrator PDF intake to regional RRBs and UPPRPB with remarks, corrigenda and cancellations, checksum verification, staged processing retries, and summary scheduling after draft import.

- Opt-in RRB Chandigarh discovery with an official source adapter, PostgreSQL poll leases, HTTP validators, throttling and backoff, and administrator run logs.
- Bounded PDF staging with checksum deduplication, identifier and URL change detection, text extraction, and an administrator review inbox.
- Draft-only import of new notices into the existing document and structured extraction pipeline. Possible amendments remain queued for administrator review.

### Live monitoring follow-up

- Integrated the public SSC notice-board JSON and official PDF attachments into the automatic scheduler.
- Added administrator-assisted UP Police PDF staging with official URL validation and checksum deduplication.
- Tracked validated downloads separately from new inbox entries. Kept TLS verification and source access checks in place.

## [0.11.0] - 2026-12-11

### Added

- Comparison of verified published posts with cited qualifications, age, fees, pay, dates, selection stages, and syllabus. Missing or superseded data stays unknown.
- English and Hindi syllabus analysis and preparation guidance, with official terms and citations preserved.
- Optional embedding-based match suggestions that remain separate from confirmed topic overlap.

## [0.10.0] - 2026-12-11

### Added

- Durable PostgreSQL document summary jobs with cached results, progress, lease recovery, and bounded retries.
- Whole-document map-reduce in English and Hindi with quick, section-wise, eligibility, syllabus, fees and salary, and dates modes.
- Personalized summaries combining approved post evidence and Java eligibility, plus comparison of explicitly selected earlier and current PDFs.
- Page citations validated against source excerpts, readable-page coverage and OCR gaps, and authorization for private, published official, and administrator document scopes.

## [0.9.0] - 2026-12-11

### Added

- Owner-scoped chat sessions and English/Hindi replies with source page, section, exact quote, and official document URL where available.
- Flyway V9 with pgvector chunk storage, active-version and post filtering, and version-scoped chat history.
- Opt-in Spring AI chat and embedding providers, similarity thresholds, abstention for missing or conflicting evidence, and optional Java eligibility summaries for published posts.

## [0.8.0] - 2026-12-11

### Added

- Private SQL shortlisting, deterministic recommendation ranking, filters, pagination, official links, and missing-profile prompts.
- Flyway V8 for version-aware match caching and post-commit invalidation after candidate profile or preference changes.
- Future eligibility scenarios for explicit projected qualifications and continuing employment, with current and projected outcomes and separate application statuses.

## [0.7.0] - 2026-12-11

### Added

- Deterministic Java eligibility checks for age cutoffs, category relaxations, education alternatives, final-year permission, experience, nationality, domicile, and physical requirements.
- Per-post cited policies with mandatory and optional AND/OR groups, plus a private evaluation endpoint with four outcomes and a separate application status.
- Flyway V7 for typed policy snapshots, evaluation versions and evidence, and optional final-year qualification information.
- Unit and PostgreSQL integration tests for cutoff boundaries, candidate ownership, evidence, and publication review.

## [0.6.0] - 2026-12-10

### Added

- Optional OpenAI integration through Spring AI for structured official recruitment PDF extraction.
- Cited typed facts, evidence validation, conflict flags, and a durable extraction queue.
- Administrator approval, correction, and rejection with separate raw, proposed, and reviewed snapshots and audit metadata.
- Publication gate tied to the latest official PDF, its latest reviewed extraction, and the current catalog draft.

## [0.5.0] - 2026-12-10

### Added

- Owner-only private PDF uploads and administrator official uploads with recruitment provenance.
- Local file storage abstraction, generated storage keys, SHA-256 duplicate protection, and upload limits.
- Flyway V5 and a durable processing queue with bounded retries and per-page PDFBox text extraction.
- Processing status and page APIs, including OCR review for scanned or unreadable pages.

## [0.4.0] - 2026-12-10

### Added

- Flyway V4 for organizations, recruitment sources, notices, distinct posts, and baseline eligibility rules.
- Administrator CRUD, recruitment publication and withdrawal, and official notice and application links.
- Public job search and detail with pagination and filters for organization, category, location, and application status.
- Integration tests for draft visibility, distinct posts, authorization, validation, and publication lifecycle.

## [0.3.0] - 2026-12-10

### Added

- Candidate profile updates with completeness, missing facts, and optional physical measurements.
- Owner-only CRUD for multiple qualifications and work experience records, with paginated collections.
- Job discovery and notification preferences, with email alerts disabled until the candidate opts in.
- Transactional profile version increments and change events for profile, qualification, experience, and job preference writes.
- Flyway V3 and PostgreSQL integration tests covering candidate APIs, ownership, validation, and concurrent initialization.

## [0.2.0] - 2026-12-10

### Added
- Flyway migration `V2__init_auth_and_users.sql` adding `users`, `refresh_tokens`, `email_verification_tokens`, and `password_reset_tokens`.
- User domain (`com.sarkarifit.user`) with `Role` (`USER`, `ADMIN`), `UserEntity` (optimistic locking + `token_version`), `UserSummaryResponse`, `UserService`, and `GET /api/v1/me`.
- Authentication & security (`com.sarkarifit.auth`):
  - Registration, login, refresh, logout (`logoutAll` support), email verification, resend verification, forgot password, and reset password endpoints under `/api/v1/auth`.
  - BCrypt (cost 12) password hashing, short-lived HMAC-SHA256 JWT access tokens (`jjwt` `0.12.7`), and SHA-256 hashed rotating refresh tokens with token-family reuse/replay revocation.
  - `HttpOnly`, `SameSite=Lax` auth cookies (configurable `Secure` flag, `true` in `prod`), `GET /api/v1/auth/csrf`, and explicit CSRF protection for cookie-authenticated writes and cookie-based `/refresh` & `/logout`.
  - `AuthRateLimitFilter` + `RateLimitingService` returning `429 Too Many Requests` (`Retry-After`) on auth endpoints.
  - Controlled `AdminBootstrapRunner` (disabled by default; fails fast if enabled without a 12+ character password).
  - Transactional HTML + plain-text emails via `JavaMailSender` (`AuthEmailService`) and local `axllent/mailpit:v1.24` container in `compose.yml`.
- Admin user inspection endpoint `GET /api/v1/admin/users` (`com.sarkarifit.admin`) protected by `ADMIN` RBAC without exposing credentials.
- Unit and Testcontainers integration tests (`JwtServiceUnitTest`, `TokenHashServiceUnitTest`, `RateLimitingServiceUnitTest`, `AdminBootstrapRunnerUnitTest`, `AuthSecurityIntegrationTest`, `AuthRateLimitIntegrationTest`).

## [0.1.0] - 2026-12-09

### Added
- Spring Boot `3.5.16` backend project on Java 21 with Maven Wrapper (`mvnw` / `mvnw.cmd`).
- Multi-profile configuration (`application.yml`, `local`, `docker`, `test`, `prod`) with UTC timezone standardization, `open-in-view: false`, and strict `hibernate.ddl-auto=validate`.
- Docker infrastructure (`compose.yml`, `backend/Dockerfile`, `backend/.dockerignore`, `.env.example`) using `pgvector/pgvector:pg16` and multi-stage non-root Java 21 container build.
- Flyway initial migration `V1__init_extensions_and_system_metadata.sql` enabling `vector` and `pgcrypto` extensions and creating `system_metadata`.
- `GET /api/v1/health` endpoint backed by `HealthService` and Spring Actuator liveness/readiness probes without exposing sensitive actuator endpoints.
- RFC 9457 `ProblemDetail` global exception handling (`GlobalExceptionHandler`) with `ApiErrorCode` and `CorrelationIdFilter` (`X-Request-Id`).
- OpenAPI 3 documentation (`springdoc-openapi-starter-webmvc-ui` `2.8.8`).
- Unit tests (`HealthServiceUnitTest`, `GlobalExceptionHandlerUnitTest`) and PostgreSQL/pgvector Testcontainers integration tests (`FlywayMigrationIntegrationTest`, `HealthControllerIntegrationTest`).
- Baseline documentation in `README.md`, `CHANGELOG.md`, and `docs/`.
