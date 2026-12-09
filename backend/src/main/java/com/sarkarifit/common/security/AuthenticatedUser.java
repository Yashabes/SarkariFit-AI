package com.sarkarifit.common.security;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * Immutable authenticated principal placed in Spring SecurityContext after JWT validation.
 */
public record AuthenticatedUser(
        UUID userId,
        String email,
        String role,
        boolean emailVerified,
        long tokenVersion
) {
    public Collection<? extends GrantedAuthority> authorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
