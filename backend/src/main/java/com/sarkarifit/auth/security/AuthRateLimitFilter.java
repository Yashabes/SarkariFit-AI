package com.sarkarifit.auth.security;

import com.sarkarifit.common.exception.ApiErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Enforces rate limits on sensitive authentication endpoints to mitigate brute-force and abuse.
 */
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private static final Set<String> RATE_LIMITED_PATHS = Set.of(
            "/api/v1/auth/register",
            "/api/v1/auth/login",
            "/api/v1/auth/refresh",
            "/api/v1/auth/verify-email",
            "/api/v1/auth/resend-verification",
            "/api/v1/auth/forgot-password",
            "/api/v1/auth/reset-password"
    );

    private final RateLimitingService rateLimitingService;
    private final ProblemDetailResponseWriter responseWriter;

    public AuthRateLimitFilter(
            RateLimitingService rateLimitingService,
            ProblemDetailResponseWriter responseWriter) {
        this.rateLimitingService = rateLimitingService;
        this.responseWriter = responseWriter;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !HttpMethod.POST.matches(request.getMethod())
                || !RATE_LIMITED_PATHS.contains(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String clientIp = request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
        String key = clientIp + ":" + request.getRequestURI();

        RateLimitingService.RateLimitDecision decision = rateLimitingService.tryAcquire(key);
        if (!decision.allowed()) {
            response.setHeader("Retry-After", String.valueOf(decision.retryAfterSeconds()));
            responseWriter.write(
                    request,
                    response,
                    HttpStatus.TOO_MANY_REQUESTS,
                    ApiErrorCode.RATE_LIMIT_EXCEEDED,
                    "Too Many Requests",
                    "Too many authentication attempts. Please wait before retrying.");
            return;
        }

        filterChain.doFilter(request, response);
    }
}
