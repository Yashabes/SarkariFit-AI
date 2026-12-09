# Security Controls — SarkariFit AI

## Implemented in v0.1.0

1. **No Hardcoded Credentials:** `application.yml`, `application-prod.yml`, and `compose.yml` require database credentials from environment variables. `.env` is excluded via `.gitignore`.
2. **Loopback-Only Container Port Bindings:** `compose.yml` binds PostgreSQL (`5432`) and backend (`8080`) exclusively to `127.0.0.1` for local development.
3. **Minimal Actuator Exposure:** Only `/actuator/health` (including liveness/readiness probes) is exposed with `show-details: never`. Sensitive endpoints (`env`, `beans`, `configprops`, `heapdump`) are not exposed.
4. **Sanitized Error Responses:** `GlobalExceptionHandler` and `server.error.*` settings prevent stack traces, SQL errors, or internal exception messages from leaking in HTTP responses.
5. **Log Injection Mitigation:** `CorrelationIdFilter` validates incoming `X-Request-Id` headers against `^[a-zA-Z0-9._-]{1,64}$` before adding to MDC and response headers.
6. **Non-Root Container Execution:** `backend/Dockerfile` creates and runs under an unprivileged `sarkarifit` OS user.
7. **Swagger UI Disabled in Production:** `application-prod.yml` sets `springdoc.swagger-ui.enabled=false`.

## Planned Controls (Upcoming Milestones)

- `v0.2.0`: Spring Security, BCrypt/Argon2 password hashing, short-lived JWT access tokens, hashed rotating refresh tokens, verification/reset token lifecycle, RBAC (`USER`, `ADMIN`), rate limiting.
