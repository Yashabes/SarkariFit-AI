package com.sarkarifit.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Strongly typed application-level configuration properties bound from {@code app.*}.
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @NotBlank String serviceName,
        @NotBlank String version,
        @NotBlank String disclaimer,
        @NotBlank String publicBaseUrl,
        @Valid @NotNull Mail mail,
        Cors cors,
        @Valid @NotNull Security security
) {
    public record Mail(@NotBlank String from) {}

    public record Cors(List<String> allowedOrigins) {
        public Cors {
            allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
        }
    }

    public record Security(
            @Valid @NotNull Jwt jwt,
            @Valid @NotNull TokenTtl refreshToken,
            @Valid @NotNull TokenTtl verificationToken,
            @Valid @NotNull TokenTtl passwordResetToken,
            @Valid @NotNull Cookie cookie,
            @Valid @NotNull RateLimit rateLimit,
            @Valid @NotNull Bootstrap bootstrap
    ) {
        public record Jwt(
                @NotBlank String secret,
                @NotBlank String issuer,
                @NotNull Duration accessTokenTtl
        ) {}

        public record TokenTtl(@NotNull Duration ttl) {}

        public record Cookie(
                boolean secure,
                @NotBlank String sameSite
        ) {}

        public record RateLimit(@Valid @NotNull Auth auth) {
            public record Auth(
                    @Positive int maxRequests,
                    @NotNull Duration window
            ) {}
        }

        public record Bootstrap(@Valid @NotNull Admin admin) {
            public record Admin(
                    boolean enabled,
                    String email,
                    String password
            ) {}
        }
    }
}
