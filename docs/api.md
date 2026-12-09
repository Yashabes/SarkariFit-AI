# API Reference — SarkariFit AI (v0.1.0)

Base path for application endpoints: `/api/v1`

Error responses follow **RFC 9457 (`application/problem+json`)** with custom extensions:
- `errorCode`: Machine-readable enum (`VALIDATION_ERROR`, `MALFORMED_REQUEST`, `RESOURCE_NOT_FOUND`, `BUSINESS_RULE_VIOLATION`, `CONFLICT`, `SERVICE_UNAVAILABLE`, `INTERNAL_ERROR`)
- `timestamp`: UTC ISO-8601 timestamp
- `requestId`: Correlation ID matching `X-Request-Id` response header
- `fieldErrors` (validation failures only): Array of `{ "field": "...", "message": "..." }`

---

## Endpoints

### `GET /api/v1/health`

Checks application and PostgreSQL database connectivity.

**Responses:**
- `200 OK` (`application/json`):
```json
{
  "status": "UP",
  "service": "sarkarifit-backend",
  "version": "0.1.0",
  "database": "UP",
  "timestamp": "2026-12-09T13:30:00Z",
  "disclaimer": "SarkariFit AI is an independent advisory platform and is not affiliated with any government body. Always verify details on official recruitment portals."
}
```
- `503 Service Unavailable`: Same schema with `"status": "DOWN"` and `"database": "DOWN"` when the database check fails.

### Actuator & OpenAPI Endpoints

- `GET /actuator/health` — Aggregate health (`show-details: never`)
- `GET /actuator/health/liveness` — Container liveness state
- `GET /actuator/health/readiness` — Database + readiness state
- `GET /v3/api-docs` — OpenAPI 3 specification JSON
- `GET /swagger-ui.html` — Interactive Swagger UI (disabled in `prod` profile)
