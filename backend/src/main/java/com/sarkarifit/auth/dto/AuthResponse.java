package com.sarkarifit.auth.dto;

import com.sarkarifit.user.dto.UserSummaryResponse;

/**
 * Authentication response returning a short-lived access token and safe user profile summary.
 * Refresh tokens are issued strictly via HttpOnly cookies.
 */
public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresInSeconds,
        UserSummaryResponse user
) {}
