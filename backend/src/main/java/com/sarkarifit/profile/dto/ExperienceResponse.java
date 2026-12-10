package com.sarkarifit.profile.dto;

import com.sarkarifit.profile.entity.EmploymentSector;
import com.sarkarifit.profile.entity.ExperienceEntity;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Candidate work experience response DTO.
 */
public record ExperienceResponse(
        UUID id,
        String organizationName,
        String roleTitle,
        EmploymentSector employmentSector,
        LocalDate startDate,
        LocalDate endDate,
        boolean currentlyWorking,
        String description,
        Instant updatedAt
) {
    public static ExperienceResponse from(ExperienceEntity entity) {
        return new ExperienceResponse(
                entity.getId(),
                entity.getOrganizationName(),
                entity.getRoleTitle(),
                entity.getEmploymentSector(),
                entity.getStartDate(),
                entity.getEndDate(),
                entity.isCurrentlyWorking(),
                entity.getDescription(),
                entity.getUpdatedAt()
        );
    }
}
