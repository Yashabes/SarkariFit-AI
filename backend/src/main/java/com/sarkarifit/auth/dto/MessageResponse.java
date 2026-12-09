package com.sarkarifit.auth.dto;

import java.time.Instant;

/**
 * Generic confirmation message DTO used for non-enumerating auth operations.
 */
public record MessageResponse(
        String message,
        Instant timestamp
) {}
