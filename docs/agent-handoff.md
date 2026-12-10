# Agent Handoff

## Current scope

V0.3.0 covers the candidate backend. The source of truth is `SarkariFit_AI_MASTER_SPEC.md`. Commits `1796a27` and `d765bc0` established the foundation and authentication. Google Antigravity left the profile package and V3 migration untracked. Codex retained the V3 SQL and completed the qualification and experience HTTP wiring, candidate transaction handling, versioning for job preferences, tests, and documentation.

## Implementation notes

- Java 21, Spring Boot, PostgreSQL 16 with pgvector, Flyway, and Hibernate schema validation. Use the Maven Wrapper in `backend/`.
- V3 initializes schema only. Candidate services initialize singleton settings lazily under an account row lock. Account and authentication APIs stay on their existing entry points.
- The profile revision covers profile fields, qualifications, experience, and job preferences. Future matching should consume `CandidateProfileChangedEvent` after transaction commit and use the latest stored revision. The event is in-process. Notification preferences have their own persistence and do not trigger matching revisions.
- The API uses GET/PATCH for the profile and CRUD for its qualification and experience collections. Null PATCH fields retain existing values. See [API reference](api.md).

## Run and verify

Set local `DB_PASSWORD` and `JWT_SECRET` in `.env` using `.env.example`, then run `docker compose up -d --build`. From `backend/`, run `.\mvnw.cmd clean package` on Windows or `./mvnw clean package` on Unix with Docker running for integration tests. See [progress](progress.md) for observed results.

## Next milestone

V0.4.0 introduces organizations, recruitments, distinct posts, eligibility rule data, official links, draft and publication controls, and public job search/filtering. Begin only when explicitly requested. Matching and alert delivery belong to later milestones.
