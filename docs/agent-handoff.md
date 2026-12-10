# Agent Handoff

## Current scope

V0.5.0 adds PDF intake and text extraction to the recruitment catalog. The source of truth is `SarkariFit_AI_MASTER_SPEC.md`. Commit `cffd631` is the tagged v0.4.0 baseline containing the foundation, authentication, candidate, and recruitment APIs.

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

## Known limits

The catalog relies on manual verification. The document worker flags unreadable pages for review. OCR, table reconstruction, structured AI extraction, document revision history, raw downloads, and document deletion are outside this release. The worker runs PDFBox in-process with bounded file, page, and output sizes. A process crash between writing a blob and committing PostgreSQL metadata can leave an unreferenced local file.

## Run and verify

Set local `DB_PASSWORD` and `JWT_SECRET` in `.env` using `.env.example`, then run `docker compose up -d --build`. From `backend/`, run `.\mvnw.cmd clean package` on Windows or `./mvnw clean package` on Unix with Docker running for integration tests. See [progress](progress.md) for observed results.

## Next milestone

V0.6.0 introduces Spring AI provider configuration, structured extraction with validated DTOs and evidence, and a basic admin review gate. Use stored page numbers and official URL provenance, and keep extracted facts separate from verified facts. Begin only when explicitly requested.
