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

### v0.3.0 — Candidate Profile, Qualifications, Experience, and Preferences

- Retained the existing profile and preference endpoints, domain services, and V3 migration from the prior work.
- Exposed owner-only qualification and experience CRUD and bounded collection pages. Added integration coverage for candidate validation, profile completeness, cross-user denial, CSRF, preferences, and concurrent initialization.
- Serialized candidate writes per account. Profile, qualification, experience, and job preference updates advance the profile version and publish an in-process change event. Matching and delivery consumers are later milestones.

### v0.4.0 — Recruitment and Job Post Management

- Added Flyway V4 and the recruitment module for organizations, sources, notices, distinct posts, and typed baseline eligibility data.
- Added administrator CRUD and notice-level publication and withdrawal. Draft and withdrawn posts are hidden from the public catalog.
- Added public post search, filtering, pagination, and details. Administrators verify official details manually.

### v0.5.0 — Document Upload and PDF Text Extraction

- Added Flyway V5, scoped private and official intake, local storage behind an interface, and a durable PostgreSQL ingestion job per PDF.
- Added page-numbered PDFBox text extraction, OCR review for unreadable pages, bounded retries, and upload, status, metadata, and page endpoints.
- Enforced upload size, filename, MIME and signature checks, per-account upload rate and storage quota, and scoped duplicate detection.

### v0.6.0 — Structured Recruitment Extraction

- Added optional OpenAI through Spring AI, a PostgreSQL extraction queue, and typed notice facts with per-field evidence.
- Added administrator review, correction, rejection, audit history, and publication checks for the latest official PDF and current draft.

### v0.7.0 — Deterministic Candidate Eligibility

- Added cited per-post policies and a Java evaluator with four eligibility statuses, optional checks, and AND/OR alternatives.
- Added age, qualification, final-year, experience, nationality, domicile, and physical checks, with a manual verification outcome for unresolved requirements.
- Added V7 and authenticated eligibility results with candidate and rule versions, evidence, and separate application status.

### v0.8.0 — Personalized Recommendations and Future Eligibility

- Added a published-post SQL shortlist, private recommendation filters, preference scoring, deterministic ranking, and pagination.
- Added V8 job match caching keyed to candidate and rule revisions, with post-commit invalidation after candidate changes.
- Added read-only scenarios for explicitly projected qualifications and continuing work with fixed official policy dates.

### v0.9.0 — Citation-Based Chat and pgvector Retrieval

- Added V9 with scoped vector indexes, chat sessions and turns, and per-account rate limits.
- Added private PDF retrieval with explicit provider consent and selected-post official retrieval from the approved extraction effective at publication.
- Added English/Hindi answers, validated citations, abstention, and optional deterministic eligibility. Chat indexing is lazy and uses the current source revision.

### v0.10.0 — Hierarchical and Personalized Document Summarization

- Added V10 durable summary jobs, cached general results, English and Hindi output, and bounded whole-document map-reduce with verified quotations.
- Added quick, section-wise, eligibility, syllabus, fees and salary, dates, personalized, and amendment comparison modes for authorized document workflows.
- Added page coverage, OCR gaps, quote and numeric checks, and personalized cache keys that include candidate, policy, source review and assessment date.

### v0.11.0 — Exam Comparison, Syllabus Analysis, and Preparation

- Added cited comparisons for two to five published posts and localized preparation guidance for one to five posts.
- Added deterministic syllabus normalization, per-post evidence status, common and unique topics within the excerpts, and optional advisory embedding matches.
- Reused V4, V6, and V9 data. No database migration or new deployment configuration was required.

### v0.12.0 — Scheduled Official Recruitment Discovery

- Added V11, the RRB Chandigarh static HTML adapter, per-source schedules and leases, failure and success history, conditional listing requests, and backoff.
- Added bounded official PDF staging, checksum deduplication, potential amendment detection, text extraction, and an administrator inbox.
- Added draft-only import and automatic scheduling of the existing structured-extraction flow when the provider is available. UP Police and SSC have documented live limitations.

## Assumptions & Notes

- Root specification file in repository is `SarkariFit_AI_MASTER_SPEC.md`.
- `JWT_SECRET` has no hardcoded default in `application*.yml` or `compose.yml`; callers must supply a >=32-byte secret via `.env` or environment variables. Integration tests generate an ephemeral random secret per test run.
- Integration tests use an in-memory `CapturingJavaMailSender` test double to verify `MimeMessage` formatting and token links deterministically; live local SMTP capture is configured via Mailpit in `compose.yml`.

## Test & Verification Results (v0.2.0)

| Check | Command | Outcome | Notes |
|---|---|---|---|
| Full test suite + JAR build | `cd backend && .\mvnw.cmd clean package` | **PASSED** | 24/24 tests passed (`HealthServiceUnitTest`: 2, `GlobalExceptionHandlerUnitTest`: 5, `JwtServiceUnitTest`: 2, `TokenHashServiceUnitTest`: 1, `RateLimitingServiceUnitTest`: 1, `AdminBootstrapRunnerUnitTest`: 3, `FlywayMigrationIntegrationTest`: 1, `HealthControllerIntegrationTest`: 3, `AuthSecurityIntegrationTest`: 5, `AuthRateLimitIntegrationTest`: 1); `sarkarifit-backend-0.2.0.jar` built |
| Compose schema validation | `docker-compose config --quiet` (with `DB_PASSWORD` and `JWT_SECRET` set) | **PASSED** | `compose.yml` syntax and interpolation valid including `mailpit` |

## Test & Verification Results (v0.3.0)

| Check | Command | Outcome |
|---|---|---|
| Baseline before changes | `cd backend`, `.\mvnw.cmd test` | 24 passed |
| Full suite and JAR | `cd backend`, `.\mvnw.cmd clean package` | 29 passed, 0 failed, 0 skipped. Built `sarkarifit-backend-0.3.0.jar`. |
| Compose configuration | `docker compose config --quiet` with ephemeral environment values | Passed |
| Backend image | `docker compose build backend` | Passed |
| Container startup and readiness | Built backend image with the Docker profile against a fresh PostgreSQL 16/pgvector container | Reported v0.3.0, database UP, and Actuator readiness UP |

The full suite used Testcontainers with PostgreSQL 16 and pgvector. It exercised clean V1–V3 migration, existing auth and health behavior, and five candidate integration tests.

## Test & Verification Results (v0.4.0)

| Check | Command | Outcome |
|---|---|---|
| Full unit and PostgreSQL integration suite plus JAR | `cd backend`, `.\mvnw.cmd -B clean package` | 33 passed, 0 failed, 0 skipped. Built `sarkarifit-backend-0.4.0.jar`. |
| Compose configuration | `docker compose config --quiet` with ephemeral environment values | Passed |
| Backend Docker image | `docker compose build backend` | Passed |
| Docker upgrade and smoke test | Started v0.3.0 on an isolated PostgreSQL 16/pgvector database, seeded a candidate profile, and started the v0.4.0 image on that database | V4 applied, candidate data and profile revision survived, readiness was UP, and the public jobs endpoint returned an empty page anonymously. |

The suite applied V1–V4 to fresh PostgreSQL 16 with pgvector. It closed the v0.4.0 acceptance gate for draft visibility, publication and withdrawal, and distinct posts in the same notice. It also exercised public pagination and filters, persisted eligibility facts, validated administrator authorization and CSRF, and ran all 29 prior tests.

## Test & Verification Results (v0.5.0)

| Check | Command | Outcome |
|---|---|---|
| Full suite and JAR | `cd backend`, `.\mvnw.cmd -B clean package` | 39 passed, 0 failed, 0 skipped. Built `sarkarifit-backend-0.5.0.jar`. |
| Compose configuration | `docker compose config --quiet` with ephemeral environment values | Passed |
| Final backend image | `docker compose build backend` | Passed |
| Docker upgrade and ingestion | Started a v0.4.0 database, then ran the v0.5.0 image with a named volume and a real multipart upload | V5 applied, readiness was UP, the scheduled job succeeded, page text matched, and the blob was present in the volume. |

The suite applied V1–V5 on fresh PostgreSQL 16/pgvector. Six new document tests covered private access and CSRF, official provenance, page text, image-only and mixed PDFs, corrupt and encrypted inputs, multipart and page limits, deduplication, quota and rate limits, expired claims, and stale worker results.

## Test & Verification Results (v0.6.0)

| Check | Command | Outcome |
|---|---|---|
| Full suite and JAR | `cd backend`, `.\mvnw.cmd -B clean package` | 44 passed, 0 failed, 0 skipped. Built `sarkarifit-backend-0.6.0.jar`. |
| Compose configuration | `docker compose config --quiet` with ephemeral environment values and extraction disabled | Passed |
| Final backend image | `docker compose build backend` | Passed |
| Docker upgrade | Started a v0.5.0 database and upgraded it with a v0.6.0 image and extraction disabled | V6 applied, an existing official page was still readable, readiness was UP, and the extraction route returned 503. |
| Live OpenAI request | Optional provider smoke test | Unverified. Automated tests use a synthetic provider fixture or a mock Spring AI chat model. |

The PostgreSQL suite migrated V1–V6 and exercised admin scope, queued extraction, cited facts, unsupported output, conflicting dates, corrected approval, rejection, and publication gating. The Spring AI unit test verifies the generated schema, tool configuration, and separation between instructions and untrusted document text. The integration suite also verified contact redaction before provider submission.

## Test & Verification Results (v0.7.0)

| Check | Command | Outcome |
|---|---|---|
| Full suite and JAR | `cd backend`, `.\mvnw.cmd -B clean package` | 54 passed, 0 failed, 0 skipped. Built `sarkarifit-backend-0.7.0.jar`. |
| Compose configuration | `docker compose config --quiet` with ephemeral environment values | Passed |
| Final backend image | `docker compose build backend` | Passed |
| Docker upgrade | Started v0.6.0 with a published fixture, then upgraded the same database to v0.7.0 | Applied V7, reported readiness UP, and stored a private NEEDS_VERIFICATION result while preserving the separate CLOSED application status. |

The suite applied V1–V7 and added eight evaluator unit tests and two API and persistence integration tests. Coverage includes leap birthdays, changed and inclusive cutoffs, conditional and stacked relaxations, qualification alternatives, final-year proof, incomplete facts, AND/OR precedence, overlapping work periods, physical bounds, official citations, and owner-scoped results. The first full run exposed competing document workers in different test contexts. Test-profile polling was delayed so the document tests exercise their own worker and storage fixture. The rerun passed.

## Test & Verification Results (v0.8.0)

| Check | Command | Outcome |
|---|---|---|
| Full suite and JAR | From `backend/`, `.\mvnw.cmd -B clean package` | 59 passed, 0 failed, 0 errors, 0 skipped. Built `sarkarifit-backend-0.8.0.jar`. |
| Compose configuration | `docker compose config --quiet` with ephemeral environment values and extraction disabled | Passed |
| Final backend image | `docker compose build backend` | Passed |
| Docker upgrade | Started v0.7.0 with an existing candidate and published post in PostgreSQL 16 with pgvector, then upgraded to v0.8.0 | V8 applied, readiness was UP, and the existing records produced an eligible recommendation and a future scenario with CLOSED application status. |

The suite applied V1–V8 to fresh PostgreSQL 16 with pgvector. Five new integration tests cover ranking, filters, preferences, paging and its shortlist limit, owner isolation, cache invalidation, publication and policy changes, and scenarios with fixed official cutoffs and no writes.

## Test & Verification Results (v0.9.0)

| Check | Command | Outcome |
|---|---|---|
| Full suite and JAR | From `backend/`, `.\mvnw.cmd -B clean package` | 67 passed, 0 failed, 0 errors, 0 skipped. Built `sarkarifit-backend-0.9.0.jar`. |
| Compose configuration | `docker compose config --quiet` with ephemeral environment values, extraction and RAG disabled | Passed |
| Backend image | `docker compose build backend` | Passed |
| Docker upgrade | Started v0.8.0 on isolated PostgreSQL 16 with pgvector, then started the v0.9.0 image against the same database | V9 applied, `vector(1536)` was present, readiness was UP, prior account and published post remained accessible, and chat returned 503 with the provider disabled. |
| Live OpenAI requests | Optional provider smoke test | Unverified. Tests use a deterministic provider fixture or mocked Spring AI models. |

The full suite applied V1–V9 to PostgreSQL 16 with pgvector. Five chat integration tests and three unit tests cover ownership, scope, index reuse, stale and withdrawn sources, citation validation, abstention, multilingual chunking, and adapter configuration. A full run also found a time-dependent authentication rate-limit test. Its fixture now uses a fixed clock, and the full rerun passed.

## Test & Verification Results (v0.10.0)

| Check | Command | Outcome |
|---|---|---|
| Full suite and JAR | From `backend/`, `.\mvnw.cmd -B clean package` | 74 passed, 0 failed, 0 errors, 0 skipped. Built `sarkarifit-backend-0.10.0.jar`. |
| Compose configuration | `docker compose config --quiet` with ephemeral environment values and AI providers disabled | Passed |
| Backend image | `docker compose build backend` | Passed |
| Docker upgrade | Started v0.9.0 on isolated PostgreSQL 16 with pgvector, then started the v0.10.0 image against the same database | V10 applied, readiness was UP, the existing account and extracted private PDF page remained accessible, and disabled summaries returned 503. |
| Live OpenAI requests | Optional provider smoke test | Unverified. The suite uses deterministic provider fixtures or mocked Spring AI. |

The full suite applied V1–V10 to PostgreSQL 16 with pgvector. Six summary integration tests and one adapter test covered ownership and consent, official cache reuse and withdrawal, each summary mode, profile-version invalidation, comparison citations, unsupported findings, retries, expired leases, and stale writes. The 24-page PDF fixture retained its last-page deadline and cited page 24 after reduction. Coverage reported the unreadable page separately.

## Test & Verification Results (v0.11.0)

| Check | Command | Outcome |
|---|---|---|
| Full suite and JAR | From `backend/`, `.\mvnw.cmd -B clean package` | 79 passed, 0 failed, 0 errors, 0 skipped. Built `sarkarifit-backend-0.11.0.jar`. |
| Compose configuration | `docker compose config --quiet` with ephemeral environment values and AI providers disabled | Passed |
| Backend image | `docker compose build backend` | Passed on the corrected source. The first image build used an earlier source snapshot with a missing import. |
| Docker upgrade | Started v0.10.0 on isolated PostgreSQL 16 with pgvector, then ran v0.11.0 on the same database | Readiness was UP, schema remained V10, and the existing account and reviewed records supported cited comparisons, exact overlap, and Hindi preparation with AI disabled. |
| Live embeddings | Optional provider smoke test | Unverified. The test suite uses synthetic vectors and covers provider failure. |

The full suite applied V1–V10 on PostgreSQL 16 with pgvector. The five new integration tests covered approved evidence and unknown facts, exact topic overlap, English and Hindi responses, authenticated and CSRF-protected routes, draft and superseded evidence, and advisory matching with provider failure. The targeted run found an age fixture missing its required cutoff date. The corrected full rerun passed.

## Test & Verification Results (v0.12.0)

| Check | Command | Outcome |
|---|---|---|
| Full suite and JAR | From `backend/`, `.\mvnw.cmd -B clean package` | 89 passed, 0 failed, 0 errors, 0 skipped. Built `sarkarifit-backend-0.12.0.jar`. |
| Compose configuration | `docker compose config --quiet` with ephemeral values and discovery disabled | Passed |
| Backend image | `docker compose build backend` | Passed |
| Docker migration | Initialized an isolated database at Flyway target V10, seeded an account and organization, then started the final image with the default Flyway target | V11 applied, readiness was UP, existing data remained accessible, and disabled discovery stayed idle. |
| Live RRB Chandigarh probe | One isolated scheduled poll from the final Docker image, with a one-PDF budget and default TLS checking | Failed with `TLS_VERIFICATION_FAILED`. Found and staged counts were zero. A direct Windows HTTPS probe also reported an untrusted certificate chain. |

SSC returned a JavaScript application shell with no static notice PDF links, and no documented feed was verified. UP Police prohibits automated access in its published terms. Neither is scheduled. [RRB Chandigarh](https://www.rrbcdg.gov.in/) · [SSC notice board](https://ssc.gov.in/home/notice-board) · [UP Police terms](https://uppbpb.gov.in/Home/Terms_Conditions)

The PostgreSQL suite applied V1–V11. Ten new tests cover the labeled RRB listing, URL and address restrictions, robots rules, redirects and download limits, deduplication, source backoff, lease recovery, admin review, and draft import through the existing ingestion and extraction queues. A targeted run exposed a first-extraction lookup that assumed a prior run, which was corrected before the full passing rerun.

## Live Monitoring Follow-up (v0.12.0)

| Check | Observed result on 2026-12-11 |
|---|---|
| Full Maven suite | `cd backend`, then `.\mvnw.cmd -B clean package` passed 92 tests, with zero failures, errors, or skips. |
| Docker Compose | `docker compose config --quiet` and `docker compose up -d --build --no-deps backend` passed. The existing local database advanced from V3 to V12. PostgreSQL and its volume stayed in place. |
| SSC scheduled poll | The public JSON listed one eligible corrigendum. The scheduler downloaded one official PDF (645,541 bytes) and staged one item. PDFBox found one readable page. PostgreSQL confirmed the staged bytes match the stored SHA-256. |
| SSC restart and deduplication | With the backend stopped, one poll was made due in PostgreSQL. The restarted service fetched the same listing and PDF, staged zero additional items, and retained the original row. Readiness was UP. The configured interval and next successful poll were both 180 minutes. |
| RRB Chandigarh scheduled retries | Two live attempts returned `TLS_VERIFICATION_FAILED` with zero candidates or downloads. The retry delays observed were five and ten minutes. SSC succeeded independently. |
| UP Police | Middleware has no polling adapter. The new authenticated submission workflow passed synthetic PDF, provenance, deduplication, and authorization tests. No real UP Police PDF was automatically fetched or stored. |

Docker and Windows both rejected Chandigarh's TLS chain. OpenSSL inside Docker showed a Trellix re-signing issuer and a certificate for `*.indianrailways.gov.in` and `indianrailways.gov.in`, with no Chandigarh hostname in the SAN. Hostname verification independently reported a mismatch. The national RRB portal returned an access rejection for robots policy. The regional alternatives tested did not provide a working, verified listing and PDF path. Chandigarh needs a valid certificate for its requested hostname over an authorised connection. [RRB Chandigarh](https://www.rrbcdg.gov.in/) · [National RRB portal](https://rrb.indianrailways.gov.in/)

SSC's official site exposes the unauthenticated JSON used by its notice board. The live adapter uses a fixed, limited query and the official attachment origin, with no browser automation. The UP Police board explicitly prohibits automated monitoring. The state information department's press release gives recruitment context; it does not provide the board's original notice feed. UP Police would require written authorisation or a published authorised feed for automated ingestion. [SSC notice board](https://ssc.gov.in/home/notice-board) · [UP Police terms](https://uppbpb.gov.in/Home/Terms_Conditions) · [State information department press release](https://information.up.gov.in/admin/UploadDocument/CmPress/compressed_01062026011317PN-CM-Review%20Meeting-UP%20Police%20Recruitment%20%26%20Promotion%20Board%20-29%20May%2C%202026.pdf)

## Migration Instructions

1. Ensure PostgreSQL 16 with `pgvector` is running (`docker compose up -d postgres mailpit`).
2. Set `DB_PASSWORD` and `JWT_SECRET` (>=32 characters) in `.env`.
3. Flyway applies pending migrations on startup, through V12 for official recruitment discovery and its live-source follow-up. Existing account data is preserved, and candidate defaults are initialized on first use.

## Remaining Tasks / Roadmap

- `v0.16.0` through `v0.18.0` cover bookmarks and tracking, admin moderation, Redis caching and integration hardening.
- `v0.19.0` – `v1.0.0`: React/TypeScript/Vite/Tailwind frontend, Playwright E2E tests, final Docker production-like setup, release checklist.

## Administrator-assisted manual discovery (v0.12.0)

RRB and UPPRPB use a shared administrator upload handler and existing staged inbox. V13 adds review remarks, notification kinds, a manual regional RRB source and automatic summary scheduling. Manual Chandigarh uploads and polling share the same evidence identity. The worker checks SHA-256 before parsing. Failed staged and imported document jobs can be retried through the inbox. See the manual intake walkthrough in docs/api.md.

The local discovery setting was confirmed enabled with the default 180-minute interval. Compose configuration validation passed. The earlier live SSC result remains recorded above. This follow-up's real RRB and UPPRPB PDF acceptance and persistent Compose restart were deferred by the user.

Final automated verification: Maven clean package passed 93 tests with 0 failures, 0 errors and 0 skipped. Testcontainers applied Flyway V13. The separate backend Docker image build and Compose configuration validation passed. Actual board PDFs, live provider output for those files, and a persistent Compose restart are deferred to manual acceptance.

## v0.13.0 recruitment amendments

Implemented manual linkage, version history, post/rule/date comparison, audited activation and cancellation, durable candidate re-evaluation and version-scoped RAG indexing. The implementation reuses the existing draft and publication workflow. During review the linked recruitment is withdrawn. The automated workflow uses synthetic board PDFs and test providers.

### v0.13.0 verification

Maven clean package passed 94 tests with 0 failures, 0 errors and 0 skipped. PostgreSQL Testcontainers applied Flyway V14. The amendment integration test verified administrator authorization, rejection of premature publication, cited eligibility policy updates, candidate re-evaluation, revised embedding indexing, repeated activation and cancellation. Docker Compose configuration validation and the separate v0.13.0 backend image build passed. The live Compose database was not migrated during verification.

## v0.14.0 personalized in-app notifications

Added the V15 durable outbox, deterministic personalized delivery, cancellation and amendment events, opt-in conditional matching and the owner-scoped inbox API. Applying V15 creates empty notification tables. An existing published job can generate a match after a candidate profile edit. Email delivery, reminders and digests belong to v0.15.0.

### v0.14.0 verification

Maven clean package passed 97 tests with zero failures, errors or skips. PostgreSQL Testcontainers ran migration V15. Integration coverage includes publication rollback, repeat publication and delivery, withdrawn editions, opt-out before delivery, conditional opt-in, verified cancellation, owner isolation and inbox read state. The final backend Docker image build and Compose configuration validation passed. The persistent local stack was not deployed or migrated.

## v0.15.0 registered email alerts and deadline reminders

Added independent email consent, a persistent mail queue and attempt history, immediate and digest delivery, public unsubscribe confirmation, and deduplicated 7/3/1-day reminders. Local verification uses Mailpit and synthetic registered recipients. Real SMTP delivery and production-scale throughput are outside this verification.

### v0.15.0 verification

The final Maven clean package passed 100 tests with 0 failures, 0 errors and 0 skipped. Flyway V16 ran on disposable PostgreSQL. A disposable Mailpit server captured an SMTP digest containing two matching posts and one separate reminder, with HTML and plain-text alternatives. Tests covered all three reminder offsets, deduplication, consent revocation, email verification, withdrawn publications and terminal SMTP retry history. The final Docker image built and Compose configuration validation passed. An earlier regression run timed out connecting to its disposable database; the complete rerun passed. The persistent Compose database was not migrated and no real recipient or external SMTP relay was used.
