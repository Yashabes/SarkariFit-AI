package com.sarkarifit.auth;

import static org.assertj.core.api.Assertions.assertThat;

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
import com.sarkarifit.auth.repository.EmailVerificationTokenRepository;
import com.sarkarifit.auth.repository.PasswordResetTokenRepository;
import com.sarkarifit.auth.repository.RefreshTokenRepository;
import com.sarkarifit.auth.security.CookieService;
import com.sarkarifit.support.AbstractPostgresIntegrationTest;
import com.sarkarifit.user.dto.UserSummaryResponse;
import com.sarkarifit.user.entity.Role;
import com.sarkarifit.user.entity.UserEntity;
import com.sarkarifit.user.repository.UserRepository;
import jakarta.mail.BodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthSecurityIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final Pattern TOKEN_IN_URL = Pattern.compile("token=([A-Za-z0-9_-]+)");

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private EmailVerificationTokenRepository verificationTokenRepository;

    @Autowired
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private CapturingJavaMailSender mailSender;

    @BeforeEach
    void cleanDatabaseAndMailbox() {
        passwordResetTokenRepository.deleteAll();
        verificationTokenRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
        mailSender.clear();
    }

    @Test
    void registrationSendsVerificationEmailAndAllowsVerifyAndMeLookup() throws Exception {
        ResponseEntity<AuthResponse> registerRes = restTemplate.postForEntity(
                "/api/v1/auth/register",
                new RegisterRequest("Candidate.One@Example.com", "StrongPass#2026", "Priya Verma"),
                AuthResponse.class);

        assertThat(registerRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(registerRes.getBody()).isNotNull();
        assertThat(registerRes.getBody().accessToken()).isNotBlank();
        assertThat(registerRes.getBody().tokenType()).isEqualTo("Bearer");
        assertThat(registerRes.getBody().user().role()).isEqualTo(Role.USER);
        assertThat(registerRes.getBody().user().emailVerified()).isFalse();

        List<String> setCookies = registerRes.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertThat(setCookies).isNotNull();
        assertThat(setCookies).anyMatch(c -> c.startsWith(CookieService.ACCESS_COOKIE_NAME + "=")
                && c.contains("HttpOnly") && c.contains("SameSite=Lax"));
        assertThat(setCookies).anyMatch(c -> c.startsWith(CookieService.REFRESH_COOKIE_NAME + "=")
                && c.contains("HttpOnly") && c.contains("SameSite=Lax"));

        // Duplicate email (case-insensitive) rejected with 409 Conflict
        ResponseEntity<String> duplicateRes = restTemplate.postForEntity(
                "/api/v1/auth/register",
                new RegisterRequest("candidate.one@example.com", "StrongPass#2026", "Priya Duplicate"),
                String.class);
        assertThat(duplicateRes.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // Verification email captured cleanly with token link and disclaimer
        assertThat(mailSender.getSentMessages()).hasSize(1);
        MimeMessage mail = mailSender.getSentMessages().getFirst();
        assertThat(mail.getAllRecipients()[0].toString()).isEqualTo("Candidate.One@Example.com");
        assertThat(mail.getSubject()).contains("Verify your email");
        String bodyText = extractTextContent(mail);
        assertThat(bodyText).contains("independent advisory platform");
        String rawToken = extractTokenFromBody(bodyText);

        // Verify email succeeds once
        ResponseEntity<MessageResponse> verifyRes = restTemplate.postForEntity(
                "/api/v1/auth/verify-email",
                new VerifyEmailRequest(rawToken),
                MessageResponse.class);
        assertThat(verifyRes.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Reusing verification token fails
        ResponseEntity<String> replayVerify = restTemplate.postForEntity(
                "/api/v1/auth/verify-email",
                new VerifyEmailRequest(rawToken),
                String.class);
        assertThat(replayVerify.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // /api/v1/me reflects emailVerified=true using Bearer token
        HttpHeaders authHeaders = new HttpHeaders();
        authHeaders.setBearerAuth(registerRes.getBody().accessToken());
        ResponseEntity<UserSummaryResponse> meRes = restTemplate.exchange(
                "/api/v1/me",
                HttpMethod.GET,
                new HttpEntity<>(authHeaders),
                UserSummaryResponse.class);
        assertThat(meRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(meRes.getBody()).isNotNull();
        assertThat(meRes.getBody().emailVerified()).isTrue();
    }

    @Test
    void loginReturnsGenericErrorAndRefreshEnforcesCsrfAndReplayDetection() {
        restTemplate.postForEntity(
                "/api/v1/auth/register",
                new RegisterRequest("user@example.com", "CorrectPass#123", "Ravi Kumar"),
                AuthResponse.class);

        // Wrong password and unknown email produce identical 401 generic error
        ResponseEntity<Map<String, Object>> wrongPasswordRes = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(new LoginRequest("user@example.com", "WrongPass#123")),
                new ParameterizedTypeReference<>() {});
        ResponseEntity<Map<String, Object>> unknownEmailRes = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(new LoginRequest("nobody@example.com", "WrongPass#123")),
                new ParameterizedTypeReference<>() {});

        assertThat(wrongPasswordRes.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unknownEmailRes.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(wrongPasswordRes.getBody()).containsEntry("detail", "Invalid email or password.");
        assertThat(unknownEmailRes.getBody()).containsEntry("detail", "Invalid email or password.");

        // Valid login issues fresh cookies
        ResponseEntity<AuthResponse> loginRes = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("user@example.com", "CorrectPass#123"),
                AuthResponse.class);
        assertThat(loginRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        String refreshCookie1 = extractCookieValue(loginRes.getHeaders(), CookieService.REFRESH_COOKIE_NAME);
        assertThat(refreshCookie1).isNotBlank();

        // Cookie-based /refresh WITHOUT CSRF token must fail with 403 Forbidden
        HttpHeaders cookieOnlyHeaders = new HttpHeaders();
        cookieOnlyHeaders.add(HttpHeaders.COOKIE, CookieService.REFRESH_COOKIE_NAME + "=" + refreshCookie1);
        ResponseEntity<Map<String, Object>> missingCsrfRes = restTemplate.exchange(
                "/api/v1/auth/refresh",
                HttpMethod.POST,
                new HttpEntity<>(cookieOnlyHeaders),
                new ParameterizedTypeReference<>() {});
        assertThat(missingCsrfRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(missingCsrfRes.getBody()).containsEntry("errorCode", "FORBIDDEN");

        // Fetch CSRF token and rotate refresh token cleanly
        CsrfPair csrf = fetchCsrfToken();
        HttpHeaders refreshHeaders = new HttpHeaders();
        refreshHeaders.add(HttpHeaders.COOKIE,
                CookieService.REFRESH_COOKIE_NAME + "=" + refreshCookie1 + "; XSRF-TOKEN=" + csrf.token());
        refreshHeaders.add(csrf.headerName(), csrf.token());

        ResponseEntity<AuthResponse> refreshRes = restTemplate.exchange(
                "/api/v1/auth/refresh",
                HttpMethod.POST,
                new HttpEntity<>(refreshHeaders),
                AuthResponse.class);
        assertThat(refreshRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        String refreshCookie2 = extractCookieValue(refreshRes.getHeaders(), CookieService.REFRESH_COOKIE_NAME);
        assertThat(refreshCookie2).isNotBlank().isNotEqualTo(refreshCookie1);

        // Replay attack using old refreshCookie1 must return 401 AND revoke the entire family (including refreshCookie2)
        ResponseEntity<String> replayAttempt = restTemplate.exchange(
                "/api/v1/auth/refresh",
                HttpMethod.POST,
                new HttpEntity<>(refreshHeaders),
                String.class);
        assertThat(replayAttempt.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        HttpHeaders secondCookieHeaders = new HttpHeaders();
        secondCookieHeaders.add(HttpHeaders.COOKIE,
                CookieService.REFRESH_COOKIE_NAME + "=" + refreshCookie2 + "; XSRF-TOKEN=" + csrf.token());
        secondCookieHeaders.add(csrf.headerName(), csrf.token());
        ResponseEntity<String> compromisedFamilyAttempt = restTemplate.exchange(
                "/api/v1/auth/refresh",
                HttpMethod.POST,
                new HttpEntity<>(secondCookieHeaders),
                String.class);
        assertThat(compromisedFamilyAttempt.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void logoutAllRevokesRefreshAndExistingJwtAccessTokensImmediately() {
        ResponseEntity<AuthResponse> registerRes = restTemplate.postForEntity(
                "/api/v1/auth/register",
                new RegisterRequest("logout@example.com", "StrongPass#2026", "Neha Singh"),
                AuthResponse.class);
        String accessToken = registerRes.getBody().accessToken();
        String refreshCookie = extractCookieValue(registerRes.getHeaders(), CookieService.REFRESH_COOKIE_NAME);
        CsrfPair csrf = fetchCsrfToken();

        // Logout-all requires CSRF when auth cookies are present
        HttpHeaders logoutHeaders = new HttpHeaders();
        logoutHeaders.setContentType(MediaType.APPLICATION_JSON);
        logoutHeaders.add(HttpHeaders.COOKIE,
                CookieService.ACCESS_COOKIE_NAME + "=" + accessToken
                        + "; " + CookieService.REFRESH_COOKIE_NAME + "=" + refreshCookie
                        + "; XSRF-TOKEN=" + csrf.token());
        logoutHeaders.add(csrf.headerName(), csrf.token());

        ResponseEntity<MessageResponse> logoutRes = restTemplate.exchange(
                "/api/v1/auth/logout",
                HttpMethod.POST,
                new HttpEntity<>(new LogoutRequest(true), logoutHeaders),
                MessageResponse.class);
        assertThat(logoutRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(logoutRes.getHeaders().get(HttpHeaders.SET_COOKIE))
                .anyMatch(c -> c.startsWith(CookieService.REFRESH_COOKIE_NAME + "=") && c.contains("Max-Age=0"));

        // Previously valid JWT access token is immediately rejected because token_version incremented
        HttpHeaders bearerHeaders = new HttpHeaders();
        bearerHeaders.setBearerAuth(accessToken);
        ResponseEntity<String> meAfterLogout = restTemplate.exchange(
                "/api/v1/me",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders),
                String.class);
        assertThat(meAfterLogout.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void passwordResetUpdatesPasswordInvalidatesOldSessionsAndAvoidsEmailEnumeration() throws Exception {
        ResponseEntity<AuthResponse> registerRes = restTemplate.postForEntity(
                "/api/v1/auth/register",
                new RegisterRequest("reset@example.com", "InitialPass#123", "Amit Patel"),
                AuthResponse.class);
        String oldAccessToken = registerRes.getBody().accessToken();
        mailSender.clear();

        // Unknown email still returns generic 200 OK without sending mail
        ResponseEntity<MessageResponse> unknownForgot = restTemplate.postForEntity(
                "/api/v1/auth/forgot-password",
                new ForgotPasswordRequest("doesnotexist@example.com"),
                MessageResponse.class);
        assertThat(unknownForgot.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(mailSender.getSentMessages()).isEmpty();

        // Resend verification also returns 200 and sends email
        ResponseEntity<MessageResponse> resendRes = restTemplate.postForEntity(
                "/api/v1/auth/resend-verification",
                new ResendVerificationRequest("reset@example.com"),
                MessageResponse.class);
        assertThat(resendRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(mailSender.getSentMessages()).hasSize(1);
        mailSender.clear();

        // Forgot password sends reset token
        ResponseEntity<MessageResponse> forgotRes = restTemplate.postForEntity(
                "/api/v1/auth/forgot-password",
                new ForgotPasswordRequest("reset@example.com"),
                MessageResponse.class);
        assertThat(forgotRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(mailSender.getSentMessages()).hasSize(1);

        String resetBody = extractTextContent(mailSender.getSentMessages().getFirst());
        String resetToken = extractTokenFromBody(resetBody);

        ResponseEntity<MessageResponse> resetRes = restTemplate.postForEntity(
                "/api/v1/auth/reset-password",
                new ResetPasswordRequest(resetToken, "UpdatedPass#987"),
                MessageResponse.class);
        assertThat(resetRes.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Reset token cannot be reused
        ResponseEntity<String> reuseReset = restTemplate.postForEntity(
                "/api/v1/auth/reset-password",
                new ResetPasswordRequest(resetToken, "AnotherPass#987"),
                String.class);
        assertThat(reuseReset.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // Old access token is invalidated
        HttpHeaders oldBearer = new HttpHeaders();
        oldBearer.setBearerAuth(oldAccessToken);
        ResponseEntity<String> meWithOldToken = restTemplate.exchange(
                "/api/v1/me", HttpMethod.GET, new HttpEntity<>(oldBearer), String.class);
        assertThat(meWithOldToken.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // Old password rejected, new password accepted
        ResponseEntity<String> oldPasswordLogin = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("reset@example.com", "InitialPass#123"),
                String.class);
        assertThat(oldPasswordLogin.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<AuthResponse> newPasswordLogin = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("reset@example.com", "UpdatedPass#987"),
                AuthResponse.class);
        assertThat(newPasswordLogin.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void enforcesRbacBetweenAnonymousUserAndAdminWithoutExposingSecrets() {
        // Anonymous requests to protected user & admin routes return 401
        assertThat(restTemplate.getForEntity("/api/v1/me", String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(restTemplate.getForEntity("/api/v1/admin/users", String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        // Regular USER receives 403 Forbidden on admin route
        ResponseEntity<AuthResponse> userRes = restTemplate.postForEntity(
                "/api/v1/auth/register",
                new RegisterRequest("candidate@example.com", "CandidatePass#123", "Sita Rao"),
                AuthResponse.class);
        HttpHeaders userHeaders = new HttpHeaders();
        userHeaders.setBearerAuth(userRes.getBody().accessToken());

        ResponseEntity<Map<String, Object>> userAdminAttempt = restTemplate.exchange(
                "/api/v1/admin/users",
                HttpMethod.GET,
                new HttpEntity<>(userHeaders),
                new ParameterizedTypeReference<>() {});
        assertThat(userAdminAttempt.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(userAdminAttempt.getBody()).containsEntry("errorCode", "FORBIDDEN");

        // Create an ADMIN directly in test fixture and authenticate
        userRepository.save(UserEntity.create(
                "admin@example.com",
                passwordEncoder.encode("AdminSecretPass#123"),
                "System Admin",
                Role.ADMIN,
                true,
                Instant.now()));

        ResponseEntity<AuthResponse> adminLogin = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("admin@example.com", "AdminSecretPass#123"),
                AuthResponse.class);
        assertThat(adminLogin.getStatusCode()).isEqualTo(HttpStatus.OK);

        HttpHeaders adminHeaders = new HttpHeaders();
        adminHeaders.setBearerAuth(adminLogin.getBody().accessToken());
        ResponseEntity<String> adminUsersRes = restTemplate.exchange(
                "/api/v1/admin/users?page=0&size=10",
                HttpMethod.GET,
                new HttpEntity<>(adminHeaders),
                String.class);

        assertThat(adminUsersRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adminUsersRes.getBody()).contains("candidate@example.com");
        assertThat(adminUsersRes.getBody()).contains("admin@example.com");
        assertThat(adminUsersRes.getBody()).doesNotContain("passwordHash");
        assertThat(adminUsersRes.getBody()).doesNotContain("$2a$");
    }

    private CsrfPair fetchCsrfToken() {
        ResponseEntity<CsrfTokenResponse> res =
                restTemplate.getForEntity("/api/v1/auth/csrf", CsrfTokenResponse.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).isNotNull();
        String xsrfCookie = extractCookieValue(res.getHeaders(), "XSRF-TOKEN");
        assertThat(xsrfCookie).isNotBlank();
        return new CsrfPair(res.getBody().headerName(), xsrfCookie);
    }

    private String extractCookieValue(HttpHeaders headers, String name) {
        List<String> setCookies = headers.get(HttpHeaders.SET_COOKIE);
        if (setCookies == null) {
            return null;
        }
        String prefix = name + "=";
        for (String header : setCookies) {
            if (header.startsWith(prefix)) {
                int end = header.indexOf(';');
                return end > 0 ? header.substring(prefix.length(), end) : header.substring(prefix.length());
            }
        }
        return null;
    }

    private String extractTextContent(MimeMessage message) throws Exception {
        StringBuilder sb = new StringBuilder();
        appendPartText(message.getContent(), sb);
        return sb.toString();
    }

    private void appendPartText(Object content, StringBuilder sb) throws Exception {
        if (content instanceof String text) {
            sb.append(text).append('\n');
        } else if (content instanceof MimeMultipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                BodyPart part = multipart.getBodyPart(i);
                appendPartText(part.getContent(), sb);
            }
        }
    }

    private String extractTokenFromBody(String body) {
        Matcher matcher = TOKEN_IN_URL.matcher(body);
        assertThat(matcher.find()).as("Expected token query param in email body").isTrue();
        return matcher.group(1);
    }

    private record CsrfPair(String headerName, String token) {}
}
