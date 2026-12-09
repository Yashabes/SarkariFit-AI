package com.sarkarifit.auth.security;

import com.sarkarifit.config.AppProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

/**
 * Manages HttpOnly, SameSite authentication cookies for browser clients.
 */
@Service
public class CookieService {

    public static final String ACCESS_COOKIE_NAME = "sf_access_token";
    public static final String REFRESH_COOKIE_NAME = "sf_refresh_token";
    private static final String ACCESS_COOKIE_PATH = "/api/v1";
    private static final String REFRESH_COOKIE_PATH = "/api/v1/auth";

    private final AppProperties.Security securityProperties;

    public CookieService(AppProperties appProperties) {
        this.securityProperties = appProperties.security();
    }

    public void writeAuthCookies(
            HttpServletResponse response,
            String accessToken,
            String refreshToken) {

        ResponseCookie accessCookie = buildCookie(
                ACCESS_COOKIE_NAME,
                accessToken,
                ACCESS_COOKIE_PATH,
                securityProperties.jwt().accessTokenTtl());

        ResponseCookie refreshCookie = buildCookie(
                REFRESH_COOKIE_NAME,
                refreshToken,
                REFRESH_COOKIE_PATH,
                securityProperties.refreshToken().ttl());

        response.addHeader(HttpHeaders.SET_COOKIE, accessCookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
    }

    public void clearAuthCookies(HttpServletResponse response) {
        ResponseCookie clearAccess = buildCookie(ACCESS_COOKIE_NAME, "", ACCESS_COOKIE_PATH, Duration.ZERO);
        ResponseCookie clearRefresh = buildCookie(REFRESH_COOKIE_NAME, "", REFRESH_COOKIE_PATH, Duration.ZERO);

        response.addHeader(HttpHeaders.SET_COOKIE, clearAccess.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, clearRefresh.toString());
    }

    public Optional<String> extractCookieValue(HttpServletRequest request, String cookieName) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        for (Cookie cookie : cookies) {
            if (cookieName.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return Optional.of(cookie.getValue());
            }
        }
        return Optional.empty();
    }

    private ResponseCookie buildCookie(String name, String value, String path, Duration maxAge) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(securityProperties.cookie().secure())
                .sameSite(securityProperties.cookie().sameSite())
                .path(path)
                .maxAge(maxAge)
                .build();
    }
}
