# API Reference — SarkariFit AI (v0.6.0)

Base path for application endpoints: `/api/v1`

Error responses follow **RFC 9457 (`application/problem+json`)** with custom extensions:
- `errorCode`: Machine-readable enum (`VALIDATION_ERROR`, `MALFORMED_REQUEST`, `UNAUTHORIZED`, `FORBIDDEN`, `RESOURCE_NOT_FOUND`, `BUSINESS_RULE_VIOLATION`, `CONFLICT`, `RATE_LIMIT_EXCEEDED`, `PAYLOAD_TOO_LARGE`, `SERVICE_UNAVAILABLE`, `INTERNAL_ERROR`)
- `timestamp`: UTC ISO-8601 timestamp
- `requestId`: Correlation ID matching `X-Request-Id` response header
- `fieldErrors` (validation failures only): Array of `{ "field": "...", "message": "..." }`

---

## System Endpoints

- `GET /api/v1/health` — Public API & PostgreSQL health check (`200 OK` / `503 Service Unavailable`)
- `GET /actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness` — Probes (`show-details: never`)
- `GET /v3/api-docs`, `/swagger-ui.html` — OpenAPI 3 JSON & Swagger UI (disabled in `prod`)

---

## Authentication Endpoints (`/api/v1/auth`)

- `GET /api/v1/auth/csrf` — Issues `XSRF-TOKEN` cookie and returns `{ "headerName": "X-XSRF-TOKEN", "parameterName": "_csrf", "token": "..." }`.
- `POST /api/v1/auth/register` — Registers a `USER` account (`201 Created`), sends email verification link, sets `sf_access_token` and `sf_refresh_token` `HttpOnly` cookies, and returns `AuthResponse`. Returns `409 Conflict` if email is already registered.
- `POST /api/v1/auth/login` — Authenticates credentials (`200 OK`), sets auth cookies, returns `AuthResponse`. Returns generic `401 Unauthorized` (`"Invalid email or password."`) for unknown emails or wrong passwords.
- `POST /api/v1/auth/refresh` — Rotates the `sf_refresh_token` cookie and issues a fresh access token (`200 OK`). Requires `X-XSRF-TOKEN` when using cookies. Revokes the entire token family on reuse (`401 Unauthorized`).
- `POST /api/v1/auth/logout` — Revokes the current refresh token family (or all user sessions and increments `token_version` when `{"logoutAll": true}`) and clears auth cookies (`200 OK`). Requires `X-XSRF-TOKEN` when cookies are present.
- `POST /api/v1/auth/verify-email` — Consumes expiring verification token (`200 OK` / `400 Bad Request`).
- `POST /api/v1/auth/resend-verification` — Non-enumerating resend (`200 OK`).
- `POST /api/v1/auth/forgot-password` — Non-enumerating password reset request (`200 OK`).
- `POST /api/v1/auth/reset-password` — Consumes expiring reset token, updates password, invalidates active JWTs & refresh tokens (`200 OK` / `400 Bad Request`).

> Rate limiting applies to `POST` auth endpoints (`/register`, `/login`, `/refresh`, `/verify-email`, `/resend-verification`, `/forgot-password`, `/reset-password`) and returns `429 Too Many Requests` with `Retry-After`.

---

## User & Admin Endpoints

- `GET /api/v1/me` — Authenticated (`USER` or `ADMIN`). Returns `UserSummaryResponse` (`id`, `email`, `fullName`, `role`, `emailVerified`, `enabled`, `createdAt`).
- `GET /api/v1/admin/users?page=0&size=20` — `ADMIN` role required (`401` unauthenticated, `403` for `USER`). Returns paginated `PageResponse<UserSummaryResponse>` without password hashes or token secrets.

## Candidate Profile and Preferences

All paths below are relative to `/api/v1`. Send `Authorization: Bearer <access-token>` for stateless requests. For cookie-authenticated writes, send the `X-XSRF-TOKEN` header obtained via `GET /auth/csrf`, paired with its cookie.

| Method | Path | Success |
|---|---|---|
| GET | `/profile` | 200 with profile version, qualification and experience counts, and completeness |
| PATCH | `/profile` | 200 with updated profile |
| GET | `/profile/qualifications`, `/profile/experiences` | 200 with a page of records |
| POST | `/profile/qualifications`, `/profile/experiences` | 201 with the created record and its ID |
| GET, PUT | `/profile/qualifications/{id}`, `/profile/experiences/{id}` | 200 with the selected or updated record |
| DELETE | `/profile/qualifications/{id}`, `/profile/experiences/{id}` | 204 |
| GET, PUT | `/preferences/jobs`, `/preferences/notifications` | 200 with current or updated settings |

The qualification and experience lists support zero-based `page` (default 0) and `size` (default 20, limited to 1–100). Qualifications sort by newest creation first and experiences by latest start date first. The response contains `items`, `page`, `size`, `totalElements`, `totalPages`, `hasNext`, and `hasPrevious`.

Profile PATCH merges supplied non-null values. For example, send `{"nationality":"Indian","domicileState":"Uttar Pradesh"}`. Omitted and null values preserve existing fields. Setting `pwd` to false clears the stored benchmark percentage. Completeness lists missing facts and indicates readiness for future basic matching.

For qualification POST or PUT, send a full record such as `{"level":"UG","degreeName":"B.Tech","status":"PURSUING","expectedCompletionDate":"2030-05-01"}`. Completed qualifications can supply `completionDate`; pursuing qualifications can supply `expectedCompletionDate`. For experience POST or PUT, send a full record such as `{"organizationName":"Example Lab","roleTitle":"Engineer","employmentSector":"PRIVATE","startDate":"2021-05-01","currentlyWorking":true}`. Use `endDate` when `currentlyWorking` is false.

Preference PUT replaces the settings for its resource. Job settings include `preferredOrganizations`, `preferredCategories`, `preferredLocations`, `technicalFocus` (default `ANY`), `preferredLanguage` (default `EN`), and `willingToRelocate` (default true). Notification settings include `inAppEnabled`, `emailAlertsEnabled`, `deadlineRemindersEnabled`, `amendmentAlertsEnabled`, and `alertFrequency` (default `IMMEDIATE`). Email alerts default to disabled.

Malformed requests and DTO validation failures return 400. Business rule failures, such as inconsistent dates, return 422. Unauthenticated calls return 401. Cross-user item access and missing CSRF on cookie-authenticated writes return 403. A missing item ID returns 404.

## Recruitment catalog

All paths are relative to `/api/v1`.

| Method | Path | Behavior |
|---|---|---|
| GET | `/jobs` | Public, paginated search of published posts |
| GET | `/jobs/{id}` | Public post detail including notice, official links, application dates, and baseline eligibility facts |
| GET, POST | `/admin/organizations`, `/admin/sources`, `/admin/recruitments`, `/admin/posts` | Administrator lists or creates resources. POST returns 201 |
| GET, PUT, DELETE | The same admin paths with `/{id}` | Administrator reads, replaces, or deletes a resource. DELETE returns 204 |
| POST | `/admin/recruitments/{id}/publish`, `/admin/recruitments/{id}/unpublish` | Administrator publishes a reviewed notice and all its posts, or withdraws them together. Returns 200 |

List endpoints support zero-based `page` and `size` (defaults 0 and 20, size capped at 100). Admin posts can be filtered by `recruitmentId`. Public search accepts `q` (case-insensitive substring of a post title/code or notice title/number), `organization` (code), `category`, `location`, and `status`. Filters combine with AND. For example, `/jobs?q=assistant&organization=EXAMPLE&category=clerical&status=OPEN`. Results sort by most recent publication first, then post ID. Category, organization, and location are case-insensitive exact matches.

Application status uses inclusive dates in India. It is `UPCOMING` before a known opening date, `CLOSED` after a known closing date, `OPEN` when both dates are known and the current date is within the window, and `UNKNOWN` otherwise. Public detail returns 404 for draft posts and unknown IDs.

### Example admin bodies

Use an ADMIN bearer token or an authenticated admin session with the CSRF header for writes. The URLs below use a reserved example domain.

| Resource | Example JSON |
|---|---|
| Organization | `{"code":"EXAMPLE","name":"Example Recruiting Board","websiteUrl":"https://example.test"}` |
| Source | `{"organizationId":"<uuid>","name":"Notice board","sourceUrl":"https://example.test/notices"}` |
| Recruitment | `{"organizationId":"<uuid>","noticeNumber":"EX/01","title":"Example Recruitment","officialNoticeUrl":"https://example.test/notice.pdf","noticeDate":"2026-12-01"}` |
| Post | `{"recruitmentId":"<uuid>","code":"CLERK","title":"Clerk","category":"Clerical","location":"Delhi","vacancyCount":12,"officialApplicationUrl":"https://example.test/apply","opensOn":"2026-12-10","closesOn":"2027-01-10","eligibilityRules":{"minimumAge":18,"maximumAge":30,"ageCutoffDate":"2026-12-01","qualificationLevel":"TWELFTH","officialReference":"Page 2"}}` |

Recruitments start as drafts. Publishing requires at least one post. The admin verifies the official details before invoking publish. To change or delete a published notice or post, unpublish the notice first. Source and recruitment organization IDs and post recruitment IDs are fixed on creation. A notice can supply an optional `sourceId` from its organization.

Invalid JSON or DTO inputs return 400. Invalid dates, links, or age ranges without a cutoff return 422. Duplicate keys, referenced-parent deletions, or edits to published notices or posts return 409. Omitted or null application dates and rule facts remain unknown. Links must use absolute HTTP(S) URLs without embedded credentials.

## Document upload and processing

Paths below are relative to `/api/v1`. Use a bearer token or a cookie session with the CSRF header on uploads.

| Method | Path | Access and response |
|---|---|---|
| POST | `/documents` | Authenticated private upload. Multipart part `file` |
| POST | `/admin/documents` | ADMIN official upload. Multipart fields `file`, `recruitmentId`, `officialUrl`, and optional `publicationDate` (ISO date) |
| GET | `/documents/{id}`, `/admin/documents/{id}` | Private owner or ADMIN official scope. Returns metadata |
| GET | Both paths with `/status` | Returns current processing state, attempts, page count when available, error code, and update timestamp |
| GET | Both paths with `/pages/{number}` | Returns one-based page number, text, and `ocrRequired` after extraction |

Uploads return 202 with `documentId` and `statusUrl` and set the `Location` header to the status resource. For example, use `curl -H "Authorization: Bearer <token>" -F "file=@notice.pdf;type=application/pdf" http://localhost:8080/api/v1/documents`. Official files are associated with an existing recruitment and prevent deletion of that recruitment while linked. The URL is stored without a server-side fetch.

Status moves from `PENDING` to `PROCESSING`, then `SUCCEEDED`, `FAILED`, or `NEEDS_REVIEW`. Temporary failures can return the job to `PENDING` for a bounded retry. An image-only, blank, or apparently garbled page returns empty text with `ocrRequired: true`. A document with any such page is marked `NEEDS_REVIEW` with `OCR_REQUIRED`. Corrupt or encrypted PDFs and documents beyond page or extraction limits finish as `FAILED`.

Missing multipart fields return 400, unauthorized admin access returns 401 or 403, and missing or inaccessible scoped records and pages return 404. Duplicate uploads within the same scope and account quota exhaustion return 409. Oversized requests return 413. Bad signatures, MIME types, filenames, and official URLs return 422. Rate-limited uploads return 429.

## Official PDF extraction and review

| Method | Path relative to `/api/v1` | Behavior |
|---|---|---|
| POST | `/admin/extractions` | Queue the latest official PDF with `{"documentId":"<uuid>"}`. Returns 202 with `id`, `statusUrl`, and a `Location` header |
| GET | `/admin/extractions?documentId=<uuid>` | Paginated runs and review decisions for an official document |
| GET | `/admin/extractions/{id}` | Status, provider/model, official source URL, draft facts, review result, and sanitized failure code |
| GET | `/admin/extractions/{id}/catalog` | Current catalog snapshot and fingerprint for review |
| POST | `/admin/extractions/{id}/review` | Approve or reject a run awaiting review, with a reason |

All routes require ADMIN. Upload and finish PDF ingestion before submitting. Only the latest attached official PDF with successful text ingestion is eligible. A disabled provider returns 503, private or missing documents return 404, a pending run or unreadable PDF returns 409, excessive input returns 422, and the sixth submission within a minute for an admin returns 429.

Runs progress through `PENDING`, `PROCESSING`, and `NEEDS_REVIEW` or `FAILED`. A decision yields `APPROVED` or `REJECTED`. Each fact uses `{"value":12,"evidence":{"page":2,"quote":"Total vacancies: 12"}}`. Missing facts stay null. Conflicts include both source quotations. Date values use ISO dates, and text facts quote the source with whitespace normalization.

For approval, submit `{"decision":"APPROVE","reason":"Checked the notice pages and current catalog draft","catalogFingerprint":"<fingerprint>"}`. To correct the proposal, include a complete replacement `facts` object in the same request. Its citations and consistency are checked again. A rejection takes `{"decision":"REJECT","reason":"Conditions could not be verified"}`. The reviewed post names must match the draft titles. Populated catalog vacancy counts, notice number, application dates and links, and age bounds require matching cited facts.

Review preserves the approved facts and exact draft snapshot. The existing publish endpoint returns 409 if the latest official PDF or latest extraction lacks approval for the current draft. A later draft edit invalidates the previous approval. Approval records verified data without applying model edits automatically. Existing published notices stay visible until an admin withdraws them.
