# Data Model — SarkariFit AI

Schema governance is owned by **Flyway** (`backend/src/main/resources/db/migration/`). Hibernate operates strictly in `ddl-auto=validate` mode.

## Applied Migrations

### `V1__init_extensions_and_system_metadata.sql`

- **Extensions enabled:** `vector` (`pgvector`), `pgcrypto`.
- **Table:** `system_metadata` (`id`, `meta_key`, `meta_value`, `updated_at`).

### `V2__init_auth_and_users.sql`

- **`users`:**
  - `id` (`UUID` PK), `email` (`VARCHAR(255)`), `email_normalized` (`VARCHAR(255)`, unique `uk_users_email_normalized`), `password_hash` (`VARCHAR(255)`), `full_name` (`VARCHAR(150)`), `role` (`VARCHAR(30)`, `USER` | `ADMIN`), `email_verified` (`BOOLEAN`), `enabled` (`BOOLEAN`), `token_version` (`BIGINT`), `version` (`BIGINT` optimistic lock), `created_at` (`TIMESTAMPTZ`), `updated_at` (`TIMESTAMPTZ`).
- **`refresh_tokens`:**
  - `id` (`UUID` PK), `user_id` (`UUID` FK -> `users.id` ON DELETE CASCADE), `family_id` (`UUID`), `token_hash` (`VARCHAR(64)` SHA-256 hex, unique `uk_refresh_tokens_token_hash`), `expires_at` (`TIMESTAMPTZ`), `revoked_at` (`TIMESTAMPTZ` nullable), `replaced_by_token_id` (`UUID` self-FK nullable), `created_at` (`TIMESTAMPTZ`).
  - Indexes on `user_id`, `family_id`, `expires_at`.
- **`email_verification_tokens`:**
  - `id` (`UUID` PK), `user_id` (`UUID` FK -> `users.id` ON DELETE CASCADE), `token_hash` (`VARCHAR(64)` SHA-256 hex, unique), `expires_at` (`TIMESTAMPTZ`), `used_at` (`TIMESTAMPTZ` nullable), `created_at` (`TIMESTAMPTZ`).
- **`password_reset_tokens`:**
  - `id` (`UUID` PK), `user_id` (`UUID` FK -> `users.id` ON DELETE CASCADE), `token_hash` (`VARCHAR(64)` SHA-256 hex, unique), `expires_at` (`TIMESTAMPTZ`), `used_at` (`TIMESTAMPTZ` nullable), `created_at` (`TIMESTAMPTZ`).

### `V3__init_candidate_profiles_and_preferences.sql`

- `candidate_profiles` holds identifying eligibility facts, domicile, optional physical measurements, and the matching-input version. Each account has at most one row.
- `candidate_qualifications` and `candidate_experiences` hold multiple academic and work records per account. Both index `user_id`.
- `job_preferences` and `notification_preferences` have one row per account. Job preference collections use the `job_preference_organizations`, `job_preference_categories`, and `job_preference_locations` tables.
- Candidate tables use UUID keys, cascading foreign keys, timestamps, and optimistic entity versions. The profile's `profile_version` starts at 1 and advances transactionally on writes to matching inputs. Existing accounts get singleton defaults on first use.

### `V4__init_recruitment_catalog.sql`

- `organizations` has unique organization codes and an official website URL. `recruitment_sources` stores manually registered links scoped to an organization.
- `recruitments` stores an official notice and an optional source from the same organization. Notice numbers are unique per organization, case-insensitively. A null `published_at` represents a draft.
- `job_posts` has distinct post codes within each recruitment. Each post stores a category, optional location, vacancy count, official application URL, and inclusive application dates. Deleting a draft notice cascades to its posts.
- `eligibility_rules` stores nullable age bounds and cutoff, qualification level and details, experience months, nationality, domicile, additional requirements, and a reference within the official notice. Rule facts are scoped to one post. Check constraints enforce valid age bounds and date ordering.

### `V5__init_document_ingestion.sql`

- `documents` stores UUID, uploader, scope, filename, size, SHA-256, and creation time. Official records also store recruitment, official URL, and optional publication date. Scoped unique indexes deduplicate private uploads per owner and official uploads per recruitment.
- `document_pages` stores one-based page numbers, extracted text, and an OCR flag.
- `ingestion_jobs` stores one job per document, with state, attempts, availability, lease, claim token, page count, and a sanitized error code.
- `document_upload_rates` stores the current minute bucket and count per account.

### `V6__init_structured_extraction.sql`

`extraction_runs` stores processing state, document and requestor IDs, provider/model, and timestamps. Separate columns retain the raw provider response, validated draft facts, approved facts, and the approved catalog snapshot. Review metadata includes the reviewer, reason, timestamp, and the draft fingerprint. A partial unique index restricts each document to one queued or processing run. Official documents are indexed by recruitment and upload time for the publication gate.

### `V7__init_deterministic_eligibility.sql`

- `candidate_qualifications.final_year` is nullable and applies only to pursuing qualifications. Existing records keep an unknown final-year status.
- `post_eligibility_policies` stores a validated typed JSON policy and an optional official document FK for its citations. Its presence contributes to the V6 catalog review fingerprint.
- `eligibility_results` keeps one latest evaluation per user and post, with profile version, rule fingerprint, evaluation timestamp, status, and the cited rule result tree. User and post deletion cascade to these results.

### `V8__init_recommendation_matches.sql`

- `job_matches` is a replaceable cache keyed by candidate and post. Entries contain the profile version, rule fingerprint, India evaluation date, and the deterministic decision including cited explanations. Both foreign keys cascade on deletion.
- The existing published catalog and normalized preference tables drive the shortlist. An application deadline index supports shortlist queries. Scenario requests use the same policy and candidate facts without writing a scenario record.


### `V9__init_citation_rag.sql`

- `rag_indexes` scopes immutable indexing results to a document, optional official review and post, and index configuration. `rag_chunks` stores page, section, redacted excerpt, and a `vector(1536)`. The compound scope key and chunk primary key bound exact cosine search to the relevant index.
- `chat_sessions` binds the authenticated owner to exactly one private document or official post. `chat_messages` stores one redacted question and JSON answer per turn, with the evidence version used for history and follow-up filtering. Deleting a referenced document or post cascades through its dependent session or index where applicable.
- `chat_rates` stores a fixed one-minute account budget for creating sessions and asking questions.


### `V10__init_document_summaries.sql`

- `document_summaries` stores a deduplicated summary job, document and comparison IDs, mode, language, model and chunk settings, nullable owner for shared official cache entries, and the requester for quota accounting.
- Personalized jobs store the selected post, approved review, rule fingerprint, candidate profile revision, and assessment date. A successful result is stored as JSONB with coverage, findings and citations, optional changes, and optional Java eligibility.
- State, phase, attempts, progress, availability, and claim token and lease support safe retries and recovery. Partial indexes cover ready jobs and expired leases, and the requester index covers quota checks.


### v0.11.0 exam comparison

No migration was required. Comparisons read published posts, eligibility catalog fields, and the current approved `extraction_runs.reviewed_facts`. Normalized topics, preparation guidance, and optional semantic candidates are computed per request. Optional requests use the existing V9 `chat_rates` account counter.


### `V11__init_recruitment_discovery.sql`

- `discovery_sources` stores the seeded RRB Chandigarh source, next poll, claim token and lease, listing validators, and success/failure status.
- `discovery_runs` stores attempted polls, timestamps, terminal state, candidate counts, and sanitized errors.
- `discovery_notices` holds the source identifier, canonical URL, kind, per-source unique SHA-256, and temporarily staged PDF bytes. It also stores text-processing state and coverage, reviewer, and draft/document/extraction associations. Import and dismissal clear the bytes and preserve deduplication metadata.


### `V12__add_ssc_and_manual_up_police_sources.sql`

Seeds SSC and the manual-only UP Police source. `downloaded_count` distinguishes validated downloads from new inbox records when a PDF is already known. `submitted_by` retains the administrator associated with a manual submission.

Flyway V13 extends v0.12.0 discovery records with remarks, two additional notice kinds, an optional summary reference and scheduling metadata. The RRB_REGIONAL source is manual-only. Chandigarh and regional boards share checksum checks under a database row lock.

### V14 recruitment amendment versions

`recruitment_amendments` uses the staged notice ID as its primary key. Each recruitment has a unique revision number and at most one pending review. The row binds the original and revised documents to the snapshots, reasons, administrator identities and timestamps. Original catalogs without a linked PDF have a null prior document. The first amendment is version 2. `amendment_evaluations` stores pending candidate/post re-evaluations. `amendment_indexes` stores pending revised post indexes. Work keys are unique per amendment and target. Historical PDFs and extraction runs remain available.

### V15 in-app notifications

`notification_outbox` persists per-recipient work for a post, publication edition and profile version, its eligibility context, attempts, next processing time and state. `notifications` preserves the presented post title, official URL, kind and read timestamp. The unique recipient/post/edition key suppresses duplicate deliveries across retries and profile refreshes. A cancellation uses its verified amendment ID as the edition. A new publication uses its stored publication instant. `notification_preferences.conditional_matches_enabled` defaults to false for existing and new accounts.

### Flyway V16 registered email alerts

`email_alert_outbox` records recipient, post, edition, match context, subscription generation, due time and state. Work is unique per profile version and subscription. A second unique index permits one recorded successful send per recipient/post/edition. Reminder editions include the day offset. `email_delivery_attempts` records attempt number, timestamp and sanitized outcome. Subscription generations rotate on opt-in changes. Changing digest frequency wakes pending items for rescheduling; disabling email skips pending work from the former subscription.
