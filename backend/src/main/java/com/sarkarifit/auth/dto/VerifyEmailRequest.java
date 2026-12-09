package com.sarkarifit.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Email verification request carrying the raw verification token from the verification email.
 */
public record VerifyEmailRequest(
        @NotBlank(message = "Verification token is required")
        @Size(max = 256)
        String token
) {}
