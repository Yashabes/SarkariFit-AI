package com.sarkarifit.common.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * Public system health response DTO returned by {@code GET /api/v1/health}.
 */
@Schema(description = "Service and database health status")
public record HealthResponse(
        @Schema(description = "Overall service status", example = "UP")
        String status,
        @Schema(description = "Service identifier", example = "sarkarifit-backend")
        String service,
        @Schema(description = "Application semantic version", example = "0.1.0")
        String version,
        @Schema(description = "Database connectivity status", example = "UP")
        String database,
        @Schema(description = "UTC timestamp of the health check")
        Instant timestamp,
        @Schema(description = "Independent non-government advisory disclaimer")
        String disclaimer
) {
    public boolean isHealthy() {
        return "UP".equals(status);
    }
}
