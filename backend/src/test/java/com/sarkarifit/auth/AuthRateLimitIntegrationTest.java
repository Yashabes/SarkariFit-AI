package com.sarkarifit.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.sarkarifit.auth.dto.LoginRequest;
import com.sarkarifit.support.AbstractPostgresIntegrationTest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "app.security.rate-limit.auth.max-requests=3")
class AuthRateLimitIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @TestConfiguration
    static class FixedWindowClock {

        @Bean
        @Primary
        Clock rateLimitTestClock() {
            return Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC);
        }
    }

    @Test
    void returns429WithRetryAfterWhenAuthRateLimitExceeded() {
        LoginRequest request = new LoginRequest("ratelimit@example.com", "WrongPass#123");

        for (int i = 0; i < 3; i++) {
            ResponseEntity<String> attempt =
                    restTemplate.postForEntity("/api/v1/auth/login", request, String.class);
            assertThat(attempt.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        ResponseEntity<Map<String, Object>> blocked = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(request),
                new ParameterizedTypeReference<>() {});

        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(blocked.getHeaders().getFirst("Retry-After")).isNotBlank();
        assertThat(blocked.getBody()).containsEntry("errorCode", "RATE_LIMIT_EXCEEDED");
    }
}
