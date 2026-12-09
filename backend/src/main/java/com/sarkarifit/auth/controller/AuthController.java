package com.sarkarifit.auth.controller;

import com.sarkarifit.auth.dto.AuthResponse;
import com.sarkarifit.auth.dto.CsrfTokenResponse;
import com.sarkarifit.auth.dto.ForgotPasswordRequest;
import com.sarkarifit.auth.dto.LoginRequest;
import com.sarkarifit.auth.dto.LogoutRequest;
import com.sarkarifit.auth.dto.MessageResponse;
import com.sarkarifit.auth.dto.RegisterRequest;
import com.sarkarifit.auth.dto.ResendVerificationRequest;
import com.sarkarifit.auth.dto.ResetPasswordRequest;
import com.sarkarifit.auth.dto.VerifyEmailRequest;
import com.sarkarifit.auth.security.CookieService;
import com.sarkarifit.auth.service.AuthService;
import com.sarkarifit.common.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for registration, authentication, token refresh, logout, email verification, and password reset.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Registration, JWT login, refresh rotation, verification, and password reset")
public class AuthController {

    private final AuthService authService;
    private final CookieService cookieService;

    public AuthController(AuthService authService, CookieService cookieService) {
        this.authService = authService;
        this.cookieService = cookieService;
    }

    @GetMapping("/csrf")
    @Operation(summary = "Issue CSRF token cookie and header metadata for browser clients")
    public CsrfTokenResponse getCsrfToken(CsrfToken csrfToken) {
        return new CsrfTokenResponse(
                csrfToken.getHeaderName(),
                csrfToken.getParameterName(),
                csrfToken.getToken());
    }

    @PostMapping("/register")
    @Operation(summary = "Register a new candidate account and send verification email")
    public ResponseEntity<AuthResponse> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletResponse httpResponse) {
        AuthService.AuthSessionResult result = authService.register(request);
        cookieService.writeAuthCookies(
                httpResponse, result.response().accessToken(), result.rawRefreshToken());
        return ResponseEntity.status(HttpStatus.CREATED).body(result.response());
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate with email and password")
    public ResponseEntity<AuthResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletResponse httpResponse) {
        AuthService.AuthSessionResult result = authService.login(request);
        cookieService.writeAuthCookies(
                httpResponse, result.response().accessToken(), result.rawRefreshToken());
        return ResponseEntity.ok(result.response());
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate refresh token cookie and issue a fresh short-lived access token")
    public ResponseEntity<AuthResponse> refresh(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        String rawRefreshToken = cookieService
                .extractCookieValue(httpRequest, CookieService.REFRESH_COOKIE_NAME)
                .orElse(null);
        AuthService.AuthSessionResult result = authService.refresh(rawRefreshToken);
        cookieService.writeAuthCookies(
                httpResponse, result.response().accessToken(), result.rawRefreshToken());
        return ResponseEntity.ok(result.response());
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke refresh session and clear authentication cookies")
    public ResponseEntity<MessageResponse> logout(
            @RequestBody(required = false) LogoutRequest request,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        String rawRefreshToken = cookieService
                .extractCookieValue(httpRequest, CookieService.REFRESH_COOKIE_NAME)
                .orElse(null);
        UUID userId = currentUser == null ? null : currentUser.userId();
        boolean logoutAll = request != null && request.logoutAll();

        MessageResponse response = authService.logout(rawRefreshToken, userId, logoutAll);
        cookieService.clearAuthCookies(httpResponse);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/verify-email")
    @Operation(summary = "Verify user email address using an expiring verification token")
    public ResponseEntity<MessageResponse> verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        return ResponseEntity.ok(authService.verifyEmail(request.token()));
    }

    @PostMapping("/resend-verification")
    @Operation(summary = "Request a new email verification link")
    public ResponseEntity<MessageResponse> resendVerification(
            @Valid @RequestBody ResendVerificationRequest request) {
        return ResponseEntity.ok(authService.resendVerification(request.email()));
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Request a password reset email")
    public ResponseEntity<MessageResponse> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request) {
        return ResponseEntity.ok(authService.forgotPassword(request.email()));
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Reset account password using an expiring reset token")
    public ResponseEntity<MessageResponse> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request) {
        return ResponseEntity.ok(authService.resetPassword(request.token(), request.newPassword()));
    }
}
