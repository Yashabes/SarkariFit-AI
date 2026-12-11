# Architecture — SarkariFit AI

## Architectural Style

SarkariFit AI is built as a **modular monolith** in a single Spring Boot (Java 21) application using **package-by-feature** boundaries under `com.sarkarifit`:

- Implemented in `v0.1.0`:
  - `com.sarkarifit.config` — Typed configuration (`AppProperties`), UTC `ClockConfig`, `OpenApiConfig`.
  - `com.sarkarifit.common` — Shared REST health check (`HealthController`, `HealthService`, `HealthResponse`), pagination envelope (`PageResponse`), RFC 9457 error handling (`GlobalExceptionHandler`, `ApiErrorCode`, `SarkariFitException`), request correlation filter (`CorrelationIdFilter`), `AuthenticatedUser` security principal, and baseline `SystemMetadataEntity`.
- Implemented in `v0.2.0`:
  - `com.sarkarifit.user` — User accounts (`UserEntity`, `Role`), safe projection (`UserSummaryResponse`), `UserService`, and `GET /api/v1/me`.
  - `com.sarkarifit.auth` — JWT & cookie authentication (`JwtService`, `JwtAuthenticationFilter`, `CookieService`), SHA-256 hashed rotating refresh tokens (`TokenHashService`, `AuthService`), CSRF/CORS/RBAC (`SecurityConfig`), rate limiting (`RateLimitingService`, `AuthRateLimitFilter`), transactional SMTP (`AuthEmailService`), controlled bootstrap (`AdminBootstrapRunner`), and `/api/v1/auth/*` endpoints.
  - `com.sarkarifit.admin` — Role-restricted administrative endpoints (`AdminUserController` for `GET /api/v1/admin/users`).
- Implemented in `v0.3.0`:
  - `com.sarkarifit.profile` owns candidate profiles, qualifications, experience, and preferences.
- Implemented in `v0.4.0`:
  - `com.sarkarifit.recruitment` owns manual catalog administration and public job discovery.
- Implemented in `v0.5.0`:
  - `com.sarkarifit.document` handles scoped intake and PDF processing. `com.sarkarifit.storage` provides the local storage adapter.
- Implemented in `v0.6.0`:
  - `com.sarkarifit.ai` provides the Spring AI provider adapter, typed extraction, source validation, and admin review.
- Implemented in `v0.7.0`:
  - `com.sarkarifit.eligibility` evaluates cited Java rules against the signed-in candidate and stores the latest decision.
- Implemented in `v0.8.0`:
  - `com.sarkarifit.recommendation` handles SQL shortlisting, deterministic ranking, and eligibility scenarios.
- Planned feature packages (added incrementally per milestone):
  - `discovery`, `notification`, `tracker`.

## Key Design Decisions

### v0.1.0
1. **Spring Boot `3.5.16` + Java 21:** Chosen for long-term Java 21 support and compatibility with Spring AI `1.0.x`.
2. **PostgreSQL 16 + `pgvector` (`pgvector/pgvector:pg16`):** Single database engine for relational transactional state and future vector embeddings.
3. **Flyway Governance + Hibernate `ddl-auto=validate`:** Forward-only SQL migrations in `src/main/resources/db/migration`.
4. **UTC Clock Injection & JVM/JDBC UTC Standardization:** Ensures deterministic timestamps and avoids host-OS timezone rejections in PostgreSQL.
5. **RFC 9457 Problem Details + Sanitized Errors:** Consistent `application/problem+json` payloads with `errorCode`, UTC `timestamp`, and `requestId`.

### v0.2.0
1. **Acyclic Module Dependency (`auth` -> `user` -> `common`):** `AuthenticatedUser` resides in `com.sarkarifit.common.security` so `user` controllers read `@AuthenticationPrincipal` without depending on `auth`.
2. **Dual Transport with Safe Cookie + CSRF Boundary:** Short-lived JWT access tokens (`15m`) and rotating refresh tokens (`14d`) are issued via `HttpOnly` cookies (never stored in browser `localStorage`) while `Authorization: Bearer` headers are also supported for stateless API clients. State-changing cookie-authenticated requests and cookie-based `/refresh` & `/logout` enforce `X-XSRF-TOKEN`.
3. **Refresh Token Family Rotation & Reuse Detection:** Refresh tokens are stored strictly as SHA-256 hashes linked by `family_id`. Reuse of an already-rotated/revoked token revokes the entire token family via `@Transactional(noRollbackFor = AuthenticationFailedException.class)`.
4. **Immediate Access Token Invalidation via `token_version`:** `users.token_version` is embedded in JWT claims (`tv`) and verified on each authenticated request, allowing `logoutAll` and password resets to invalidate active JWTs immediately.
5. **Mailpit for Local SMTP Capture:** `compose.yml` runs `axllent/mailpit:v1.24` locally; integration tests use an in-memory `CapturingJavaMailSender` test double to verify `MimeMessage` payloads deterministically.

### v0.3.0

The `profile` module owns profile, qualification, experience, and preference persistence. Controllers derive the account ID from the authenticated principal. Services validate requests and run mutations in transactions. A PostgreSQL account row lock serializes candidate writes and singleton initialization for each account, including accounts created before V3. JPA entity versions remain separate from the profile version exposed by the API.

Profile, qualification, experience, and job preference writes advance the profile version and publish `CandidateProfileChangedEvent` in the same transaction. A future matching consumer can subscribe with an after-commit transactional event listener. V0.3.0 stores notification settings independently of matching inputs.

### v0.4.0

A recruitment notice is the publication boundary for its posts. The catalog service locks the notice row during publication, withdrawal, and draft or post changes. Public repository queries require a publication timestamp for both search and detail. Search applies filters and stable pagination in PostgreSQL.

Eligibility facts are typed nullable inputs per post. Application availability is computed from inclusive calendar dates in `Asia/Kolkata` using the injected clock. Availability and future candidate eligibility are independent. Source records and official URLs are entered by administrators for manual verification.

### v0.5.0

The document service stores files behind `StorageService` using generated UUID keys. A PostgreSQL transaction records metadata and a pending job after the file is saved and cleans up the blob after a known rollback.

One scheduled worker per backend instance uses PostgreSQL JDBC queries to claim jobs with `FOR UPDATE SKIP LOCKED`. A five-minute lease allows another worker to reclaim interrupted work. Claim tokens keep stale workers from writing results, and page writes commit with the final job state. The worker extracts text locally with Apache PDFBox and applies page and text limits. A document with unreadable pages retains its readable pages and moves to review.

### v0.6.0

Spring AI 1.1.8 generates the response schema from the Java notice facts record and calls OpenAI through an opt-in provider adapter. The worker processes one queued run at a time outside a database transaction. PostgreSQL claims a run with `FOR UPDATE SKIP LOCKED`. Requests use bounded input and output, a connection and read timeout, and one provider attempt. A stale processing run fails after two minutes when the worker resumes polling. Administrators can submit another run after a failure.

The validator requires a matching source quotation for each fact and checks numeric and date consistency. The admin supplies the fingerprint of the draft they reviewed and records an approval or rejection with a reason. Corrections and approved data are stored separately from the model response. The existing publish transaction checks the latest official PDF and latest extraction approval against the current catalog fingerprint. Document attachment, extraction submission, approval, and catalog publication coordinate using the recruitment row lock. Notices without an official PDF still use the explicit manual publish action.

### v0.7.0

Admins enter typed rules with evidence while a post is a draft. The policy and its source document ID contribute to the existing V6 review fingerprint when a policy exists. Old snapshots retain their fingerprint for posts without a policy. A newer official PDF requires the policy citations to be checked against the newer source before republication.

Candidate evaluation reads the published post and its policy and uses the existing account lock to obtain a consistent profile, qualification, and experience snapshot. Java evaluates the rule tree. The latest decision keeps the profile version, rule fingerprint, evaluation time, and cited results. The eligible status is independent of the published post's application window.

### v0.8.0

PostgreSQL shortlists published posts using application status, request filters, saved preferences, and location restrictions. The recommendation service reads the account's current profile once, fetches rule snapshots in a batch, and evaluates cache misses with the same Java eligibility function as the single-post endpoint. It ranks eligible posts before conditional and needs-verification posts, then applies preference score, deadline, and post ID.

A match cache entry is reusable for the same candidate revision, post rule fingerprint, India calendar day, and application status. Candidate change events delete older entries after commit. On the next request the fresh shortlist reflects publication and withdrawal, and rule version changes trigger a fresh evaluation. Ranking weights and request filters are applied when serving each request.

Scenario requests use a read-only database snapshot and a temporary candidate profile. The same published policy applies to both the current and projected outcomes. The official cutoff dates stay fixed. Scenario results are returned directly without writing candidate facts, recommendations, or eligibility results.


### v0.9.0

- `ai.rag` resolves one owner-checked private PDF or one published job post. Official evidence comes from the latest official document and its latest review, approved at publication. It indexes only reviewed quotes for the selected post and shared notice fields. A newer unapproved or unpublished source prevents fallback to superseded evidence.
- The first question builds a bounded index using a PostgreSQL transaction advisory lock. Private text is sectioned by detectable headings and page boundaries. Official reviewed fact labels provide section names. The tokenizer sizes chunks with configurable overlap, and identical inputs within the index share a generated embedding. The index key combines the algorithm revision, model, and chunk settings.
- Retrieval filters the document, review, post, and index key before applying pgvector cosine distance. Exact search within the bounded scope uses B-tree keys and returns at most six passages above the configured similarity threshold. The pinned model is OpenAI `text-embedding-3-small` with 1536 dimensions. Changing dimensions requires a forward migration and reindex.
- The chat adapter sends only the question, up to two prior questions from the same evidence version, selected excerpts, and optional deterministic statuses. Spring AI uses a typed response schema, separate system instructions, and disabled tool execution. The service checks returned references and exact quotes and constructs citations from database metadata.
- The final write rechecks the active evidence version, holds the recruitment publication row when applicable, and appends the complete turn transactionally. Chat uses Micrometer timers and counts for retrieval, outcomes, and citations. Metrics omit prompt and document contents.


### v0.10.0

- `ai.summary` maps every readable page of the selected PDFs, segments by page and detected heading, and splits long passages by a configurable token budget. The worker recursively reduces bounded groups of cited findings. It retains key facts, exceptions, conflicts, and explicit unknowns separately from the shorter highlights. Section-wise and focused modes retain cited findings by section.
- PostgreSQL owns the durable queue and result cache. Claims use `SKIP LOCKED`, a token and a renewable lease. The dedicated summary scheduler heartbeats between provider calls, and expired claims become eligible for recovery. Provider failures retry at most three attempts. Final writes require the current claim token and lease.
- General summaries cache by immutable PDF IDs and checksums, mode, language, model, and chunk configuration. Owner-specific keys also use the owner, approved review, rule and profile versions, and India assessment date. Personalized prompts use only reviewed facts for the selected official post. The Java assessment attaches locally.
- Summary provider calls use the existing Spring AI/OpenAI stack. Map output is checked against exact source quotes and numeric tokens. Reduction selects existing findings, while comparison checks citation IDs, source sides, and cited numeric support.


### v0.11.0

- The exam module reads selected published posts and approved official evidence in two bounded batch queries within a read-only repeatable-read snapshot. It reuses the RAG official-evidence query for the latest approved PDF. Manual catalog records have notice-level citations, and PDF-backed posts with stale evidence expose unknown fields.
- Syllabus analysis normalizes literal topic labels and keeps the official wording and citations for each occurrence. Parsing respects bracketed qualifiers and screens exclusions and unresolved references. Planning uses exact matches, verified selection stages, and localized templates. No candidate data or AI provider is required for these operations.
- Opt-in semantic proposals use the existing embedding adapter outside the read transaction and share the per-account chat AI budget. A second snapshot verifies that the evidence remained current before returning the response. Similarity is advisory and has no role in confirmed coverage or guidance.


### v0.12.0

- The discovery module separates static HTML extraction, the guarded HTTP transport, polling, staging, and administrator intake. The RRB Chandigarh adapter classifies notices and amendment candidates and extracts a CEN and available date. Its parser has no network access.
- PostgreSQL leases coordinate polls across instances and fence stale workers. Source state stores listing validators, next schedule, and last success and failure. The HTTP layer enforces a per-host request gap, robots rules, explicit redirect checks, and finite response and file caps. Retry backoff and `Retry-After` govern the next poll.
- A source checksum deduplicates identical PDFs. New bytes at a known URL or under a previously seen notice identifier are flagged for amendment review. A separate worker validates staged PDFs with the existing PDFBox text extractor. Approved intake uses the existing catalog and document pipeline and creates a draft awaiting manual publication review.


### v0.12.0 live-source follow-up

SSC uses the unauthenticated JSON endpoint reached by its official notice board. The adapter admits one exact listing query and a single-file official PDF path. It never follows listing redirects supplied as record data. The existing worker handles validated PDFs without a browser, and per-source leases and backoff isolate timeouts and TLS failures. Manual UP Police submissions share the bounded inbox and text worker without making outbound requests to that site.

Manual uploads use the discovery inbox and its existing text and draft import workers. After manual notice import, structured extraction and an English quick summary use independent persistent scheduling and existing provider queues. Amendment candidates remain separate from active recruitment evidence.

### v0.13.0 amendment review

The amendment service links administrator-verified inbox records to a locked public recruitment. Linking snapshots the catalog, withdraws it and attaches the revised PDF through the existing document pipeline in one transaction. Activation records the final snapshot, verifies the current extraction and catalog, republishes the recruitment, clears obsolete decisions and enqueues re-evaluations and indexing in one transaction. The cancellation branch records the verified withdrawal. PostgreSQL workers claim pending work with row locks. Existing chat retrieval filters by the exact document, approved review and post. Vector reuse requires identical embedding input, post and model/chunk configuration.

### v0.14.0 personalized in-app notifications

Publication and amendment activation enqueue candidate/post work within the catalog transaction. A synchronous profile-change listener schedules matching for the edited candidate against published posts. Each worker invocation processes up to 32 items in separate transactions. PostgreSQL row locks with SKIP LOCKED support multiple instances. A worker locks the account, checks the publication edition, and uses the deterministic eligibility engine. Insertion into the inbox and acknowledgement commit together. Delivery exceptions roll back and retry with exponential delay before terminal failure on the fifth attempt.

### v0.15.0 registered email alerts

Event fan-out writes both channel queues in one PostgreSQL statement. Email work requires a verified registered account and email opt-in. Workers serialize mail per recipient with an account lock and use the shared deterministic eligibility check before sending. Match and digest delivery rechecks the current edition, preferences and consent generation. An hourly sweep finds application deadlines using the Asia/Kolkata date. Repeated sweeps deduplicate by edition and reminder day.

The mail worker handles one recipient and at most 40 items per poll. HTML and plain text include the official link and independent-service disclaimer. SMTP errors retry after 30, 60, 120 and 240 seconds. The fifth failure ends that work item. SMTP acceptance and PostgreSQL commit are separate operations. A lost acknowledgement or crash between them can lead to duplicate mail.
