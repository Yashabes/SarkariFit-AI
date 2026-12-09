package com.sarkarifit.auth.dto;

/**
 * Optional logout options; refresh token is read from the HttpOnly cookie.
 */
public record LogoutRequest(boolean logoutAll) {}
