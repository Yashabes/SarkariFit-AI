package com.sarkarifit.auth.security;

import com.sarkarifit.common.security.AuthenticatedUser;
import com.sarkarifit.user.entity.UserEntity;
import com.sarkarifit.user.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Validates short-lived JWT access tokens supplied via Bearer header or HttpOnly access cookie.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final CookieService cookieService;
    private final UserRepository userRepository;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            CookieService cookieService,
            UserRepository userRepository) {
        this.jwtService = jwtService;
        this.cookieService = cookieService;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            extractToken(request)
                    .flatMap(jwtService::parseAndValidate)
                    .flatMap(this::loadActivePrincipal)
                    .ifPresent(principal -> {
                        UsernamePasswordAuthenticationToken authentication =
                                new UsernamePasswordAuthenticationToken(
                                        principal, null, principal.authorities());
                        authentication.setDetails(
                                new WebAuthenticationDetailsSource().buildDetails(request));
                        SecurityContextHolder.getContext().setAuthentication(authentication);
                    });
        }

        filterChain.doFilter(request, response);
    }

    private Optional<String> extractToken(HttpServletRequest request) {
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith(BEARER_PREFIX)) {
            String candidate = authHeader.substring(BEARER_PREFIX.length()).trim();
            if (!candidate.isBlank()) {
                return Optional.of(candidate);
            }
        }
        return cookieService.extractCookieValue(request, CookieService.ACCESS_COOKIE_NAME);
    }

    private Optional<AuthenticatedUser> loadActivePrincipal(JwtService.ParsedAccessToken parsed) {
        Optional<UserEntity> userOpt = userRepository.findById(parsed.userId());
        if (userOpt.isEmpty()) {
            return Optional.empty();
        }
        UserEntity user = userOpt.get();
        if (!user.isEnabled() || user.getTokenVersion() != parsed.tokenVersion()) {
            return Optional.empty();
        }
        return Optional.of(new AuthenticatedUser(
                user.getId(),
                user.getEmail(),
                user.getRole().name(),
                user.isEmailVerified(),
                user.getTokenVersion()));
    }
}
