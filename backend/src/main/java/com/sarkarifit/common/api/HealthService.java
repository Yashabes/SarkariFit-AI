package com.sarkarifit.common.api;

import com.sarkarifit.config.AppProperties;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Evaluates backend service and PostgreSQL readiness without exposing connection internals.
 */
@Service
public class HealthService {

    private static final Logger log = LoggerFactory.getLogger(HealthService.class);
    private static final String STATUS_UP = "UP";
    private static final String STATUS_DOWN = "DOWN";

    private final JdbcTemplate jdbcTemplate;
    private final AppProperties appProperties;
    private final Clock clock;

    public HealthService(JdbcTemplate jdbcTemplate, AppProperties appProperties, Clock clock) {
        this.jdbcTemplate = jdbcTemplate;
        this.appProperties = appProperties;
        this.clock = clock;
    }

    public HealthResponse checkHealth() {
        String dbStatus = isDatabaseReachable() ? STATUS_UP : STATUS_DOWN;
        String overallStatus = STATUS_UP.equals(dbStatus) ? STATUS_UP : STATUS_DOWN;

        return new HealthResponse(
                overallStatus,
                appProperties.serviceName(),
                appProperties.version(),
                dbStatus,
                Instant.now(clock),
                appProperties.disclaimer()
        );
    }

    private boolean isDatabaseReachable() {
        try {
            Integer result = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            return result != null && result == 1;
        } catch (DataAccessException ex) {
            log.warn("Database health check failed: {}", ex.getClass().getSimpleName());
            return false;
        }
    }
}
