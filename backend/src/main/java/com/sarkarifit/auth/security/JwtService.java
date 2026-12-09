package com.sarkarifit.auth.security;

import com.sarkarifit.config.AppProperties;
import com.sarkarifit.user.entity.UserEntity;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;

/**
 * Issues and verifies short-lived HMAC-SHA256 JWT access tokens.
 */
@Service
public class JwtService {

    private static final int MIN_SECRET_BYTES = 32;
    private static final String CLAIM_EMAIL = "email";
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_EMAIL_VERIFIED = "emailVerified";
    private static final String CLAIM_TOKEN_VERSION = "tv";
    private static final String CLAIM_TOKEN_TYPE = "typ";
    private static final String TOKEN_TYPE_ACCESS = "access";

    private final SecretKey signingKey;
    private final AppProperties.Security.Jwt jwtProperties;
    private final Clock clock;

    public JwtService(AppProperties appProperties, Clock clock) {
        this.jwtProperties = appProperties.security().jwt();
        this.clock = clock;

        byte[] keyBytes = jwtProperties.secret().getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT secret must be at least 32 UTF-8 bytes (256 bits) for HS256.");
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
    }

    public String issueAccessToken(UserEntity user) {
        Instant now = Instant.now(clock);
        Instant expiresAt = now.plus(jwtProperties.accessTokenTtl());

        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(jwtProperties.issuer())
                .subject(user.getId().toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .claim(CLAIM_EMAIL, user.getEmail())
                .claim(CLAIM_ROLE, user.getRole().name())
                .claim(CLAIM_EMAIL_VERIFIED, user.isEmailVerified())
                .claim(CLAIM_TOKEN_VERSION, user.getTokenVersion())
                .claim(CLAIM_TOKEN_TYPE, TOKEN_TYPE_ACCESS)
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    public Optional<ParsedAccessToken> parseAndValidate(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .requireIssuer(jwtProperties.issuer())
                    .clock(() -> Date.from(Instant.now(clock)))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String tokenType = claims.get(CLAIM_TOKEN_TYPE, String.class);
            if (!TOKEN_TYPE_ACCESS.equals(tokenType)) {
                return Optional.empty();
            }

            UUID userId = UUID.fromString(claims.getSubject());
            String email = claims.get(CLAIM_EMAIL, String.class);
            String role = claims.get(CLAIM_ROLE, String.class);
            Boolean emailVerified = claims.get(CLAIM_EMAIL_VERIFIED, Boolean.class);
            Number tokenVersionNumber = claims.get(CLAIM_TOKEN_VERSION, Number.class);
            if (email == null || role == null || emailVerified == null || tokenVersionNumber == null) {
                return Optional.empty();
            }

            return Optional.of(new ParsedAccessToken(
                    userId,
                    email,
                    role,
                    emailVerified,
                    tokenVersionNumber.longValue()));
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public long accessTokenTtlSeconds() {
        return jwtProperties.accessTokenTtl().toSeconds();
    }

    public record ParsedAccessToken(
            UUID userId,
            String email,
            String role,
            boolean emailVerified,
            long tokenVersion
    ) {}
}
