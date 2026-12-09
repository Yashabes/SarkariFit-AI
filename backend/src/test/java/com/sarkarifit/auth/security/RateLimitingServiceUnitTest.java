package com.sarkarifit.auth.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.sarkarifit.support.TestAppProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class RateLimitingServiceUnitTest {

    @Test
    void enforcesMaxRequestsPerWindowAndResetsInNextWindow() {
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-10T00:00:10Z"));
        Clock clock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now.get();
            }
        };

        RateLimitingService service = new RateLimitingService(
                TestAppProperties.create("disclaimer", "unit-test-only-hmac-secret-with-more-than-32-bytes", 2),
                clock);

        assertThat(service.tryAcquire("127.0.0.1:/api/v1/auth/login").allowed()).isTrue();
        assertThat(service.tryAcquire("127.0.0.1:/api/v1/auth/login").allowed()).isTrue();

        RateLimitingService.RateLimitDecision denied =
                service.tryAcquire("127.0.0.1:/api/v1/auth/login");
        assertThat(denied.allowed()).isFalse();
        assertThat(denied.retryAfterSeconds()).isGreaterThanOrEqualTo(1L);

        // Next 1-minute bucket resets counter
        now.set(Instant.parse("2026-12-10T00:01:05Z"));
        assertThat(service.tryAcquire("127.0.0.1:/api/v1/auth/login").allowed()).isTrue();
    }
}
