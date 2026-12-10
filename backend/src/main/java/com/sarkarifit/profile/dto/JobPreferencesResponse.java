package com.sarkarifit.profile.dto;

import com.sarkarifit.profile.entity.JobPreferenceEntity;
import com.sarkarifit.profile.entity.PreferredLanguage;
import com.sarkarifit.profile.entity.TechnicalFocus;
import java.time.Instant;
import java.util.Set;

/**
 * Candidate job preferences response DTO.
 */
public record JobPreferencesResponse(
        Set<String> preferredOrganizations,
        Set<String> preferredCategories,
        Set<String> preferredLocations,
        TechnicalFocus technicalFocus,
        PreferredLanguage preferredLanguage,
        boolean willingToRelocate,
        Instant updatedAt
) {
    public static JobPreferencesResponse from(JobPreferenceEntity entity) {
        return new JobPreferencesResponse(
                Set.copyOf(entity.getPreferredOrganizations()),
                Set.copyOf(entity.getPreferredCategories()),
                Set.copyOf(entity.getPreferredLocations()),
                entity.getTechnicalFocus(),
                entity.getPreferredLanguage(),
                entity.isWillingToRelocate(),
                entity.getUpdatedAt()
        );
    }
}
