# SarkariFit AI

SarkariFit AI is an independent government recruitment intelligence and eligibility advisory platform for Indian candidates.

> **Disclaimer:** SarkariFit AI is an independent advisory platform and is **not affiliated with any government body**. Always verify eligibility, dates, and instructions on official recruitment portals.

## Current Version

- **v0.15.0** adds opt-in registered email alerts, daily and weekly digests, and 7/3/1-day application reminders. Docker Compose captures local email in [Mailpit](http://localhost:8025). [Email preferences and unsubscribe](docs/api.md#registered-email-alerts)

- **v0.14.0** adds a personal in-app inbox for eligible job matches, optional conditional matches, and relevant amendments or cancellations. [Notification API and preferences](docs/api.md#in-app-notifications)

- **v0.13.0** links verified corrigenda to published recruitments, records revision history, refreshes retrieval evidence and re-evaluates prior candidates. Linking temporarily withdraws the recruitment while an administrator reviews the revision. [Amendment workflow](docs/api.md#recruitment-amendments)

- **v0.12.0** adds opt-in scheduled recruitment discovery, an administrator review inbox, and draft import into the existing PDF and extraction workflow.

- **v0.11.0** adds cited exam comparisons, English and Hindi syllabus analysis, and preparation guidance for published posts.

- **v0.10.0** adds hierarchical English and Hindi summaries for private and official PDFs, with page citations, published-post personalization, and selected-document amendment comparison.

- **v0.9.0** adds English and Hindi citation chat for published recruitment posts and private PDFs, backed by PostgreSQL vector retrieval.

- **v0.8.0** adds personalized job recommendations and future eligibility scenarios using deterministic rules.
- **v0.7.0** adds deterministic candidate eligibility for published posts, configurable official rules, and cited explanations.
- **v0.6.0** adds Spring AI extraction from official PDFs, cited draft facts, and administrator review before document-backed publication.
- **v0.5.0** adds private and official PDF intake, background text extraction, per-page results, and OCR review status.
- **v0.4.0** adds administrator-managed recruitment notices and posts, publication controls, and a public job catalog.
- **v0.3.0** adds candidate profiles, qualifications, experience, and preferences.
- **v0.2.0** — JWT authentication, rotating hashed refresh tokens, RBAC (`USER`, `ADMIN`), email verification & password reset lifecycle with local Mailpit SMTP capture, cookie CSRF protection, and auth rate limiting (built on the `v0.1.0` Spring Boot + PostgreSQL/pgvector foundation).

## Repository Structure

```text
.
├── backend/                     # Spring Boot 3.5 (Java 21) modular monolith
│   ├── .mvn/wrapper/            # Pinned Maven Wrapper configuration
│   ├── src/main/java/com/sarkarifit/
│   ├── src/main/resources/
│   │   └── db/migration/        # Flyway SQL migrations
│   ├── src/test/java/com/sarkarifit/
│   ├── Dockerfile
│   ├── .dockerignore
│   ├── mvnw / mvnw.cmd
│   └── pom.xml
├── docs/                        # Architecture, API, Data Model, Security, Progress
├── compose.yml                  # Local PostgreSQL (pgvector) + Backend stack
├── .env.example                 # Environment variable template (no real secrets)
├── CHANGELOG.md
├── README.md
└── SarkariFit_AI_MASTER_SPEC.md # Master project specification
```

## Prerequisites

- **Java 21** (Temurin / OpenJDK 21)
- **Docker** & **Docker Compose** (for PostgreSQL + `pgvector` and containerized backend; also required for Testcontainers integration tests)
- Maven is **not** required globally — use the included Maven Wrapper (`./mvnw` or `.\mvnw.cmd`).

## Local Setup & Startup Commands

### 1. Configure Environment Variables

Copy the template and set a local database password:

```bash
cp .env.example .env
```

Edit `.env` and set local values for `DB_PASSWORD` and `JWT_SECRET` (minimum 32 characters).

### 2. Option A — Run Full Backend Stack via Docker Compose

```bash
docker compose up -d --build
```

Services started:
- PostgreSQL + `pgvector` (`127.0.0.1:5432`)
- Mailpit SMTP (`127.0.0.1:1025`) and Mailpit Web UI (`http://localhost:8025`) to inspect verification and password-reset emails locally
- SarkariFit Backend (`http://localhost:8080`)

Verify health:

```bash
curl http://localhost:8080/api/v1/health
curl http://localhost:8080/actuator/health/readiness
```

Stop services:

```bash
docker compose down
```

### 3. Option B — Run PostgreSQL and Mailpit in Docker and Backend Locally via Maven Wrapper

Start PostgreSQL + `pgvector` and Mailpit containers:

```bash
docker compose up -d postgres mailpit
```

Run the Spring Boot application with the `local` profile (automatically reads `.env` if present):

```bash
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

On Windows PowerShell:

```powershell
cd backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

### 4. Verify Endpoints & OpenAPI Docs

- `GET http://localhost:8080/api/v1/health` — Public REST health and database readiness check
- `GET http://localhost:8080/actuator/health` — Spring Actuator aggregate health
- `GET http://localhost:8080/actuator/health/liveness` — Liveness probe
- `GET http://localhost:8080/actuator/health/readiness` — Readiness probe
- `GET http://localhost:8080/v3/api-docs` — OpenAPI 3 JSON specification
- `GET http://localhost:8080/swagger-ui.html` — Swagger UI (disabled in `prod` profile)

### 5. Run Tests

```bash
cd backend
./mvnw test
```

> Note: Integration tests use Testcontainers with `pgvector/pgvector:pg16` and require a running Docker daemon.

## Candidate profile APIs

Use an access token from registration or login to edit your profile, manage education and work history, and save job and notification preferences. Browser clients using authentication cookies must send the CSRF header for writes. See the [API reference](docs/api.md#candidate-profile-and-preferences) for routes and payload examples.

Flyway applies V3 on startup. Existing accounts can use the candidate APIs immediately. The API initializes profile and preference defaults on first use.

## Recruitment catalog

Browse published posts at `GET /api/v1/jobs` and open a specific post at `GET /api/v1/jobs/{id}`. An administrator can create organizations, sources, recruitment notices, and posts, then publish a notice after checking its official details. See the [API reference](docs/api.md#recruitment-catalog) for example requests and search filters.

Flyway applies V4 on startup. The catalog starts empty and is populated through the administrator API.

## PDF uploads

Send a multipart PDF to `POST /api/v1/documents` with your access token. An admin can upload an official PDF linked to a recruitment at `POST /api/v1/admin/documents`. Both return a status URL to poll. See the [document API](docs/api.md#document-upload-and-processing) for metadata, page retrieval, and validation.

Flyway applies V5 on startup. Docker Compose stores PDFs in the existing `sarkarifit_storage` volume. The local backend uses `APP_STORAGE_LOCAL_ROOT` (default `./data/storage`, relative to the backend working directory). Defaults allow 10 MiB per file, 250 pages per PDF, 10 upload attempts per account per minute, and 50 stored PDFs per account. Keep the multipart request limit above the file limit to allow form overhead.

## Structured extraction

Flyway applies V6 on startup. Extraction is disabled by default. To enable OpenAI, set `APP_EXTRACTION_ENABLED=true`, provide `OPENAI_API_KEY`, and optionally set `APP_EXTRACTION_MODEL` in `.env` or the backend environment. The default model is `gpt-4o-mini`. Use an official, successfully processed PDF that you are authorized to send to the provider. Existing features run with extraction disabled.

Submit the latest official PDF through the admin extraction API. Check the proposed citations against the stored pages, review the current draft, then approve or reject with a reason. Approved facts are retained separately. Publish through the existing recruitment endpoint. See the [admin extraction API](docs/api.md#official-pdf-extraction-and-review).

## Candidate eligibility

Flyway applies V7 on startup. An administrator can configure a cited eligibility policy on a draft post. Candidates can call `GET /api/v1/jobs/{postId}/eligibility` with their access token to evaluate their saved profile. The response includes the eligibility status, official evidence, and a separate application status. The engine uses Java rules and works with AI extraction disabled. See the [eligibility API](docs/api.md#deterministic-candidate-eligibility).

## Recommendations and future eligibility

Flyway applies V8 on startup. Save job preferences and candidate facts, then call `GET /api/v1/jobs/recommended` with your access token. Recommendations provide official links, preference reasons, eligibility explanations, and missing profile inputs. Use `POST /api/v1/eligibility/scenarios` to compare current eligibility with a future date and explicitly stated qualifications or continuing employment. See the [recommendation API](docs/api.md#personalized-recommendations-and-scenarios).

## Citation chat

Flyway applies V9 on startup. To enable the OpenAI adapter, set `APP_RAG_ENABLED=true` and `OPENAI_API_KEY` in your local environment or Compose `.env`. With the backend running directly, export those values in the shell before starting Maven. Chat defaults to `gpt-4o-mini` and indexes passages with `text-embedding-3-small` at 1536 dimensions. The app starts with chat disabled by default. Structured extraction has its own switch.

Use `POST /api/v1/chat/sessions` with a published `postId` or a private `documentId` and `allowPrivateDocumentProcessing: true`. Ask questions through `POST /api/v1/chat/sessions/{id}/messages` and read history with `GET /api/v1/chat/sessions/{id}`. The first question may build the index. Private chat sends selected document text to OpenAI after recognizable identifiers are redacted. Use documents and questions you are permitted to share with the provider. See the [citation chat API](docs/api.md#citation-chat).

## Government document summaries

Flyway applies V10 at startup. Set `APP_SUMMARIES_ENABLED=true` and `OPENAI_API_KEY` in the Compose `.env` or export them before running the backend directly. Summary generation uses its own switch and defaults to `gpt-4o-mini`. Existing cached results can be read with the provider disabled.

Upload a private PDF and wait until text extraction finishes. Then send `POST /api/v1/documents/{id}/summaries` with `{"mode":"SECTION_WISE","language":"EN","allowPrivateDocumentProcessing":true}` and poll the returned Location. The job covers every readable page and reports pages requiring OCR. Private text is sent to the configured provider after recognizable identifiers are redacted. Published official PDFs can be summarized through the same route. Administrators have an official-only route for draft PDFs. See the [summary modes and request examples](docs/api.md#document-summaries).

## Exam comparison and preparation

Compare two to five posts using `POST /api/v1/jobs/compare` for qualifications, age, fees, pay, dates, selection stages, and syllabus. Use `POST /api/v1/syllabus/compare` for common topics and topics observed for one post, and `POST /api/v1/syllabus/preparation` for a study plan for one to five posts. Set `language` to `EN` or `HI`. Display labels and guidance are localized, and official terms remain in the source language.

Exact topic comparison and preparation work with the AI provider disabled. Set `includeSuggestions: true` on syllabus comparisons to request optional possible matches when the RAG provider is configured. See the [exam planning API](docs/api.md#exam-comparison-and-preparation).

## Official recruitment discovery

Flyway applies V11 and V12 on startup. Set `APP_DISCOVERY_ENABLED=true` to schedule SSC and RRB Chandigarh. The default interval is 180 minutes. `APP_DISCOVERY_ENABLED` defaults to false when the environment setting is absent. Inspect source availability at `GET /api/v1/admin/discovery/sources` and recent runs at `GET /api/v1/admin/discovery-runs`.

Administrators review staged PDF metadata and text coverage at `GET /api/v1/admin/discovery/notices`. Import a reviewed new notice into an existing organization to create a draft and queue the document pipeline. Enable the existing structured-extraction provider to continue automatically from readable text to extraction review. Amendment candidates remain in the inbox for review. See the [discovery API](docs/api.md#official-recruitment-discovery).

SSC reads the same public JSON endpoint as its notice board and downloads official attachments directly. RRB Chandigarh remains blocked on the current network because the returned certificate is untrusted and covers a different hostname. UP Police prohibits automated access. Administrators can submit a manually obtained UP Police notice PDF and its official URL to the review inbox. [RRB Chandigarh](https://www.rrbcdg.gov.in/) · [SSC notice board](https://ssc.gov.in/home/notice-board) · [UP Police terms](https://uppbpb.gov.in/Home/Terms_Conditions)

## Timezone Configuration

All backend components run with **UTC** as the JVM and JDBC timezone so PostgreSQL connections never inherit host-OS legacy timezone identifiers (such as `Asia/Calcutta` on Windows) that PostgreSQL may reject:

- **Maven Surefire tests (`backend/pom.xml`):** Configured with `<argLine>-Duser.timezone=UTC</argLine>` so `./mvnw test` passes without setting `JAVA_TOOL_OPTIONS` manually.
- **Local application startup (`SarkariFitApplication` & `backend/pom.xml`):** `SarkariFitApplication.main` sets `TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC))` before `SpringApplication.run(...)` initializes database pools, and `spring-boot-maven-plugin` configures `<jvmArguments>-Duser.timezone=UTC</jvmArguments>`.
- **Hibernate & Jackson (`application.yml`):** `spring.jpa.properties.hibernate.jdbc.time_zone: UTC` and `spring.jackson.time-zone: UTC` standardize persistence and JSON timestamps to UTC.
- **Docker runtime (`backend/Dockerfile` & `compose.yml`):** Sets `TZ=UTC` and passes `-Duser.timezone=UTC` in the container JVM entrypoint.

Administrators can submit official RRB and UPPRPB PDFs to the same review inbox. Flyway V13 extends the v0.12.0 schema. The workflow supports corrections, cancellations, duplicate detection, failed staging retries and automatic summary requests after reviewed draft import. [PowerShell upload and review instructions](docs/api.md#administrator-assisted-rrb-and-upprpb-intake)

## Test registered email alerts locally

With Docker running, use `docker compose up -d --build` to start the local application, PostgreSQL and Mailpit. Verify a local test account using its captured verification message, enable job email through `PUT /api/v1/preferences/notifications`, then publish a recruitment matching that account. Check the message's official URL, plain-text and HTML parts in [Mailpit](http://localhost:8025). For repeatable isolated coverage, run `.\mvnw.cmd -B "-Dtest=EmailAlertIntegrationTest" test` from `backend` on Windows. Use `./mvnw` on Unix.
