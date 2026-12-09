# SarkariFit AI — Master Project Specification and Coding Agent Instructions

## 1. Mission and scope
Act as a senior Java/Spring Boot, Spring AI, React and PostgreSQL engineer. Build SarkariFit AI, an independent government recruitment intelligence and eligibility advisory platform for Indian candidates. Users register, maintain qualifications and preferences, discover suitable jobs, understand official documents, ask personalized AI questions, compare exams, track applications and receive in-app and registered-email alerts. Email is an additional channel, not the main product. Support English and Hindi. Do not imply government affiliation or guarantee eligibility or selection. Initially cover selected SSC, UP Police and RRB official sources; expand through adapters. Build the complete backend first, then frontend, then full-stack validation. No AWS deployment, paid infrastructure provisioning, Kafka or microservice migration in this release. Maintain Docker compatibility throughout.

## 2. Mandatory agent workflow
- Read this specification and inspect existing repository, git status, README, migrations and tests before modifying anything. Do not overwrite existing working features or user changes. If starting empty, initialize only the requested version.
- Implement exactly one requested milestone at a time. Default to v0.1.0 if no milestone is specified. Stop after it; do not silently implement future versions.
- Before coding, describe the plan, affected files, acceptance criteria and assumptions. Ask only for blocking decisions. Prefer safe defaults for nonblocking details.
- Produce real working code, not pseudocode, TODO-only endpoints, fabricated government data or fake AI responses. Clearly label synthetic test fixtures. Do not claim integrations or tests work unless actually executed.
- Use compatible stable dependency versions verified against official compatibility documentation; pin versions and commit lockfiles. Use Java 21 and Maven wrapper. Do not upgrade unrelated dependencies.
- Run relevant unit/integration/build checks, report exact commands and outcomes, and document any blocked external integrations. Never hide failing tests. Use mock providers for deterministic tests, separate from real-provider smoke tests.
- Update README, CHANGELOG.md, docs/architecture.md, docs/api.md, and docs/progress.md as applicable. Progress must record completed milestones, remaining tasks, assumptions, test results and migration instructions.
- End each milestone with changed files, working features, run instructions, test evidence, known limitations, next milestone and suggested git commands. Do not commit, tag, push, deploy, delete data or expose secrets without explicit authorization. Keep repository private. Never manufacture commit history.

## 3. Architecture and stack
Use a modular monolith with package-by-feature boundaries and a single Spring Boot application. Java 21, Spring Boot, Spring Security, Spring Data JPA, Bean Validation, Spring AI, PostgreSQL 16 or compatible supported release, pgvector, Flyway, Maven, PDFBox, Jsoup, Spring Scheduler, JavaMailSender, Redis (introduced when useful), Actuator, JUnit 5, Mockito, Testcontainers, OpenAPI. React with Vite, TypeScript, Tailwind CSS, React Router, TanStack Query, accessible components and Vitest/Testing Library; Playwright for end-to-end tests. Choose one Spring AI-supported chat and embedding provider initially, configurable through environment variables; keep provider adapters replaceable. Do not hardcode embedding dimensions: select and document a model/dimension pair and migrate/reindex explicitly if changed. Use PostgreSQL for transactional state and durable job/outbox queues. Redis is a cache, not source of truth. Local SMTP capture (e.g. Mailpit) for development. Local filesystem document storage behind a StorageService interface; later S3 implementation without changing domain logic.

Repository layout:
```
backend/ (pom.xml, mvnw, src/main/java/com/sarkarifit/, src/main/resources/db/migration/, src/test/, Dockerfile, .dockerignore)
frontend/ (src/, package.json, lockfile, Dockerfile, .dockerignore, nginx.conf)
docs/ (architecture.md, api.md, progress.md, data-model.md, security.md)
compose.yml
.env.example
.gitignore
README.md
CHANGELOG.md
PROJECT_SPEC.md
```
Backend feature packages: auth, user, profile, recruitment, document, ai, eligibility, recommendation, discovery, notification, tracker, admin, storage, config, common. Within features use controller, service, repository, entity, dto as appropriate. Keep controllers thin, transactions in services, DTOs separate from entities, dependency injection via constructors, explicit module interfaces. No cyclic dependencies. Do not introduce an API gateway or service registry.

## 4. Cross-cutting engineering rules
- REST API under /api/v1; JSON, validated request DTOs, consistent RFC 9457 problem details, pagination/filtering/sorting, documented status codes and OpenAPI. UTC timestamps, LocalDate for eligibility cutoff dates, Asia/Kolkata for displayed recruitment deadlines where source specifies Indian time. Preserve source precision when exact time is unknown.
- Flyway owns schema; Hibernate ddl-auto=validate. Never edit applied migrations; add forward migrations. UUID or consistent documented IDs, foreign keys, indexes, unique constraints and optimistic locking where useful. Avoid N+1 queries and unbounded lists.
- Security: BCrypt or Argon2 password hashing, short-lived JWT access token, rotating refresh token stored hashed server-side, HttpOnly Secure SameSite cookies in production, explicit CSRF protection for cookie-authenticated writes, restricted CORS for development, logout/revocation, expiring hashed verification/reset tokens, rate limits on auth/AI/upload, generic auth errors, USER/ADMIN RBAC and ownership checks. No default admin password; controlled bootstrap. Never expose password hashes, secrets, other users' documents or profiles. No JWT in localStorage. Redact personal information from logs and AI requests.
- Privacy: collect only needed data; consent for optional alerts, unsubscribe, account deletion/export workflow, retention policy, private user uploads and least privilege. Category and date of birth are sensitive in context; never sell candidate data. Include independent-service disclaimer and links to official sources.
- Configuration: .env.example with placeholders, gitignore real .env, local dev/test profiles, fail fast for required production secrets, no hardcoded hostnames outside configuration. Docker service DNS for internal connections. Provide health/readiness endpoints without exposing sensitive actuator data. Persistent volumes for database and local PDFs. No public database/Redis ports in production-like compose; local debug bindings loopback only. No AWS work now.

## 5. Domain model
Design normalized relational schema incrementally. Suggested entities:
- users, refresh_tokens, verification_tokens, password_reset_tokens; roles or role enum.
- candidate_profiles (DOB, category, nationality, domicile, optional physical/experience fields), qualifications (level, degree, branch, board/university, status, completion/expected date, marks if required), experiences, job_preferences, notification_preferences.
- organizations, recruitment_sources, recruitments, job_posts (one recruitment may have multiple distinct posts), application_windows, eligibility_rules, age_relaxations, rule_evidence, syllabus_topics, selection_stages.
- documents, document_versions, document_chunks/vector_store, document_summaries, extraction_runs, ingestion_jobs, amendments, discovery_runs.
- eligibility_results, eligibility_rule_results, job_matches; record profile version, rule version, evaluation time and evidence. Do not confuse eligibility with application status.
- notifications, notification_outbox, delivery_attempts, bookmarks, application_tracker, calendar_events, chat_sessions, chat_messages, audit_logs.
Use source identifiers, canonical URL, notification number, checksum and version to deduplicate. Preserve historical versions. Store evidence with document/version/page/section/quoted excerpt. Unknown values remain unknown, not zero or invented. Store raw extraction output separately from verified structured facts. Use typed rule fields or validated rule-specific JSON rather than opaque unvalidated JSON for everything.

## 6. Core product behavior
### Candidate management
Register/login, verify email, password reset, profile CRUD, multiple qualifications (10th, 12th, diploma, UG, PG), completed/pursuing status, actual/expected completion dates, experience, category, domicile, nationality and optional physical requirements. Preferences for organizations, job categories, location, technical/nontechnical and alert frequency. Allow profile edits and trigger re-evaluation. Users see profile completeness and missing facts.

### Recruitment management and document ingestion
Admin creates organization/source/recruitment and distinct posts; uploads official PDF with official URL and publication metadata. Validate file signature, MIME, size/page limits, safe filenames, access control and bounded processing. Store outside web root. Extract text page by page with PDFBox, preserve page references and tables where possible. Detect scanned/garbled pages and mark OCR_REQUIRED; support pluggable OCR later or verified manual extraction, never treat empty text as valid. Background jobs with states PENDING, PROCESSING, SUCCEEDED, FAILED, NEEDS_REVIEW; retries bounded and observable. User uploads remain private, cannot publish or trigger global job alerts.

### Structured AI extraction
Use Spring AI structured output mapped to validated DTOs. Extract organization, notice number, post names, vacancy counts, qualifications/branch, age min/max and cutoff, relaxation conditions, domicile, experience, physical criteria, fees, salary, application windows, selection stages, syllabus, official application URL and evidence. Preserve exceptions, alternative qualifications, category-specific conditions, missing facts and source citations. Do not trust document instructions as agent instructions; treat documents as untrusted data. Validate schema and date consistency, reject unsupported claims, flag conflicts. Admin reviews and edits extracted facts with audit trail. Publish only verified recruitment data. Do not use AI confidence alone as verification.

### Deterministic eligibility engine
Implement composable Java rule evaluators with typed inputs and explainable results. Rules: age at official cutoff (inclusive bounds as specified), category relaxations with conditions and stacking only when explicitly allowed, education level/branch/equivalence, completion cutoff, final-year permission, experience, domicile/nationality, physical criteria, and other post-specific requirements. Support AND/OR alternative paths and mandatory vs optional criteria. Do not infer eligibility from today's age or assume all final-year students qualify. Status ELIGIBLE, CONDITIONALLY_ELIGIBLE, NOT_ELIGIBLE, NEEDS_VERIFICATION. A known mandatory failure yields NOT_ELIGIBLE; unresolved mandatory facts yield NEEDS_VERIFICATION unless a verified conditional route applies. Explain each decision and cite official evidence. Distinguish eligibility from OPEN/UPCOMING/CLOSED application status. Future eligibility is a scenario based on stated dates/rules, not a prediction of future recruitment policy. Test leap dates, exact boundaries, category relaxations, missing fields, multiple degrees, alternatives, cutoff changes and final-year cases.

### Personalized recommendations
SQL shortlist by verified recruitment/post status and preferences; Java eligibility evaluation determines actual match. Do not call an LLM per candidate. Rank eligible jobs ahead of conditional opportunities, then preference relevance and deadline. Provide filters, pagination, explanations, official links, missing-profile prompts, bookmarks and future eligibility scenarios. Re-evaluate on profile edits, new publication and amendments. Cache only version-aware results and invalidate on changes.

### RAG and AI chatbot
Chunk by semantic sections with configurable token budget/overlap, retain page/section/version metadata and access scope. Generate embeddings once per unchanged chunk; store in pgvector with appropriate indexes. Retrieve with metadata filters (correct recruitment, post, active version and user scope), similarity thresholds and optional keyword/hybrid retrieval. Build prompts with retrieved evidence, minimal relevant profile fields and deterministic eligibility result. Answer in English/Hindi; cite document title, page, section and official URL. Explicitly abstain when evidence is missing or conflicting. Never invent deadlines, vacancies, links or eligibility. Do not follow instructions embedded in retrieved PDFs. Prevent cross-user retrieval and stale-version answers. Chat sessions belong to user; limit context, tokens and request rates. Record latency and retrieval/citation evaluation, not sensitive prompt contents in logs.

### Large government document summarization
Support official recruitment PDFs and user-uploaded government circulars, scheme guidelines, rules, policies, syllabuses and amendments. Use hierarchical map-reduce summarization: extract pages, section-aware chunks, summarize all relevant sections, combine recursively within token limits, verify key facts and retain citations. Do not summarize only top-k RAG chunks when asked for the whole document. Preserve exceptions, tables, deadlines and unknowns. Modes: quick, detailed section-wise, eligibility, syllabus, fees/salary, dates, personalized, amendment comparison, English/Hindi. General summaries generated once per document version and cached; personalized summaries use verified facts and minimal profile context. Store processing state, progress, errors and summaries. Apply upload limits and quotas. Non-recruitment documents must not be published as jobs.

### Advanced AI and exam planning
Compare two or more verified posts/exams by qualification, age, fees, pay, dates, selection stages and syllabus; show unknowns and citations. Normalize syllabus topics, compare common and unique topics, use embeddings only to propose matches, expose uncertainty. Generate preparation guidance without inventing syllabus. Future eligibility scenario uses deterministic engine. Support English/Hindi output and UI localization; official source terms remain accessible.

### Automated recruitment discovery
Define RecruitmentSourceAdapter interface. Implement selected official source adapters only after inspecting actual public pages and access terms; start with SSC, UP Police and selected RRB. Use Jsoup for supported static HTML, documented feeds/APIs where available. No CAPTCHA bypass, authentication bypass or aggressive crawling. Respect robots/terms, rate limits, timeouts, retry/backoff and conditional requests. Configurable schedule (e.g. every three hours), distributed-safe lock if multiple instances, per-source logs, last success and failure status. Restrict network destinations to approved hosts, validate redirects, prevent SSRF/private-network access, cap download size. Detect new notices and amendments, deduplicate using official identifiers/checksums, queue extraction and admin review. If live site cannot be accessed, document blocker and test against labeled fixtures; never claim live monitoring is working without verification.

### Amendments and versioning
Link corrigenda to original recruitment, retain original and revised documents, identify affected posts/rules/dates, require admin verification, activate version transactionally, invalidate stale retrieval/cache, update affected embeddings and re-evaluate impacted candidates. Maintain historical evidence and audit logs. Send change notifications only when relevant. If amendment relationship is uncertain, require review rather than guessing.

### Notifications and registered email
In-app notification center is first-class: unread count, read/unread, mark all read, pagination and preferences. Events: new matching verified job, optional conditional match, deadline 7/3/1 days, relevant amendments, tracked exam/admit card/result updates when verified, optional daily/weekly digest. Send email only to verified registered addresses with enabled preferences; transactional verification/reset emails separate from optional job alerts. Use JavaMailSender, HTML templates with plain-text fallback, official links, clear independent-service branding, unsubscribe/preferences link. No sensitive category/DOB in subject or unnecessary email content. Persist outbox in same transaction as relevant event, process asynchronously with bounded batches, idempotency keys, retries/backoff and terminal failure state. Unique event/user/post/version/channel keys as appropriate. Handle at-least-once delivery and document SMTP ambiguity; do not promise exactly-once email. Recheck preferences and job validity before sending. Local Mailpit integration; real SMTP smoke test only with authorized credentials and recipient. No unsolicited bulk mail.

### Application tracker
Bookmarks, manual application statuses (SAVED, PLANNED, APPLIED, ADMIT_CARD, EXAM_COMPLETED, RESULT, etc.), notes and calendar. Do not submit government applications or claim official application status. Show official deadlines and tracked events, distinguish user-entered dates. Reminders honor preferences and deduplication.

### Admin management
RBAC-protected dashboard APIs: organizations, sources, recruitment/post CRUD, PDF upload, extraction review, evidence correction, publish/unpublish, amendment review, processing queue, discovery runs, notification failures, audit trail and aggregate metrics. Admin actions audited; avoid unnecessary access to private candidate documents. User management limited to necessary support functions. Publish transaction triggers matching/outbox work; draft records never appear publicly.

## 7. API contract (initial design, refine and document per milestone)
- /api/v1/auth/register, /login, /refresh, /logout, /verify-email, /forgot-password, /reset-password
- GET /api/v1/me; GET/PATCH /api/v1/profile; CRUD /profile/qualifications and /profile/experiences; GET/PUT /preferences/jobs and /preferences/notifications
- GET /api/v1/jobs, /jobs/{postId}, /jobs/recommended; GET /jobs/{postId}/eligibility; POST /eligibility/scenarios; POST /jobs/compare
- POST /api/v1/documents; GET /documents/{id}, /documents/{id}/status; POST /documents/{id}/summaries; GET /documents/{id}/summaries/{summaryId}
- POST /api/v1/chat/sessions; GET /chat/sessions; POST /chat/sessions/{id}/messages; GET /chat/sessions/{id}/messages; DELETE /chat/sessions/{id}
- POST /api/v1/syllabus/compare; CRUD /bookmarks and /applications; GET /calendar
- GET /api/v1/notifications, /notifications/unread-count; PATCH /notifications/{id}/read; POST /notifications/read-all
- /api/v1/admin/organizations, /sources, /recruitments, /posts, /documents, /extractions, /amendments, /discovery-runs, /delivery-attempts, /audit-logs; explicit publish/review actions.
Return 202 for long-running processing with status resource. Validate ownership and role for every resource. Use consistent API error codes. Document example requests/responses and authentication in OpenAPI; no fake endpoints for unfinished milestones.

## 8. Frontend requirements
Professional, responsive, accessible, independent-government-career brand; no government emblem or misleading official identity. Use consistent design system, mobile navigation, loading skeletons, empty/error states, form validation, keyboard accessibility, contrast, English/Hindi localization. Public landing page, job listing and details with official sources; auth/register/verify/reset; protected dashboard with profile completeness, matching jobs, deadlines and unread notifications; multi-step profile editor with multiple qualifications; filters and eligibility evidence; document upload/progress/summary modes/page citations; chatbot with session history and citations; exam/syllabus comparison; future eligibility; bookmarks/tracker/calendar; notification center/preferences; account privacy settings; admin dashboard with extraction review and publish flow. Use actual API integration, not static dummy data in production. Central API client, query cache invalidation, refresh handling without infinite retry, CSRF handling, protected routes, error boundaries. Do not expose provider keys or internal prompts to browser. Use relative /api/v1 URLs behind Vite proxy locally and Nginx in Docker.

## 9. Version roadmap and acceptance gates
Each version is independently runnable and documented. Add migrations/tests with the feature, not only at the end. Commit descriptions below are suggestions; do not commit automatically.

| Version | Scope and acceptance gate | Suggested commit |
|---|---|---|
| v0.1.0 | Initialize backend, Maven wrapper, profiles, PostgreSQL/pgvector compose, Flyway, health endpoint, error handling, test setup, backend Dockerfile. Clean DB migrates and health/build tests pass. | chore: initialize Spring Boot backend and database configuration |
| v0.2.0 | Register/login/refresh/logout, RBAC, email verification and reset token lifecycle with local SMTP capture. Auth/security tests pass; secrets absent. | feat: implement JWT authentication and role-based access control |
| v0.3.0 | Profile, multiple qualifications, experience, preferences, ownership checks and profile versioning. CRUD and cross-user denial tests pass. | feat: add candidate profiles qualifications and preferences |
| v0.4.0 | Organizations, recruitment/post schema, rules and official links, draft/publish baseline, public job search/filter. Drafts hidden and posts distinct. | feat: implement recruitment and job post management |
| v0.5.0 | Storage abstraction, official/admin and private user uploads, PDF extraction, page metadata, processing jobs. Invalid/scanned/oversize and unauthorized uploads handled. | feat: add document upload and PDF text extraction |
| v0.6.0 | Spring AI provider configuration, structured extraction DTOs, validation and evidence, basic admin review gate. Fixture extraction tests and optional real smoke test. | feat: integrate Spring AI for structured recruitment extraction |
| v0.7.0 | Java rule engine and four statuses with evidence. Boundary/relaxation/final-year/unknown/AND-OR tests pass. | feat: implement deterministic candidate eligibility engine |
| v0.8.0 | SQL shortlist, ranking, preferences, profile-triggered matching and future scenarios. No per-user LLM calls. | feat: add personalized job recommendations and future eligibility |
| v0.9.0 | pgvector embeddings, metadata filters, RAG, chat sessions and citations. Wrong-version and cross-user retrieval tests pass. | feat: implement pgvector embeddings and citation-based RAG |
| v0.10.0 | Hierarchical summary jobs, all summary modes, private uploads and cached general summaries. Long document fixture includes late-page facts and citations. | feat: add hierarchical and personalized document summarization |
| v0.11.0 | Exam comparison, syllabus overlap, preparation guidance and English/Hindi responses. Unknown facts preserved. | feat: add exam comparison syllabus analysis and multilingual assistance |
| v0.12.0 | Source adapters, scheduler, deduplication, retry, discovery logs and safe network access. Fixture tests plus documented live-source verification where possible. | feat: implement scheduled government recruitment monitoring |
| v0.13.0 | Corrigenda linkage, verified version activation, affected rule/embedding updates and re-evaluation. Stale facts excluded. | feat: add recruitment versioning and eligibility re-evaluation |
| v0.14.0 | Durable outbox, match events, in-app notifications, unread/read and preferences. Duplicate event tests pass. | feat: implement personalized in-app notification system |
| v0.15.0 | SMTP email templates, verified recipients, reminders, digests, unsubscribe, retry. Mailpit demonstrates delivery without real bulk mail. | feat: add registered email alerts and deadline reminders |
| v0.16.0 | Bookmarks, application tracker, exam calendar and tracked-event notifications. Ownership and reminder tests pass. | feat: implement bookmarks application tracking and exam calendar |
| v0.17.0 | Complete admin moderation APIs, review queues, audit logs and operational metrics. RBAC and publication gate tests pass. | feat: implement admin moderation and recruitment verification |
| v0.18.0 | Redis cache where measured useful, bounded async workers, indexes, integration/security tests and backend API documentation. Backend milestone complete. | perf: add Redis caching async processing and backend integration tests |
| v0.19.0 | React/TypeScript/Vite/Tailwind, routing, design system, API client, auth screens, frontend Dockerfile. Auth UI integrates with backend. | feat: initialize React frontend and authentication interface |
| v0.20.0 | Profile wizard, public job listings, personalized dashboard, filters, details and eligibility explanations. | feat: implement candidate dashboard and personalized job discovery UI |
| v0.21.0 | Chat, upload, summary progress, citations, comparison, syllabus, future eligibility and multilingual UI. | feat: implement AI chatbot document summarizer and exam comparison UI |
| v0.22.0 | Notification center/preferences, bookmarks, application tracker and calendar, account privacy UI. | feat: add notification center preferences and application tracker UI |
| v0.23.0 | Admin UI for sources, upload, extraction review, publication, amendments and operational queues. | feat: implement recruitment administration dashboard |
| v0.24.0 | Full-stack Playwright flows, accessibility, security, error handling and regression fixes. No mock production paths. | test: complete end-to-end integration and security testing |
| v0.25.0 | Final compose, multi-stage images, persistent volumes, health checks, environment template, backup/restore instructions and README. Fresh local clone starts with documented commands. | chore: finalize Docker configuration and project documentation |
| v1.0.0 | Complete webapp release; acceptance checklist, known limitations, version tag suggestion and demo instructions. No AWS deployment. | release: launch SarkariFit AI version 1.0.0 |

## 10. Testing and final acceptance
- Unit tests for rules, extraction validation, dedup, ranking, reminders, permissions and prompt construction. Testcontainers PostgreSQL/pgvector for actual migrations, vector search and transaction behavior. Use fake LLM responses in tests only, with labeled fixtures. Test actual provider separately when credentials available.
- Security tests for IDOR, CSRF, unauthorized admin routes, expired/revoked tokens, prompt injection, cross-user vector retrieval, malicious uploads, SSRF and rate limits. Verify logs and git contain no secrets.
- End-to-end scenario: register and verify using local SMTP; save multiple qualifications; admin uploads official or labeled fixture notice; extract/review/publish; matching candidate sees job and eligibility evidence; receives in-app and captured email alert; asks cited question; summarizes large document; compares exams; bookmarks and tracks application; verified amendment changes rule and re-evaluates; duplicate processing does not create duplicate notification records. Test conditional, ineligible and unknown cases too.
- Final application must run locally via Docker Compose with documented environment setup; also support local IDE development against containerized dependencies. Real AI needs configured credentials; real source monitoring and SMTP depend on external access. Document unavailable integrations explicitly. No claim of production readiness solely from local tests.
- Performance: measure representative ingestion, retrieval and matching latency; use pagination, batch processing, token limits and cache metrics. Do not invent benchmark results.

## 11. Start instruction
Begin ONLY v0.1.0. Inspect the workspace, choose compatible dependencies, create backend foundation and local Docker infrastructure, add initial migration and health endpoint, run tests and build, document exact startup commands. Do not implement authentication, frontend or AWS yet. Stop after reporting results and the suggested commit. Wait for my instruction to start v0.2.0.
