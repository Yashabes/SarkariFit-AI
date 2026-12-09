package com.sarkarifit.user.dto;

import com.sarkarifit.user.entity.Role;
import com.sarkarifit.user.entity.UserEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/**
 * Public-safe user projection containing no password hashes or token secrets.
 */
@Schema(description = "Authenticated user account summary")
public record UserSummaryResponse(
        UUID id,
        String email,
        String fullName,
        Role role,
        boolean emailVerified,
        boolean enabled,
        Instant createdAt
) {
    public static UserSummaryResponse from(UserEntity entity) {
        return new UserSummaryResponse(
                entity.getId(),
                entity.getEmail(),
                entity.getFullName(),
                entity.getRole(),
                entity.isEmailVerified(),
                entity.isEnabled(),
                entity.getCreatedAt()
        );
    }
}
