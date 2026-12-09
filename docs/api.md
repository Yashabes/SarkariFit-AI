# API Reference — SarkariFit AI (v0.2.0)

Base path for application endpoints: `/api/v1`

Error responses follow **RFC 9457 (`application/problem+json`)** with custom extensions:
- `errorCode`: Machine-readable enum (`VALIDATION_ERROR`, `MALFORMED_REQUEST`, `UNAUTHORIZED`, `FORBIDDEN`, `RESOURCE_NOT_FOUND`, `BUSINESS_RULE_VIOLATION`, `CONFLICT`, `RATE_LIMIT_EXCEEDED`, `SERVICE_UNAVAILABLE`, `INTERNAL_ERROR`)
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
