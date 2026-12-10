package com.sarkarifit.profile.dto;

import com.sarkarifit.profile.entity.EmploymentSector;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * Create/update payload for a candidate work experience record.
 */
public record ExperienceRequest(
        @NotBlank(message = "Organization name is required")
        @Size(min = 2, max = 200)
        String organizationName,

        @NotBlank(message = "Role title is required")
        @Size(min = 2, max = 150)
        String roleTitle,

        @NotNull(message = "Employment sector is required")
        EmploymentSector employmentSector,

        @NotNull(message = "Start date is required")
        LocalDate startDate,

        LocalDate endDate,

        boolean currentlyWorking,

        @Size(max = 1000)
        String description
) {}
