package com.sarkarifit.auth.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sarkarifit.config.AppProperties;
import com.sarkarifit.support.TestAppProperties;
import com.sarkarifit.user.entity.Role;
import com.sarkarifit.user.entity.UserEntity;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class JwtServiceUnitTest {

    private static final String TEST_SECRET =
            "unit-test-only-hmac-secret-with-more-than-32-bytes-length";

    @Test
    void rejectsShortJwtSecretOnStartup() {
        AppProperties shortSecretProps = TestAppProperties.create("disclaimer", "too-short", 20);
        Clock clock = Clock.fixed(Instant.parse("2026-12-10T00:00:00Z"), ZoneOffset.UTC);

        assertThatThrownBy(() -> new JwtService(shortSecretProps, clock))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 UTF-8 bytes");
    }

    @Test
    void issuesAndValidatesAccessTokenAndRejectsExpiredOrTamperedTokens() {
        AtomicReference<Instant> currentTime =
                new AtomicReference<>(Instant.parse("2026-12-10T00:00:00Z"));
        Clock mutableClock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return currentTime.get();
            }
        };

        JwtService jwtService = new JwtService(
                TestAppProperties.create("disclaimer", TEST_SECRET, 20), mutableClock);

        UserEntity user = UserEntity.create(
                "candidate@example.com",
                "$2a$12$R9h/cIPz0gi.URNNX3kh2OPST9/PgBkqquzi.Ss7KIUgO2t0jWMUW",
                "Asha Sharma",
                Role.USER,
                true,
                currentTime.get());
        ReflectionTestUtils.setField(user, "id", java.util.UUID.randomUUID());

        String token = jwtService.issueAccessToken(user);

        Optional<JwtService.ParsedAccessToken> parsed = jwtService.parseAndValidate(token);
        assertThat(parsed).isPresent();
        assertThat(parsed.get().userId()).isEqualTo(user.getId());
        assertThat(parsed.get().email()).isEqualTo("candidate@example.com");
        assertThat(parsed.get().role()).isEqualTo("USER");
        assertThat(parsed.get().emailVerified()).isTrue();
        assertThat(parsed.get().tokenVersion()).isZero();

        // Tampered token must fail validation
        String tampered = token.substring(0, token.length() - 2) + "xx";
        assertThat(jwtService.parseAndValidate(tampered)).isEmpty();

        // Advance clock past 15-minute TTL
        currentTime.set(Instant.parse("2026-12-10T00:16:00Z"));
        assertThat(jwtService.parseAndValidate(token)).isEmpty();
    }
}
