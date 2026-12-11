# Security Controls — SarkariFit AI

## Implemented in v0.1.0
1. **No Hardcoded Credentials:** Externalized database & JWT secrets via environment variables; `.env` ignored in git.
2. **Loopback-Only Container Port Bindings:** `compose.yml` binds PostgreSQL, Mailpit, and backend to `127.0.0.1`.
3. **Minimal Actuator Exposure:** Only `/actuator/health` (`show-details: never`) is permitted; other paths are denied by default (`anyRequest().denyAll()`).
4. **Sanitized Error Responses:** RFC 9457 `ProblemDetail` responses never leak stack traces or internal database errors.
5. **Log Injection Mitigation:** `CorrelationIdFilter` validates `X-Request-Id` against `^[a-zA-Z0-9._-]{1,64}$`.
6. **Non-Root Container Execution & Production Swagger Disablement.**

## Implemented in v0.2.0
1. **BCrypt Password Hashing (Cost 12):** Passwords are never stored or returned in responses or logs.
2. **Short-Lived JWT Access Tokens (`15m`):** Signed with HMAC-SHA256 (`jjwt`), requiring a >=256-bit `JWT_SECRET` validated at startup. `users.token_version` enables immediate revocation on `logoutAll` and password reset.
3. **Hashed Rotating Refresh Tokens (`14d`):** Stored strictly as SHA-256 hex digests in `refresh_tokens`; issued in `HttpOnly`, `SameSite=Lax` cookies (`Secure=true` default and enforced in `prod`). Reuse of a revoked token revokes the entire `family_id`.
4. **Explicit CSRF Protection:** `CookieCsrfTokenRepository.withHttpOnlyFalse()` enforces `X-XSRF-TOKEN` on cookie-authenticated writes and cookie-based `/api/v1/auth/refresh` & `/logout`, while allowing pure `Authorization: Bearer` requests without cookies.
5. **Expiring Single-Use Verification & Reset Tokens:** SHA-256 hashed in `email_verification_tokens` (`24h`) and `password_reset_tokens` (`1h`); prior unused tokens are invalidated on re-issue/use.
6. **Anti-Enumeration & Generic Auth Errors:** Login returns identical `401` messages (`"Invalid email or password."`) with equalized BCrypt check; `forgot-password` and `resend-verification` always return generic `200 OK`.
7. **Auth Rate Limiting:** `AuthRateLimitFilter` enforces per-IP fixed-window limits on `POST` auth endpoints (`429 Too Many Requests` + `Retry-After`).
8. **RBAC & Controlled Admin Bootstrap:** `USER` and `ADMIN` roles enforced at URL (`/api/v1/admin/**`) and method (`@PreAuthorize`) levels. `AdminBootstrapRunner` is disabled by default with no default password.
9. **PII Redaction in Logs:** Auth logs record `userId` UUIDs and never log passwords, raw tokens, or email addresses.

## Implemented in v0.3.0

- Candidate routes use the authenticated principal for ownership and apply existing JWT and cookie CSRF rules. Item reads, updates, and deletes reject cross-user access, including attempts made with an ADMIN account.
- Candidate change events contain the account ID, profile version, reason, and time. Candidate facts such as date of birth, category, and physical measurements are excluded from event payloads and profile change logs.
- Email preferences default to opt-out. Consent is stored for later delivery milestones, which must also enforce verified-recipient requirements.

## Implemented in v0.4.0

- Catalog writes and administrative reads require ADMIN authorization at the security filter and controller. Cookie-authenticated writes use existing CSRF protection.
- Anonymous GET access covers the public job list and job detail. Both queries require a published recruitment. Draft and missing post IDs return the same public response.
- Official links accept absolute HTTP(S) URLs without credentials. The server stores them as data. Administrators verify provenance before publication.

## Implemented in v0.5.0

- Private document metadata, status, and page queries require the uploader's account. Administrator routes only resolve official documents. Both upload routes retain the existing JWT and cookie CSRF rules.
- Uploads validate multipart MIME, signature, filename, and size before saving. PostgreSQL serializes per-account quota enforcement and tracks upload counts. Extraction limits pages and text and uses one scheduled worker per instance.
- The adapter stores files outside the web root with generated names. The API exposes neither original file paths nor raw PDF download routes. The backend stores official URLs as provenance and does not fetch them.
- Processing records carry sanitized failure codes. Application logs exclude PDF content and user filenames.

## Implemented in v0.6.0

- Provider access is disabled by default. When enabled, only page text and page numbers from the latest, successfully processed official PDF enter the provider request. Private PDFs and candidate data remain outside this workflow. Recognizable email addresses, Indian mobile numbers, and common PAN and grouped Aadhaar patterns are masked before submission. Original pages are used to validate citations.
- Source text is passed as untrusted data in a separate message. The integration exposes no model tools. Every proposed fact needs a verified page quotation, and an administrator must confirm the draft and resolve conflicts before publication.
- Provider requests, responses, and credentials are excluded from application extraction logs. Raw responses, validated proposals, and reviewed snapshots have separate storage. Admin endpoints expose the review record and keep raw provider output internal.

## Implemented in v0.7.0

- Eligibility is evaluated for the authenticated user. The candidate endpoint accepts a post ID and derives ownership from the principal. Results are marked private with no-store caching.
- Only administrators can configure a policy, and writes require a draft post and retain the existing JWT and cookie CSRF rules. Published candidates cannot access draft posts through eligibility.
- A document-backed citation must match the stored official page. Evaluation uses the candidate profile inside the backend and sends no data to any AI provider. Stored explanations avoid raw candidate identifiers and measurements.

## Implemented in v0.8.0

- Recommendation and scenario routes require authentication. User IDs come from the principal and the recommendation cache is keyed by account. Candidate responses use no-store caching.
- Scenarios accept temporary assumptions through a CSRF-protected write route and evaluate them in a read-only transaction. Candidate data stays inside the backend and the published catalog is the source of the rules.


## Implemented in v0.9.0

- Authenticated chat sessions and private PDFs require owner access. Private processing requires explicit consent before indexing may send text to OpenAI. The existing cookie CSRF protection applies to chat writes.
- Official answers require a published post and the currently approved official source effective at publication. SQL filters the exact document, review, and post. The service rechecks the active source before saving an answer. Prior turns from superseded versions are excluded from the history API and model context.
- The adapter keeps source excerpts and user questions in an untrusted JSON user message, disables model tool execution, and accepts citations only when IDs and exact quotes match retrieved passages. Citation links come from stored official metadata.
- Recognizable contact and identifier patterns are redacted before provider submission. The optional personalized context contains only deterministic eligibility and application status. Prompts and private excerpts are excluded from application metrics. Account budgets, source and context limits, and provider timeouts bound requests.


## Implemented in v0.10.0

- Private PDFs and personalized results use caller ownership checks. Administrators access official PDFs through a dedicated role-protected route. Candidate access to official summaries checks current publication and review state. A comparison validates access to both PDFs.
- Private summaries require explicit consent. Recognizable identifiers are redacted before external provider calls. Personalized prompts contain only approved post excerpts, and the Java eligibility result is attached within the backend without sending candidate profile data to the provider.
- PDF text and intermediate findings enter the provider as untrusted data. Tools are disabled. The service validates exact quotes and numeric support and constructs citation links from stored metadata. The worker logs only sanitized error codes and failure types. Existing cookie CSRF rules apply to writes.


## Implemented in v0.11.0

- Exam and syllabus routes require authentication and use the existing CSRF protection for cookie-authenticated POST requests. They restrict reads to published posts and current approved evidence. Missing and draft IDs share the same response.
- Deterministic comparison and guidance use only published source records. They read neither candidate profiles nor private PDFs. The optional embedding adapter receives screened official topic labels and shares the authenticated account's persistent AI rate budget.
- The service rechecks source versions after optional matching. Provider failures return deterministic results with suggestions marked unavailable. Responses use no-store caching.


## Implemented in v0.12.0

- Discovery polling uses fixed official hosts and paths. The HTTPS client validates all addresses returned to its DNS resolver and uses that resolver for the actual connection. Redirect destinations are validated before any request, and TLS certificate and hostname checks remain enabled.
- The poller sends no credentials or cookies, checks robots rules, spaces requests, and enforces timeouts and byte caps. Known access denials and challenges become sanitized run failures. The SSC and UP Police entries have no live adapter.
- Staged bytes are held in PostgreSQL behind the administrator workflow. API reads return metadata and coverage only. The draft import and dismissal routes require ADMIN with existing CSRF protection. Discovery never publishes a recruitment or changes active official evidence.


### Live-source follow-up

SSC accepts only its fixed public listing query and attachment path. Existing host, TLS, address, redirect, and robots checks remain in force. The UP Police submission route is ADMIN-only and validates provenance as data. It performs no outbound request. The certificate returned for RRB Chandigarh does not cover the requested host, and the application does not add an inspection CA or bypass certificate verification.

Manual uploads validate exact board hostnames, HTTPS, normalized paths, PDF signature and size. The worker recomputes the stored SHA-256 before decoding. The supplied URL is retained as administrator-attested provenance. The server cannot authenticate that the selected local file came from that URL. Administrator approval remains necessary.

### v0.13.0 amendment review

ADMIN authorization and the existing CSRF checks apply to linking, reading amendment history and activation. Linkage requires an explicit target recruitment and reason. Publication checks run under a recruitment lock, and ordinary publication cannot bypass a pending amendment or verified cancellation. Pending revisions also block replacement of the reviewed PDF. New structured rules are validated against the revised PDF. Historical evidence can support an unchanged policy that was present in the prior published snapshot. Only current approved chunks are retrieved for candidate chat.

### v0.14.0 notification center

Every inbox query and update includes the authenticated account ID. Counts and bulk changes use the same ownership constraint. Cookie-authenticated writes require CSRF. Responses use no-store, and inbox payloads omit private profile facts and eligibility evidence. Delivery rechecks account and channel preferences under the account lock and checks the official recruitment state under a shared recruitment lock.

### v0.15.0 optional email

The SMTP destination is loaded from the registered account while delivery holds the account lock. Subjects are generic and templates escape HTML. Optional email requires explicit opt-in and current email verification. Public unsubscribe links carry a random, subscription-specific bearer UUID. GET displays a no-store confirmation with a no-referrer policy. The CSRF exception is restricted to the unsubscribe action, which requires the token and can only revoke job email. Tokens rotate on consent changes. Treat URLs in captured mail as private. Existing authentication mail uses its own service.
