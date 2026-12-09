package com.sarkarifit.auth.dto;

/**
 * Exposes CSRF header/token metadata for cookie-authenticated SPA clients.
 */
public record CsrfTokenResponse(
        String headerName,
        String parameterName,
        String token
) {}
