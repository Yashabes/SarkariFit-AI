# Agent Handoff

## Current scope

V0.4.0 adds the recruitment catalog to the v0.3.0 candidate backend. The source of truth is `SarkariFit_AI_MASTER_SPEC.md`. Commit `7ee10bc` is the tagged v0.3.0 baseline containing the foundation, authentication, and candidate APIs.

## Implementation notes

- Java 21, Spring Boot, PostgreSQL 16 with pgvector, Flyway, and Hibernate schema validation. Use the Maven Wrapper in `backend/`.
- V3 initializes schema only. Candidate services initialize singleton settings lazily under an account row lock. Account and authentication APIs stay on their existing entry points.
- The profile revision covers profile fields, qualifications, experience, and job preferences. Future matching should consume `CandidateProfileChangedEvent` after transaction commit and use the latest stored revision. The event is in-process. Notification preferences have their own persistence and do not trigger matching revisions.
- The API uses GET/PATCH for the profile and CRUD for its qualification and experience collections. Null PATCH fields retain existing values. See [API reference](api.md).
- V4 adds organizations, sources, notices, job posts, and typed rule data. The notice row is the publication boundary and lock target. Posts have their own IDs and codes. A publication timestamp is required by both public job queries.
- Source and official links are stored without fetching them. Administrators confirm provenance before publishing. Dates are inclusive calendar days in India. Missing facts stay nullable, and application status is independent of eligibility. Future modules can use stable recruitment and post IDs when adding document and evidence associations.

## Known limits

The catalog starts empty. It relies on manual creation and verification, and it stores baseline eligibility facts without evaluating candidates. Publication applies to all posts in a notice together. Document uploads, PDF extraction, automatic discovery, structured rule evaluation, and amendment versioning are later milestones.

## Run and verify

Set local `DB_PASSWORD` and `JWT_SECRET` in `.env` using `.env.example`, then run `docker compose up -d --build`. From `backend/`, run `.\mvnw.cmd clean package` on Windows or `./mvnw clean package` on Unix with Docker running for integration tests. See [progress](progress.md) for observed results.

## Next milestone

V0.5.0 introduces the storage abstraction, official/admin and private user uploads, PDF text extraction, page metadata, and processing jobs. Validate file type and size, preserve ownership, and handle invalid or scanned PDFs. Begin only when explicitly requested.
