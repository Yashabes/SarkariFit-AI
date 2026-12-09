package com.sarkarifit.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.sarkarifit.config.AppProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(MockitoExtension.class)
class HealthServiceUnitTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-09T13:30:00Z");

    @Mock
    private JdbcTemplate jdbcTemplate;

    private HealthService healthService;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties(
                "sarkarifit-backend",
                "0.1.0",
                "Independent advisory platform",
                new AppProperties.Cors(List.of("http://localhost:5173")));
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        healthService = new HealthService(jdbcTemplate, properties, fixedClock);
    }

    @Test
    void returnsUpWhenDatabaseResponds() {
        when(jdbcTemplate.queryForObject("SELECT 1", Integer.class)).thenReturn(1);

        HealthResponse response = healthService.checkHealth();

        assertThat(response.isHealthy()).isTrue();
        assertThat(response.status()).isEqualTo("UP");
        assertThat(response.database()).isEqualTo("UP");
        assertThat(response.service()).isEqualTo("sarkarifit-backend");
        assertThat(response.version()).isEqualTo("0.1.0");
        assertThat(response.timestamp()).isEqualTo(FIXED_NOW);
        assertThat(response.disclaimer()).contains("Independent advisory platform");
    }

    @Test
    void returnsDownWhenDatabaseCheckFails() {
        when(jdbcTemplate.queryForObject("SELECT 1", Integer.class))
                .thenThrow(new DataAccessResourceFailureException("Connection refused"));

        HealthResponse response = healthService.checkHealth();

        assertThat(response.isHealthy()).isFalse();
        assertThat(response.status()).isEqualTo("DOWN");
        assertThat(response.database()).isEqualTo("DOWN");
        assertThat(response.timestamp()).isEqualTo(FIXED_NOW);
    }
}
