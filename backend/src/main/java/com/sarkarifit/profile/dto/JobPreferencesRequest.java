package com.sarkarifit.profile.dto;

import com.sarkarifit.profile.entity.PreferredLanguage;
import com.sarkarifit.profile.entity.TechnicalFocus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;

/**
 * Update payload for candidate job preferences.
 */
public record JobPreferencesRequest(
        @Size(max = 50, message = "Cannot specify more than 50 preferred organizations")
        Set<@NotBlank @Size(max = 80) String> preferredOrganizations,

        @Size(max = 50, message = "Cannot specify more than 50 preferred categories")
        Set<@NotBlank @Size(max = 80) String> preferredCategories,

        @Size(max = 50, message = "Cannot specify more than 50 preferred locations")
        Set<@NotBlank @Size(max = 100) String> preferredLocations,

        @NotNull(message = "Technical focus is required")
        TechnicalFocus technicalFocus,

        @NotNull(message = "Preferred language is required")
        PreferredLanguage preferredLanguage,

        boolean willingToRelocate
) {}
