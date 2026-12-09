package com.sarkarifit.auth.service;

import com.sarkarifit.auth.dto.AuthResponse;
import com.sarkarifit.auth.dto.LoginRequest;
import com.sarkarifit.auth.dto.MessageResponse;
import com.sarkarifit.auth.dto.RegisterRequest;
import com.sarkarifit.auth.entity.EmailVerificationTokenEntity;
import com.sarkarifit.auth.entity.PasswordResetTokenEntity;
import com.sarkarifit.auth.entity.RefreshTokenEntity;
import com.sarkarifit.auth.repository.EmailVerificationTokenRepository;
import com.sarkarifit.auth.repository.PasswordResetTokenRepository;
import com.sarkarifit.auth.repository.RefreshTokenRepository;
import com.sarkarifit.auth.security.JwtService;
import com.sarkarifit.auth.security.TokenHashService;
import com.sarkarifit.common.exception.ApiErrorCode;
import com.sarkarifit.common.exception.AuthenticationFailedException;
import com.sarkarifit.common.exception.BusinessValidationException;
import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.config.AppProperties;
import com.sarkarifit.user.dto.UserSummaryResponse;
import com.sarkarifit.user.entity.Role;
import com.sarkarifit.user.entity.UserEntity;
import com.sarkarifit.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Coordinates user registration, login, rotating refresh tokens, logout, email verification, and password resets.
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final String TOKEN_TYPE_BEARER = "Bearer";
    private static final String GENERIC_LOGIN_ERROR = "Invalid email or password.";
    private static final String GENERIC_SESSION_ERROR = "Refresh session is invalid or expired.";
    private static final String DUMMY_BCRYPT_HASH =
            "$2a$12$R9h/cIPz0gi.URNNX3kh2OPST9/PgBkqquzi.Ss7KIUgO2t0jWMUW";

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final EmailVerificationTokenRepository verificationTokenRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TokenHashService tokenHashService;
    private final AuthEmailService authEmailService;
    private final AppProperties appProperties;
    private final Clock clock;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            EmailVerificationTokenRepository verificationTokenRepository,
            PasswordResetTokenRepository passwordResetTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            TokenHashService tokenHashService,
            AuthEmailService authEmailService,
            AppProperties appProperties,
            Clock clock) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.verificationTokenRepository = verificationTokenRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.tokenHashService = tokenHashService;
        this.authEmailService = authEmailService;
        this.appProperties = appProperties;
        this.clock = clock;
    }

    @Transactional
    public AuthSessionResult register(RegisterRequest request) {
        String normalizedEmail = UserEntity.normalizeEmail(request.email());
        if (userRepository.existsByEmailNormalized(normalizedEmail)) {
            throw new ConflictException("An account with this email address already exists.");
        }

        Instant now = Instant.now(clock);
        String passwordHash = passwordEncoder.encode(request.password());
        UserEntity user = userRepository.save(UserEntity.create(
                request.email(),
                passwordHash,
                request.fullName(),
                Role.USER,
                false,
                now));

        String rawVerificationToken = issueVerificationToken(user, now);
        authEmailService.sendVerificationEmail(user.getEmail(), user.getFullName(), rawVerificationToken);

        log.info("Registered new user userId={}", user.getId());
        return issueSession(user, UUID.randomUUID(), now);
    }

    @Transactional
    public AuthSessionResult login(LoginRequest request) {
        String normalizedEmail = UserEntity.normalizeEmail(request.email());
        Optional<UserEntity> userOpt = userRepository.findByEmailNormalized(normalizedEmail);

        if (userOpt.isEmpty()) {
            // Perform dummy BCrypt check to equalize timing against unknown emails
            passwordEncoder.matches(request.password(), DUMMY_BCRYPT_HASH);
            throw new AuthenticationFailedException(GENERIC_LOGIN_ERROR);
        }

        UserEntity user = userOpt.get();
        if (!user.isEnabled() || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new AuthenticationFailedException(GENERIC_LOGIN_ERROR);
        }

        Instant now = Instant.now(clock);
        log.info("Authenticated user userId={}", user.getId());
        return issueSession(user, UUID.randomUUID(), now);
    }

    @Transactional(noRollbackFor = AuthenticationFailedException.class)
    public AuthSessionResult refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new AuthenticationFailedException(GENERIC_SESSION_ERROR);
        }

        String tokenHash = tokenHashService.sha256Hex(rawRefreshToken);
        RefreshTokenEntity existing = refreshTokenRepository.findByTokenHashWithUser(tokenHash)
                .orElseThrow(() -> new AuthenticationFailedException(GENERIC_SESSION_ERROR));

        Instant now = Instant.now(clock);
        UserEntity user = existing.getUser();

        if (existing.isRevoked()) {
            // Token reuse detected: revoke the entire family to contain compromise
            refreshTokenRepository.revokeActiveByFamilyId(existing.getFamilyId(), now);
            log.warn("Refresh token reuse detected for userId={} familyId={}", user.getId(), existing.getFamilyId());
            throw new AuthenticationFailedException(GENERIC_SESSION_ERROR);
        }

        if (existing.isExpired(now) || !user.isEnabled()) {
            existing.revoke(now, null);
            throw new AuthenticationFailedException(GENERIC_SESSION_ERROR);
        }

        String newRawRefreshToken = tokenHashService.generateRawToken();
        String newTokenHash = tokenHashService.sha256Hex(newRawRefreshToken);
        Instant refreshExpiry = now.plus(appProperties.security().refreshToken().ttl());

        RefreshTokenEntity replacement = refreshTokenRepository.save(
                RefreshTokenEntity.issue(user, existing.getFamilyId(), newTokenHash, refreshExpiry, now));
        existing.revoke(now, replacement.getId());

        String accessToken = jwtService.issueAccessToken(user);
        AuthResponse response = new AuthResponse(
                accessToken,
                TOKEN_TYPE_BEARER,
                jwtService.accessTokenTtlSeconds(),
                UserSummaryResponse.from(user));

        return new AuthSessionResult(response, newRawRefreshToken);
    }

    @Transactional
    public MessageResponse logout(String rawRefreshToken, UUID authenticatedUserId, boolean logoutAll) {
        Instant now = Instant.now(clock);

        if (logoutAll && authenticatedUserId != null) {
            refreshTokenRepository.revokeAllActiveByUserId(authenticatedUserId, now);
            userRepository.findById(authenticatedUserId).ifPresent(user -> user.incrementTokenVersion(now));
            log.info("Revoked all sessions for userId={}", authenticatedUserId);
        } else if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            String tokenHash = tokenHashService.sha256Hex(rawRefreshToken);
            refreshTokenRepository.findByTokenHashWithUser(tokenHash)
                    .ifPresent(token -> refreshTokenRepository.revokeActiveByFamilyId(token.getFamilyId(), now));
        }

        return new MessageResponse("Logged out successfully.", now);
    }

    @Transactional
    public MessageResponse verifyEmail(String rawToken) {
        String tokenHash = tokenHashService.sha256Hex(rawToken);
        EmailVerificationTokenEntity token = verificationTokenRepository.findByTokenHashWithUser(tokenHash)
                .orElseThrow(() -> new BusinessValidationException(
                        HttpStatus.BAD_REQUEST,
                        ApiErrorCode.VALIDATION_ERROR,
                        "Verification token is invalid or has expired."));

        Instant now = Instant.now(clock);
        if (token.isUsed() || token.isExpired(now)) {
            throw new BusinessValidationException(
                    HttpStatus.BAD_REQUEST,
                    ApiErrorCode.VALIDATION_ERROR,
                    "Verification token is invalid or has expired.");
        }

        token.markUsed(now);
        UserEntity user = token.getUser();
        user.markEmailVerified(now);
        verificationTokenRepository.invalidateAllUnusedByUserId(user.getId(), now);

        log.info("Verified email for userId={}", user.getId());
        return new MessageResponse("Email verified successfully.", now);
    }

    @Transactional
    public MessageResponse resendVerification(String rawEmail) {
        Instant now = Instant.now(clock);
        String normalizedEmail = UserEntity.normalizeEmail(rawEmail);

        userRepository.findByEmailNormalized(normalizedEmail)
                .filter(user -> user.isEnabled() && !user.isEmailVerified())
                .ifPresent(user -> {
                    verificationTokenRepository.invalidateAllUnusedByUserId(user.getId(), now);
                    String rawToken = issueVerificationToken(user, now);
                    authEmailService.sendVerificationEmail(user.getEmail(), user.getFullName(), rawToken);
                    log.info("Re-issued verification email for userId={}", user.getId());
                });

        return new MessageResponse(
                "If an unverified account exists for that email, a verification link has been sent.",
                now);
    }

    @Transactional
    public MessageResponse forgotPassword(String rawEmail) {
        Instant now = Instant.now(clock);
        String normalizedEmail = UserEntity.normalizeEmail(rawEmail);

        userRepository.findByEmailNormalized(normalizedEmail)
                .filter(UserEntity::isEnabled)
                .ifPresent(user -> {
                    passwordResetTokenRepository.invalidateAllUnusedByUserId(user.getId(), now);
                    String rawToken = tokenHashService.generateRawToken();
                    String tokenHash = tokenHashService.sha256Hex(rawToken);
                    Instant expiresAt = now.plus(appProperties.security().passwordResetToken().ttl());
                    passwordResetTokenRepository.save(
                            PasswordResetTokenEntity.issue(user, tokenHash, expiresAt, now));
                    authEmailService.sendPasswordResetEmail(user.getEmail(), user.getFullName(), rawToken);
                    log.info("Issued password reset email for userId={}", user.getId());
                });

        return new MessageResponse(
                "If an account exists for that email, a password reset link has been sent.",
                now);
    }

    @Transactional
    public MessageResponse resetPassword(String rawToken, String newPassword) {
        String tokenHash = tokenHashService.sha256Hex(rawToken);
        PasswordResetTokenEntity token = passwordResetTokenRepository.findByTokenHashWithUser(tokenHash)
                .orElseThrow(() -> new BusinessValidationException(
                        HttpStatus.BAD_REQUEST,
                        ApiErrorCode.VALIDATION_ERROR,
                        "Password reset token is invalid or has expired."));

        Instant now = Instant.now(clock);
        if (token.isUsed() || token.isExpired(now)) {
            throw new BusinessValidationException(
                    HttpStatus.BAD_REQUEST,
                    ApiErrorCode.VALIDATION_ERROR,
                    "Password reset token is invalid or has expired.");
        }

        token.markUsed(now);
        UserEntity user = token.getUser();
        user.updatePasswordHash(passwordEncoder.encode(newPassword), now);
        passwordResetTokenRepository.invalidateAllUnusedByUserId(user.getId(), now);
        refreshTokenRepository.revokeAllActiveByUserId(user.getId(), now);

        log.info("Completed password reset for userId={}", user.getId());
        return new MessageResponse("Password has been reset successfully.", now);
    }

    private String issueVerificationToken(UserEntity user, Instant now) {
        String rawToken = tokenHashService.generateRawToken();
        String tokenHash = tokenHashService.sha256Hex(rawToken);
        Instant expiresAt = now.plus(appProperties.security().verificationToken().ttl());
        verificationTokenRepository.save(
                EmailVerificationTokenEntity.issue(user, tokenHash, expiresAt, now));
        return rawToken;
    }

    private AuthSessionResult issueSession(UserEntity user, UUID familyId, Instant now) {
        String rawRefreshToken = tokenHashService.generateRawToken();
        String refreshTokenHash = tokenHashService.sha256Hex(rawRefreshToken);
        Instant refreshExpiry = now.plus(appProperties.security().refreshToken().ttl());

        refreshTokenRepository.save(
                RefreshTokenEntity.issue(user, familyId, refreshTokenHash, refreshExpiry, now));

        String accessToken = jwtService.issueAccessToken(user);
        AuthResponse response = new AuthResponse(
                accessToken,
                TOKEN_TYPE_BEARER,
                jwtService.accessTokenTtlSeconds(),
                UserSummaryResponse.from(user));

        return new AuthSessionResult(response, rawRefreshToken);
    }

    public record AuthSessionResult(AuthResponse response, String rawRefreshToken) {}
}
