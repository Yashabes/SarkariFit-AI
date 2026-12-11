package com.sarkarifit.support;

import com.sarkarifit.config.AppProperties;
import java.time.Duration;
import java.util.List;

/**
 * Factory for {@link AppProperties} in unit tests.
 */
public final class TestAppProperties {

    private TestAppProperties() {}

    public static AppProperties create(String disclaimer, String jwtSecret, int authRateLimitMax) {
        return new AppProperties(
                "sarkarifit-backend",
                "0.13.0",
                disclaimer,
                "http://localhost:8080",
                new AppProperties.Mail("no-reply@sarkarifit.local"),
                new AppProperties.Cors(List.of("http://localhost:5173")),
                new AppProperties.Security(
                        new AppProperties.Security.Jwt(jwtSecret, "sarkarifit-ai", Duration.ofMinutes(15)),
                        new AppProperties.Security.TokenTtl(Duration.ofDays(14)),
                        new AppProperties.Security.TokenTtl(Duration.ofHours(24)),
                        new AppProperties.Security.TokenTtl(Duration.ofHours(1)),
                        new AppProperties.Security.Cookie(false, "Lax"),
                        new AppProperties.Security.RateLimit(
                                new AppProperties.Security.RateLimit.Auth(authRateLimitMax, Duration.ofMinutes(1))),
                        new AppProperties.Security.Bootstrap(
                                new AppProperties.Security.Bootstrap.Admin(false, "", ""))));
    }
}
