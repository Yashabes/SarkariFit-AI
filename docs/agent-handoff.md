# Agent Handoff

## Current scope

V0.7.0 adds deterministic, evidence-backed candidate eligibility. The source of truth is `SarkariFit_AI_MASTER_SPEC.md`. Commit `49cfaf3` is the tagged v0.6.0 baseline with structured extraction and review.

## Implementation notes

- Java 21, Spring Boot, PostgreSQL 16 with pgvector, Flyway, and Hibernate schema validation. Use the Maven Wrapper in `backend/`.
- V3 initializes schema only. Candidate services initialize singleton settings lazily under an account row lock. Account and authentication APIs stay on their existing entry points.
- The profile revision covers profile fields, qualifications, experience, and job preferences. Future matching should consume `CandidateProfileChangedEvent` after transaction commit and use the latest stored revision. The event is in-process. Notification preferences have their own persistence and do not trigger matching revisions.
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

## Known limits

Admins create eligibility policies from verified official evidence. Free-text requirements and legacy gaps require manual verification. Final-year declarations are self-reported and eligibility remains advisory. The catalog relies on manual verification. The document worker flags unreadable pages for review. OCR, table reconstruction, document revision history, raw downloads, and document deletion are outside this release. Extraction accepts only successfully processed official PDFs with up to 60,000 source characters. Reviewers handle semantic accuracy and apply catalog changes manually. Provider redaction covers recognizable identifier patterns. Submit only official PDFs that are appropriate to share with the provider. The worker runs PDFBox in-process with bounded file, page, and output sizes. A process crash between writing a blob and committing PostgreSQL metadata can leave an unreferenced local file.

## Run and verify

Set local `DB_PASSWORD` and `JWT_SECRET` in `.env` using `.env.example`, then run `docker compose up -d --build`. From `backend/`, run `.\mvnw.cmd clean package` on Windows or `./mvnw clean package` on Unix with Docker running for integration tests. See [progress](progress.md) for observed results.

## Next milestone

V0.8.0 introduces a SQL shortlist and ranking, personalized recommendations, profile-triggered matching, and future eligibility scenarios based on stated rule and candidate dates. Reuse the deterministic policy evaluator and keep eligibility separate from application status. Begin only when explicitly requested.
