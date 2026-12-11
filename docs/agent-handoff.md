# Agent Handoff

## Current scope

v0.15.0 builds on v0.14.0 commit `88dff64`. The roadmap is in `SarkariFit_AI_MASTER_SPEC.md`. Flyway V16 adds the optional email queue, SMTP attempt history and rotating subscription identity. Scheduled reminders reuse the existing notification and eligibility modules. See the [email API](api.md#registered-email-alerts).

## Implementation notes

- Java 21, Spring Boot, PostgreSQL 16 with pgvector, Flyway, and Hibernate schema validation. Use the Maven Wrapper in `backend/`.
- V3 initializes schema only. Candidate services initialize singleton settings lazily under an account row lock. Account and authentication APIs stay on their existing entry points.
- The profile revision covers profile fields, qualifications, experience, and job preferences. Recommendation cache invalidation consumes `CandidateProfileChangedEvent` after commit and removes entries for previous revisions. The event is in-process. Notification preferences have their own persistence and do not trigger matching revisions.
- The API uses GET/PATCH for the profile and CRUD for its qualification and experience collections. Null PATCH fields retain existing values. See [API reference](api.md).
- V4 adds organizations, sources, notices, job posts, and typed rule data. The notice row is the publication boundary and lock target. Posts have their own IDs and codes. A publication timestamp is required by both public job queries.
- Source and official links are stored without fetching them. Administrators confirm provenance before publishing. Dates are inclusive calendar days in India. Missing facts stay nullable, and application status is independent of eligibility. Future modules can use stable recruitment and post IDs when adding document and evidence associations.

- V5 adds document metadata, pages, jobs, and upload counters. Private routes filter by owner and scope. Admin routes filter by official scope. Official document metadata links to an existing recruitment without changing its publication state.
- PDFBox extracts text locally. Pages use one-based numbers. Readable text remains available when another page needs OCR. The worker claims one PostgreSQL job at a time using a lease and a claim token. Page inserts and the terminal state commit together.
- The local storage adapter uses generated UUID keys. All worker instances serving the same database need access to the same storage root. Compose uses the existing named volume. Keep stored blobs and PostgreSQL data together when backing up.

- V6 adds extraction runs with separate raw, proposed, and reviewed facts. The provider is opt-in via `APP_EXTRACTION_ENABLED` and `OPENAI_API_KEY`. Fixtures replace only the provider in automated integration tests.
- Approval requires evidence and the current draft fingerprint. The publication gate checks the latest official PDF and latest run. Review stores the approved snapshot separately from the existing catalog fields. Use the reviewed facts and source URLs for later eligibility work.

- V7 adds typed post policies, optional final-year facts, and latest candidate decision records. The policy contributes to the V6 snapshot when present. Admins write it against a draft, and review binds document-backed publication to the latest official evidence.
- Java evaluates mandatory and optional ALL/ANY rules using the account-locked candidate snapshot. The latest result is overwritten per account and post and carries both version identities and official evidence. Applications and eligibility keep separate statuses.

- V8 adds `job_matches` as a replaceable cache. Recommendation requests shortlist up to 200 posts in PostgreSQL, evaluate with the existing eligibility engine, then paginate by eligibility tier, preference fit, deadline, and post ID. A changed profile revision or rule fingerprint causes a fresh calculation. Each request filters against current publication state.
- Scenarios are read-only and hold the published rule and cutoff dates fixed. Explicit qualifications are projected as completed on the supplied dates. Ongoing work extends only when requested. Scenario inputs and results do not update candidate records.

- V9 adds chat sessions, version-scoped turns, per-account rate counters, and pgvector indexes. Private data requires owner access and explicit provider consent. Official indexing uses only approved, post-specific evidence and shared notice fields. Document UUID and extraction run UUID together identify an official evidence version. Publication, latest document, and latest review are rechecked before a response is saved.
- Indexes are populated on the first question under a transaction-scoped advisory lock. The index identity includes the embedding model, chunk settings, and algorithm revision. Keep `text-embedding-3-small` and 1536 dimensions paired with V9. A dimension change requires a forward migration and reindex. The SQL search uses exact cosine distance within a bounded scope. It is intentionally small enough to use the scope and chunk B-tree keys.
- Prior questions can clarify follow-ups only within the current evidence version. Historical versions stay in PostgreSQL and are excluded from the history API. The provider sees redacted content and, when requested, only the Java eligibility and application statuses. No candidate facts or previous generated answers are inserted into prompts.

- V10 adds the summary job and cache table. Jobs claim one row with PostgreSQL `SKIP LOCKED` and heartbeat between provider calls. Expired claims can be reclaimed, and stale tokens cannot finish or overwrite newer claims. A dedicated summary scheduler keeps slow calls off the existing document and extraction schedulers.
- General modes map every readable page in order, grouped by detectable headings and token budget, then recursively reduce bounded groups of cited findings. Key facts, exceptions, conflicts, and explicit unknowns carry through independently of highlight selection. Per-section modes retain the cited findings. Amendment comparison pairs explicit PDFs and requires evidence from both sides for a claimed change.
- Private PDF requests need consent and the owner. Published official requests use the current reviewed PDF. The administrator route can summarize draft official PDFs. Official general results can be shared when the requesting user has access to the source. Personalized output uses only approved post excerpts for the provider and attaches a Java assessment locally. The cache binds those results to the owner, profile revision, rule fingerprint, review, and India calendar date.

- The exam module batches published post metadata and the current approved review in a read-only repeatable-read transaction. PDF-backed posts require current approved evidence. Published manual postings use existing catalog fields and link to the notice without page citations. Comparison preserves null facts and renders display labels and guidance in English or Hindi.
- Syllabus overlap uses literal matches after Unicode, case, whitespace, suffix punctuation, and dash normalization, and retains the official term from each post. It requires supporting text in the approved quote. Exclusion and reference clauses are withheld. Preparation uses confirmed topics and cited selection stages, with an official-source check when details are incomplete.
- Optional suggestions use the existing RAG embedding adapter and share the account budget in `chat_rates`. Requests send only bounded, screened official topic labels. Provider failures degrade to the deterministic response. Suggestions have no effect on topic overlap or preparation. Evidence is rechecked if suggestions are requested.
- V0.11.0 adds no schema migration. Keep the existing review and publication boundaries when adding new sources.

- V11 adds source leases and validators, persistent run logs, and a bounded notice inbox. The RRB Chandigarh adapter uses an approved-host transport with validated DNS, TLS, robots rules, path restrictions, and bounded requests. Discovery is opt-in. Network polling and staged PDF work use separate scheduler threads.
- The inbox records the official identifier, URL, checksum, and text coverage. Byte-identical notices deduplicate per source. Same-URL revisions and additional files for an existing identifier are amendment candidates. Import creates a new unpublished recruitment through the existing catalog and document services. A worker queues structured extraction after readable PDF processing when the provider is enabled.
- Keep discovery intake independent of published evidence. Amendments cannot be imported through the draft-only action. Future amendment activation should consume the staged evidence through an explicit, transactional administrator review.

- V12 seeds SSC and manual UP Police source entries and stores validated download counts and the manual submitter. SSC uses an exact, bounded public JSON request and a single-file official attachment path. It uses the existing scheduler and guard checks, so no browser runtime or cloud-specific setup is required. SSC does not treat the listing ID or creation timestamp as the official notice number or issue date.
- The UP Police manual endpoint accepts a PDF an administrator obtained through normal access and its official notice URL. The backend never fetches that URL. It checks the PDF and stages it through the same text extraction and review workflow. Do not add UP Police polling without written permission or an authorised feed.
- The regional RRB TLS diagnostic detected a Trellix re-signing issuer and a leaf for `*.indianrailways.gov.in`. The requested hostname `www.rrbcdg.gov.in` fails SAN matching. Importing an inspection root alone cannot resolve the mismatch. The national portal returned an access rejection for its robots file. The existing RRB scheduler records failures and backs off independently of SSC.

## Known limits

RRB Chandigarh's static adapter is verified with labeled fixtures. Windows and local Docker live connectivity is blocked by the certificate chain and hostname mismatch. SSC has been verified in local Docker. UP Police automation remains prohibited, and the administrator upload path has synthetic integration coverage. Discovery processes a bounded window of PDF links per run and keeps up to 32 MiB of pending PDF payloads per source. Full listing rechecks occur at least daily when runs succeed. Staged PDF bytes are removed on import or dismissal, while the inbox retains metadata and deduplication history.

Syllabus comparison reads the approved excerpt for each selected post. It does not expand external annexures, translate source terms, or infer topic equivalence. Up to 24 cited topics per post enter comparison. Optional matching considers up to 60 labels and returns up to ten suggestions. A topic shown for one post can appear elsewhere in the full notices.

Summary inputs are limited to 500,000 readable characters per PDF and 320 chunks total per job. OCR pages remain visible as coverage gaps. Heading and table interpretation depend on PDFBox text order and can need manual review. General mode summaries are advisory. Amendment comparison has no automatic corrigendum linking. Terminal summaries retain their failure status, and interrupted attempts may repeat provider calls. Live OpenAI smoke verification is separate from the automated test fixtures.

The first answer may take longer while the index is built. Chat handles up to 60,000 text characters and 400 chunks per source, with up to 30 questions per session and six retrieved chunks per answer. Private chat skips pages flagged for OCR. Official chat covers reviewed quotes, so unreviewed details can lead to abstention. Quoted evidence and numeric tokens are checked by the server. Generated prose can still misinterpret a source. Recognizable identifiers are redacted, and consent is required before sharing private text with OpenAI.

Recommendation rank is scoped to the bounded shortlist. Narrow the filters when it is truncated. Technical focus uses the current category labels. Profile-triggered refresh happens on the next recommendation request. Admins create eligibility policies from verified official evidence. Free-text requirements and legacy gaps require manual verification. Final-year declarations are self-reported and eligibility remains advisory. The catalog relies on manual verification. The document worker flags unreadable pages for review. OCR, table reconstruction, document revision history, raw downloads, and document deletion are outside this release. Extraction accepts only successfully processed official PDFs with up to 60,000 source characters. Reviewers handle semantic accuracy and apply catalog changes manually. Provider redaction covers recognizable identifier patterns. Submit only official PDFs that are appropriate to share with the provider. The worker runs PDFBox in-process with bounded file, page, and output sizes. A process crash between writing a blob and committing PostgreSQL metadata can leave an unreferenced local file.

## Run and verify

Set local `DB_PASSWORD` and `JWT_SECRET` in `.env` using `.env.example`, then run `docker compose up -d --build`. From `backend/`, run `.\mvnw.cmd clean package` on Windows or `./mvnw clean package` on Unix with Docker running for integration tests. See [progress](progress.md) for observed results.

## Next milestone

v0.16.0 covers bookmarks, application tracking, the exam calendar and tracked-event notifications. Begin only on explicit request. Prior live PDF acceptance remains a manual follow-up.

### Historical v0.12.0 administrator-assisted intake follow-up

The v0.12.0 follow-up adds Flyway V13, regional RRB upload, optional remarks and notice numbers, four notice kinds, staging retry and automatic quick summary after reviewed import. Review and publication use existing APIs. See the manual upload walkthrough in docs/api.md. RRB region is determined by the URL. Manual and automatically discovered RRB evidence share checksum checks. The deployed SSC evidence above predates this follow-up.

The user deferred manual acceptance and local deployment. The next manual check requires an administrator-supplied original RRB PDF and UPPRPB PDF, their official direct URLs, and local deployment authorization. Verify both uploads, checksums, provider-backed output and restart persistence. Scanned pages require review because the installed pipeline detects OCR requirements without an OCR engine. Amendment activation and user alerts remain future work.

Final automated verification: Maven clean package passed 93 tests with 0 failures, 0 errors and 0 skipped. Testcontainers applied Flyway V13. The separate backend Docker image build and Compose configuration validation passed. Actual board PDFs, live provider output for those files, and a persistent Compose restart are deferred to manual acceptance.

### v0.13.0 verification

Maven clean package passed 94 tests with 0 failures, 0 errors and 0 skipped. PostgreSQL Testcontainers applied Flyway V14. The amendment integration test verified administrator authorization, rejection of premature publication, cited eligibility policy updates, candidate re-evaluation, revised embedding indexing, repeated activation and cancellation. Docker Compose configuration validation and the separate v0.13.0 backend image build passed. The live Compose database was not migrated during verification.

### v0.14.0 operational notes

The current outbox is for in-app delivery. Channel-specific idempotency is enforced by the inbox table. Completed work remains available for inspection. Inspect terminal failures with `SELECT id, attempts FROM notification_outbox WHERE state='FAILED'`. After resolving a cause, requeue only the affected row. Delivery throughput defaults to 32 items per three-second poll per instance. Publication fan-out creates one work row per candidate/post pair inside the publication transaction. Production-scale load and retention policies remain unverified. Retain the existing SMTP verification and password-reset behavior when implementing v0.15.0.

### v0.14.0 verification

Maven clean package passed 97 tests with zero failures, errors or skips. PostgreSQL Testcontainers ran migration V15. Integration coverage includes publication rollback, repeat publication and delivery, withdrawn editions, opt-out before delivery, conditional opt-in, verified cancellation, owner isolation and inbox read state. The final backend Docker image build and Compose configuration validation passed. The persistent local stack was not deployed or migrated.

### v0.15.0 operational notes

Local Compose routes SMTP to Mailpit. Use the existing authenticated preference API to opt in with a verified test account. Review `email_alert_outbox` and `email_delivery_attempts` for delivery failures. A recorded acceptance means the relay accepted the message. SMTP cannot guarantee delivery to an inbox or prevent duplicates after an ambiguous acceptance. Digests larger than 40 items are split. Workers skip stale reminder dates, withdrawn publications and invalid subscriptions. Real relay behavior and production throughput remain unverified.

### v0.15.0 verification

The final Maven clean package passed 100 tests with 0 failures, 0 errors and 0 skipped. Flyway V16 ran on disposable PostgreSQL. A disposable Mailpit server captured an SMTP digest containing two matching posts and one separate reminder, with HTML and plain-text alternatives. Tests covered all three reminder offsets, deduplication, consent revocation, email verification, withdrawn publications and terminal SMTP retry history. The final Docker image built and Compose configuration validation passed. An earlier regression run timed out connecting to its disposable database; the complete rerun passed. The persistent Compose database was not migrated and no real recipient or external SMTP relay was used.
