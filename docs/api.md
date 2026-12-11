# API Reference — SarkariFit AI (v0.15.0)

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

## Deterministic candidate eligibility

| Method | Path relative to `/api/v1` | Behavior |
|---|---|---|
| GET | `/jobs/{postId}/eligibility` | Evaluate the signed-in candidate for a published post. Draft and missing posts return 404 |
| GET | `/admin/posts/{postId}/eligibility-policy` | Read the configured policy, source document ID, and rule fingerprint |
| PUT | `/admin/posts/{postId}/eligibility-policy` | Replace the draft policy. Published posts return 409 |
| DELETE | `/admin/posts/{postId}/eligibility-policy` | Remove the configured draft policy. Returns 204 |

The candidate response includes `postId`, `status`, `applicationStatus`, `profileVersion`, `ruleVersion`, `evaluatedAt`, and the `mandatory` and `optional` checks. A check returns its outcome, explanation, evidence, and any child checks. Evidence carries the official URL and, where available, the document ID, page, section, and quote. The latest result is stored for the authenticated account. Candidate responses use `Cache-Control: no-store`.

| Status | Meaning |
|---|---|
| `ELIGIBLE` | Mandatory requirements are met |
| `CONDITIONALLY_ELIGIBLE` | An explicit conditional route applies, subject to the stated proof deadline |
| `NOT_ELIGIBLE` | A mandatory requirement fails and no applicable alternative can satisfy it |
| `NEEDS_VERIFICATION` | The policy, a candidate fact, or an official requirement needs verification |

Example manual policy for a draft post. The section references are synthetic.

```json
{
  "mandatory": {
    "type": "GROUP", "operator": "ALL",
    "rules": [
      {
        "type": "AGE", "cutoff": "2026-01-01", "minimum": 18, "maximum": 27,
        "allowStacking": false, "evidence": {"section": "Age limits"},
        "relaxations": [
          {"extraYears": 3, "categories": ["OBC_NCL"], "evidence": {"section": "Age relaxation table"}}
        ]
      },
      {
        "type": "EDUCATION", "levels": ["UG"], "branches": ["Civil Engineering"],
        "completionCutoff": "2026-06-01", "finalYearProofBy": "2026-12-31",
        "evidence": {"section": "Qualifications"}
      }
    ]
  },
  "optional": []
}
```

`GROUP` combines rules using `ALL` or `ANY`. Every leaf and relaxation requires evidence. With an official PDF attached, include its one-based `page` and a quotation that occurs on that page. For a manually maintained notice, set the official notice URL in the recruitment and provide a `section` reference. Optional checks leave the overall status unchanged.

- `AGE` uses an official `cutoff` and inclusive bounds. `leapBirthday` accepts `FEBRUARY_28` or `MARCH_1` (default). A relaxation can specify categories, disability, minimum disability percentage, and ex-serviceman status. Its stated conditions combine with AND. The greatest applicable upper-age extension is used unless the official rule explicitly permits stacking.
- `EDUCATION` uses explicit accepted levels, degree names, and branches. All criteria within a leaf apply to one qualification. Use `ANY` for alternative or equivalent paths. The qualification create and replace APIs now accept nullable `finalYear` for pursuing qualifications. A conditional path requires `finalYear: true` and an expected completion date on or before the policy's `finalYearProofBy`.
- `EXPERIENCE` uses an official `cutoff` and either `minimumMonths` or `minimumDays`. It can limit accepted sectors or exact role names. Overlapping periods count once. Days count inclusively, and months count as completed calendar months per merged interval. Ongoing work accrues through the earlier of the cutoff or today.
- `ATTRIBUTE` accepts `NATIONALITY`, `DOMICILE`, or `GENDER` and a list of accepted values. `PHYSICAL` accepts `HEIGHT_CM`, `WEIGHT_KG`, `CHEST_UNEXPANDED_CM`, `CHEST_EXPANDED_CM`, and `CHEST_EXPANSION_CM`, with inclusive minimum or maximum bounds. `MANUAL` records a requirement that needs verification.

Posts without a configured policy remain evaluable. Known standalone baseline checks can identify failures, and the complete eligibility requirements still need verification. Document-backed legacy posts require a structured policy for a definitive result.

## Personalized recommendations and scenarios

| Method | Path relative to `/api/v1` | Behavior |
|---|---|---|
| GET | `/jobs/recommended` | Returns recommendations for the signed-in candidate |
| POST | `/eligibility/scenarios` | Compares current and projected eligibility for a published post |

Recommendations support `organization` (code), `category`, and `location` as case-insensitive exact filters, plus `applicationStatus` and `eligibilityStatus`. Closed posts are omitted by default. The list contains eligible, conditional, and needs-verification posts. Each item includes its official links, preference reasons, and cited eligibility checks. The response includes `missingProfileFields`, `profileVersion`, and `evaluatedOn`.

`jobs` uses the standard zero-based page envelope with default `size=20` and maximum 50. The SQL shortlist is limited to 200 posts per filter combination. `shortlistTruncated` indicates that additional published posts matched the SQL filters. Totals and rank cover the analyzed shortlist. Preference fit scores one point each for organization, category, location, and technical focus. Focus matches category labels `TECHNICAL` or `NON_TECHNICAL` with case and hyphen normalization. A candidate who declines relocation and has saved locations sees only posts in those locations. When no location is saved, the response prompts for one.

Example scenario body with illustrative dates:

```json
{
  "postId": "<uuid>",
  "asOf": "2027-06-30",
  "continueCurrentEmployment": true,
  "projectedQualifications": [
    {"level": "UG", "degree": "B.Tech", "branch": "Civil Engineering", "completionDate": "2027-06-01"}
  ]
}
```

The scenario date must be today or later in India. Up to ten projected qualifications may be added, each with a completion date between today and the scenario date. Continuing employment is opt-in. With the option off, current jobs accrue through today. Existing qualifications do not automatically become completed. The response contains `current`, `projected`, and the assumptions used. Each result shows application status independently, and all official policy cutoff dates stay fixed. Both endpoints require authentication and return `Cache-Control: no-store`. Cookie-authenticated scenario requests require CSRF. Draft and missing scenario posts return 404.


## Citation chat

| Method and route | Behavior |
|---|---|
| `POST /api/v1/chat/sessions` | Creates an owner-only session and returns 201 with a Location header. Supply exactly one `postId` or `documentId`. A private PDF also requires `allowPrivateDocumentProcessing: true`. |
| `GET /api/v1/chat/sessions/{id}` | Returns the session and turns from the currently accessible evidence version. A withdrawn post or inaccessible session returns 404. |
| `POST /api/v1/chat/sessions/{id}/messages` | Accepts `{"question":"Which form is required?","language":"EN","includeEligibility":false}`. Questions are limited to 1,000 characters. The language is `EN` or `HI`. Set `includeEligibility` only for a post. |

All routes require authentication and use `Cache-Control: no-store`. Cookie-authenticated writes require CSRF. The answer includes an `outcome` of `ANSWERED`, `INSUFFICIENT_EVIDENCE`, or `CONFLICTING_EVIDENCE`, a text response, and citation objects with document ID, review ID for official documents, document title, one-based page, section, verbatim quote, and an official URL when available. Private document citations have no official URL. Optional eligibility includes Java's `status` and the independent `applicationStatus`.

Missing, unreviewed, or low-similarity evidence can produce an abstention. Invalid source selections or consent return 422, concurrent turns or a changed source return 409, account request limits return 429, and disabled or temporarily unavailable providers return 503. Each session accepts up to 30 questions. Historical answers from superseded sources stay out of the history and follow-up context. The API retains the session's total turn count across source versions.


## Document summaries

| Method and route | Behavior |
|---|---|
| `POST /api/v1/documents/{id}/summaries` | Requests a summary for a private PDF owned by the caller or a current, reviewed PDF from a published recruitment. |
| `GET /api/v1/documents/{id}/summaries/{summaryId}` | Reads the job status, progress, and available result. |
| `POST /api/v1/admin/documents/{id}/summaries` | Requests a general summary or amendment comparison for official PDFs, including drafts. Requires ADMIN. |
| `GET /api/v1/admin/documents/{id}/summaries/{summaryId}` | Reads an official summary job. Requires ADMIN. |

Specify both `mode` and `language`. Supported languages are `EN` and `HI`.

| Mode | Scope and output |
|---|---|
| `QUICK` | Short highlights plus separately retained key facts and exceptions. |
| `SECTION_WISE` | Findings grouped by document section, with highlights. |
| `ELIGIBILITY` | Source requirements, alternatives, and exceptions. |
| `SYLLABUS` | Subjects, syllabus topics, and exam-content requirements. |
| `FEES_SALARY` | Application charges, concessions, and pay. |
| `DATES` | Deadlines, milestones, and relevant cutoffs. |
| `PERSONALIZED` | Requires `postId` and its current reviewed official PDF. Uses approved post evidence and attaches the signed-in candidate's Java eligibility result. |
| `AMENDMENT_COMPARISON` | Requires `earlierDocumentId`. Both private PDFs must belong to the caller, or both official PDFs must belong to the same recruitment. Only approved historical official PDFs can be selected through the candidate route. |

Example for a private PDF:

```json
{"mode":"SECTION_WISE","language":"EN","allowPrivateDocumentProcessing":true}
```

Private PDF requests require `allowPrivateDocumentProcessing: true`, including comparisons. Summary state is `PENDING`, `PROCESSING`, `SUCCEEDED`, or `FAILED`. The response includes phase, mapped and total chunks, attempts, timestamps, and a sanitized error code when available. POST returns 202 with a Location for queued and running jobs, and 200 for a cached terminal job. Poll the Location with GET. Cookie-authenticated writes require CSRF, and summary responses use `Cache-Control: no-store`.

Results include page coverage and unreadable page numbers, exact cited quotes, and `evidenceStatus`. Each citation identifies its document, title, one-based page, section, and official URL if present. `NO_RELEVANT_EVIDENCE` means the job found no validated findings for the requested focus. The amendment result can report `CHANGED`, `UNCHANGED`, `EARLIER_ONLY`, `CURRENT_ONLY`, or `UNCLEAR`. One-sided evidence describes what was observed in the cited excerpts. It does not imply an official addition or removal.

Inaccessible documents or jobs return 404. Pending PDF ingestion and stale personal assessments return 409. Invalid scope, comparison inputs, or consent return 422. The queue allows up to three active jobs and twenty new jobs per account in rolling 24 hours, with 429 at the limit. A new job requiring a disabled provider returns 503. Existing cache entries remain readable while their source is accessible.


## Exam comparison and preparation

| Method and route | Behavior |
|---|---|
| `POST /api/v1/jobs/compare` | Compares qualifications, age, fees, pay, application dates, selection stages, and syllabus in request order. Requires two to five published posts. |
| `POST /api/v1/syllabus/compare` | Returns common and unique topics within approved excerpts for two to five published posts. Optional `includeSuggestions: true` requests advisory embedding matches. |
| `POST /api/v1/syllabus/preparation` | Returns a cited study sequence for one to five published posts. It starts with shared topics where available, then includes post-specific practice and official-source checks. |

Example body for the syllabus comparison:

```json
{"postIds":["<uuid-1>","<uuid-2>"],"language":"HI","includeSuggestions":false}
```

Use `EN` or `HI` for localized display labels and guidance. Official terms and quotations keep their original wording. Facts include a typed `value` and a `citation` with the official URL and any available PDF, review, page, and quote. Unknown fields are `null`. `APPROVED_DOCUMENT` facts come from the latest approved official evidence. `PUBLISHED_CATALOG` facts come from administrator-verified catalog fields on posts without an official PDF. `EVIDENCE_UNAVAILABLE` indicates the current PDF-backed evidence is unavailable.

Syllabus status is `REVIEWED_EXCERPT`, `PARTIAL_EXCERPT`, `UNRESOLVED`, or `UNKNOWN`. `commonTopics` lists keys observed on at least two posts. `uniqueTopics` lists keys observed on one selected post. These labels describe the approved excerpts. Each occurrence retains its official term and citation. Possible matches refer to the returned topic keys and carry a cosine score. They remain advisory and have no effect on confirmed overlap or preparation. `suggestionStatus` is `NOT_REQUESTED`, `NO_CANDIDATES`, `UNAVAILABLE`, `COMPLETE`, or `LIMITED`.

All routes require authentication, use `Cache-Control: no-store`, and apply cookie CSRF protection. Invalid request shapes return 400, repeated post IDs return 422, and an unpublished or missing post returns 404. An evidence change during optional matching can return 409. Embedding requests share the chat AI rate limit and can return 429. The deterministic comparison and preparation paths work without provider access.


## Official recruitment discovery

| Method and route | Behavior |
|---|---|
| `GET /api/v1/admin/discovery/sources` | Shows configured and unavailable sources, next scheduled poll, last success/failure, and failure code. |
| `GET /api/v1/admin/discovery-runs` | Lists poll history with found, validated download, and newly staged counts. Supports `page` and `size`. |
| `GET /api/v1/admin/discovery/notices` | Lists the review inbox. Supports `page` and `size`. |
| `GET /api/v1/admin/discovery/notices/{id}` | Shows source, official identifier, PDF checksum, text coverage, workflow status, and linked draft/document/extraction IDs. |
| `POST /api/v1/admin/discovery/notices/{id}/import` | Creates a draft and uploads the staged PDF into the existing official document pipeline. Repeating an already imported request returns the existing entry. |
| `POST /api/v1/admin/discovery/notices/manual/{organization}` | Upload a manually obtained board PDF. See the [multipart fields and PowerShell example](#administrator-assisted-rrb-and-upprpb-intake). |
| `POST /api/v1/admin/discovery/notices/{id}/retry` | Requeue failed staged PDF processing or failed ingestion of the imported document. |
| `POST /api/v1/admin/discovery/notices/{id}/dismiss` | Dismisses an item awaiting review or with failed PDF processing. Releases staged PDF bytes and retains deduplication metadata. |

Example import body with optional verified overrides:

```json
{"organizationId":"<uuid>","noticeNumber":"01/2026","title":"Verified title"}
```

The source number and title are defaults when available. SSC entries require an administrator to supply the verified official notice number on import. Import requires a new `NOTICE` in `NEEDS_REVIEW`. Items detected as `AMENDMENT` remain available for review and return 409 from draft import. Existing catalog uniqueness checks apply. All routes require ADMIN and use no-store responses. Cookie-authenticated writes require CSRF.

Run states are `RUNNING`, `SUCCEEDED`, `UNCHANGED`, and `FAILED`. Inbox states include `QUEUED`, `PROCESSING`, `NEEDS_REVIEW`, `FAILED`, `IMPORTED`, and `DISMISSED`. Imported items also track structured extraction waiting, queueing, or manual review. Consult the linked extraction record for its review or processing outcome. Discovery creates no published records.

### Administrator-assisted RRB and UPPRPB intake

Send multipart form data to `POST /api/v1/admin/discovery/notices/manual/{organization}`. Select `rrb` or `up-police`. Required parts are `file` (application/pdf), `title`, `officialUrl` (direct HTTPS PDF) and `kind` (`NOTICE`, `AMENDMENT`, `CORRIGENDUM` or `CANCELLATION`). Optional fields are `noticeNumber`, `noticeDate` (YYYY-MM-DD) and single-line `remarks` (1,000 characters maximum). Identical content returns the existing notice ID. RRB mirrors share checksum detection. The default size limit is 5 MiB.

1. Open the board's notices page in a browser, open the detailed recruitment PDF, copy its final official PDF URL, and save the original file. For RRB use Chandigarh or a supported regional board. For UPPRPB use the board's notice page and a PDF under `/FilesUploaded/Notice/`. If the browser reports a certificate error, use an authorized connection or an official regional mirror that validates. [RRB Chandigarh](https://www.rrbcdg.gov.in/) ? [UPPRPB](https://uppbpb.gov.in/Home/Notice)
2. In PowerShell, supply your administrator bearer token locally as `$token`. Supply the exact copied URL, PDF path and published title. Use `up-police` in place of `rrb` for UPPRPB.

```powershell
$base = 'http://localhost:8080/api/v1/admin'
$pdf = Read-Host 'Local PDF path'
$url = Read-Host 'Official PDF URL'
$title = Read-Host 'Official notification title'
$notice = curl.exe --fail-with-body -sS -H "Authorization: Bearer $token" -F "file=@$pdf;type=application/pdf" --form-string "officialUrl=$url" --form-string "title=$title" -F 'kind=NOTICE' "$base/discovery/notices/manual/rrb" | ConvertFrom-Json
$headers = @{ Authorization = "Bearer $token" }
Invoke-RestMethod "$base/discovery/notices/$($notice.id)" -Headers $headers
(Get-FileHash -Algorithm SHA256 -LiteralPath $pdf).Hash -eq $notice.sha256
```

3. At `NEEDS_REVIEW`, verify provenance and text coverage. For a new recruitment, POST to `/discovery/notices/{id}/import` under the same admin base with JSON containing `organizationId` and, when absent, the verified `noticeNumber`. Alternatively dismiss the item. The document worker ingests imported files. Structured extraction and an English quick summary queue independently once eligible. Configure the corresponding providers to generate results. Follow `documentId`, `extractionRunId` and `summaryId` in the notice response. For a failed staged PDF, `POST /discovery/notices/{id}/retry` requeues the original bytes. The same endpoint retries a failed ingestion job after import.
4. Read the extracted facts at `GET /extractions/{extractionRunId}` and the summary at `GET /documents/{documentId}/summaries/{summaryId}`. Correct and approve or reject using the review API above. Publishing remains an explicit catalog decision. Corrigenda, cancellations and other amendments stay in the inbox until a reviewer dismisses or links them through the amendment API. Detection uses source URL or supplied identifier when content changes.
5. For restart verification, save the notice, document and summary IDs, restart the backend with `docker compose restart backend`, wait for readiness and repeat the GETs. Compare the SHA-256 and page data. Retain both named volumes.

## Recruitment amendments

All paths below are relative to `/api/v1/admin` and require an administrator. Cookie-authenticated writes require CSRF.

| Request | Purpose |
|---|---|
| `POST /amendments` | Confirm a discovery inbox amendment, corrigendum or cancellation belongs to a currently published recruitment. Supply JSON with `noticeId`, `recruitmentId` and a nonblank `reason`. |
| `GET /amendments/{noticeId}` | Read both document IDs, version number, snapshots, changed post fields, reviewer identities and timestamps. A pending revision includes the current draft and its fingerprint. |
| `POST /amendments/{noticeId}/activate` | Supply the reviewed `catalogFingerprint` and `reason`. Publishes an approved revision or records a verified cancellation. Repeating a successful activation returns the same audit record. |

1. Compare the original notice with the inbox PDF. Confirm the issuing authority, notice number and posts before linking. Leave an uncertain relationship in the inbox. **Linking immediately withdraws the original listing for review.** Both PDFs remain available to administrators. The prior document ID is null for legacy catalog-only publications.
2. Review the revised official PDF using the existing document and extraction endpoints. Edit affected dates, posts and eligibility policies through the catalog APIs. Inspect `postChanges` and compare `before_catalog` with `draftCatalog`. Recheck retained rules against the amendment. Unchanged facts from a previously document-backed approval can retain their original evidence. Changed structured policies require citations to the revised PDF.
3. Approve the extraction, fetch the current amendment fingerprint and activate. Fingerprint drift or missing approval returns 409. Public recruitment and post IDs remain stable. The cancellation path requires readable PDF ingestion and an explicit administrator decision. It leaves the recruitment withdrawn.
4. Previously evaluated candidates and cached matches on the recruitment enter a durable re-evaluation queue. The audit response includes `pendingEvaluations`. Published post chat uses only the current document and extraction review. The embedding worker can reuse matching vectors while recording new page citations. Provider availability affects indexing latency.

## In-app notifications

| Method and path | Behavior |
|---|---|
| `GET /api/v1/notifications?page=0&size=20` | Returns the authenticated user's inbox, newest first. Size is limited to 100. Items contain `id`, `kind`, post title and ID, official URL, creation time and nullable `readAt`. |
| `GET /api/v1/notifications/unread-count` | Returns `{"unreadCount":3}`. |
| `PATCH /api/v1/notifications/{id}/read` | Send `{"read":true}` or `{"read":false}`. Returns the updated item. An unknown ID or another account's ID returns 404. |
| `POST /api/v1/notifications/read-all` | Returns the number of newly read items as `{"updated":3}`. |
| `GET`, `PUT /api/v1/preferences/notifications` | Existing preference resource. The additional boolean `conditionalMatchesEnabled` defaults to false. In-app alerts and amendment alerts default to enabled. |

A new publication or a candidate profile change can generate a `MATCH` or opted-in `CONDITIONAL_MATCH`. A previously matched candidate can receive `AMENDMENT` even when the revised criteria make them ineligible, or `CANCELLATION` after verified withdrawal. The worker checks current preferences, account status and official publication state before delivery. Closed applications and hard relocation restrictions exclude new match alerts. The center uses bearer authentication or a cookie session with CSRF protection on writes. Alerts are available in-app independently of email and digest settings.

## Registered email alerts

Use the authenticated `GET` and `PUT /api/v1/preferences/notifications` endpoints. Email defaults to off. The example enables a daily digest and deadline reminders. The existing PUT replaces the preference values.

```json
{"inAppEnabled":true,"emailAlertsEnabled":true,"deadlineRemindersEnabled":true,"amendmentAlertsEnabled":true,"conditionalMatchesEnabled":false,"alertFrequency":"DAILY_DIGEST"}
```

Email goes to the enabled candidate's verified registered address. Immediate, daily and weekly frequency values are `IMMEDIATE`, `DAILY_DIGEST` and `WEEKLY_DIGEST`. Digest work becomes eligible at the next midnight or the following Monday midnight in Asia/Kolkata. A batch contains up to 40 items for one recipient. Time-sensitive reminders go individually on the 7th, 3rd and last day before closing, when the candidate still matches and has reminders enabled. Both channels use those same calendar dates.

| Endpoint | Behavior |
|---|---|
| `GET /api/v1/email-alerts/unsubscribe?token=?` | Opens a confirmation form. Opening or scanning the link preserves consent. |
| `POST /api/v1/email-alerts/unsubscribe` | Accepts the form field `token`. Disables optional job email for that subscription. No sign-in is needed. Repeated submissions give the same confirmation. |

Unsubscribe leaves account verification, password resets and in-app settings intact. To re-enable job emails, sign in and change notification preferences. Old links cannot disable the new subscription.
