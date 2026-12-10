# SarkariFit AI — Persistent AI Agent Instructions

## Project Overview

SarkariFit AI is an intelligent government job discovery and eligibility advisory platform.

The project includes personalized government job recommendations, candidate qualification management, deterministic eligibility verification, Spring AI, RAG, large government document summarization, official source citations, automatic recruitment discovery, amendment detection, in-app notifications, registered email notifications, examination comparisons, syllabus analysis, future eligibility guidance, application tracking and an admin dashboard.

## Source of Truth

Before implementing any task, read:

- PROJECT_SPEC.md
- README.md
- CHANGELOG.md
- docs/progress.md
- docs/architecture.md
- docs/api.md
- docs/data-model.md
- docs/security.md
- docs/agent-handoff.md, if available

Inspect the existing source code, database migrations, tests and Git history.

The master specification defines the complete project scope and version-wise roadmap.

## Current Development Status

- v0.1.0: Backend foundation — reported completed.
- v0.2.0: Authentication and authorization — reported completed.
- v0.3.0: Candidate profiles, qualifications and preferences — current milestone.

The previous coding agent was Google Antigravity. It encountered interruptions during v0.3.0.

Inspect all existing uncommitted changes before continuing. Determine which v0.3.0 requirements are already implemented, incomplete or failing.

Do not assume that previous implementations are correct without verification.

## Technology Stack

- Java 21
- Spring Boot
- Spring Security and JWT
- Spring Data JPA
- Spring AI and RAG
- PostgreSQL and pgvector
- Flyway
- Redis
- React and TypeScript
- Tailwind CSS
- Docker and Docker Compose
- JUnit, Mockito and Testcontainers
- JavaMailSender and SMTP

Use the dependency versions and architectural conventions already established in the repository.

## Development Rules

1. Implement only the explicitly requested version.
2. Preserve all previously implemented functionality.
3. Do not rewrite unrelated working code.
4. Follow the existing modular monolith architecture.
5. Follow SOLID principles and secure coding practices.
6. Maintain Docker compatibility throughout development.
7. Use Flyway for database schema changes.
8. Never modify previously applied migrations without explicit approval.
9. Never expose credentials, API keys or JWT secrets.
10. Never commit the actual .env file.
11. Do not implement AWS deployment until explicitly requested.
12. Do not introduce Kafka or microservices prematurely.
13. Do not use dummy implementations to claim completed functionality.
14. Run relevant unit and integration tests.
15. Do not disable tests to obtain a successful build.
16. Do not delete existing work or execute destructive Git commands without approval.
17. Do not automatically commit or push changes.
18. Stop after completing the requested version.

## Version Completion Requirements

After every version:

- Verify the implementation against its acceptance criteria.
- Run relevant tests.
- Update README.md.
- Update CHANGELOG.md.
- Update docs/progress.md.
- Update architecture, API, data-model and security documentation when affected.
- Update docs/agent-handoff.md with current project context, important decisions, unresolved issues and the next version.

## Final Report Format

Provide:

1. Version implemented.
2. Completed functionalities.
3. Created and modified files.
4. Architectural decisions.
5. Database migrations.
6. API endpoints.
7. Security considerations.
8. Actual testing results.
9. Instructions to run and test.
10. Known limitations.
11. Suggested Git commit description and annotated version tag (for example, v0.3.0).
12. Next development version.

Do not proceed to the next version without explicit user approval.