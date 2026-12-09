package com.sarkarifit.common.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes the versioned REST health endpoint for uptime checks and smoke verification.
 */
@RestController
@RequestMapping("/api/v1/health")
@Tag(name = "System", description = "System health and operational metadata")
public class HealthController {

    private final HealthService healthService;

    public HealthController(HealthService healthService) {
        this.healthService = healthService;
    }

    @GetMapping
    @Operation(
            summary = "Check API and database health",
            description = "Returns service metadata and sanitized PostgreSQL connectivity status.")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "Service and database are healthy",
                content = @Content(schema = @Schema(implementation = HealthResponse.class))),
        @ApiResponse(
                responseCode = "503",
                description = "Service is degraded because database connectivity failed",
                content = @Content(schema = @Schema(implementation = HealthResponse.class)))
    })
    public ResponseEntity<HealthResponse> getHealth() {
        HealthResponse response = healthService.checkHealth();
        HttpStatus status = response.isHealthy() ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE;
        return ResponseEntity.status(status).body(response);
    }
}
