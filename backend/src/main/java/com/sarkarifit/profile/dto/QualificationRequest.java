package com.sarkarifit.profile.dto;

import com.sarkarifit.profile.entity.QualificationLevel;
import com.sarkarifit.profile.entity.QualificationStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Create/update payload for a candidate academic qualification.
 */
public record QualificationRequest(
        @NotNull(message = "Qualification level is required")
        QualificationLevel level,

        @NotBlank(message = "Degree or exam name is required")
        @Size(min = 2, max = 150)
        String degreeName,

        @Size(max = 150)
        String branchOrStream,

        @Size(max = 200)
        String boardOrUniversity,

        @NotNull(message = "Qualification status is required")
        QualificationStatus status,

        LocalDate completionDate,

        LocalDate expectedCompletionDate,

        @DecimalMin(value = "0.00")
        @DecimalMax(value = "100.00")
        BigDecimal percentageMarks,

        @DecimalMin(value = "0.00")
        @DecimalMax(value = "10.00")
        BigDecimal cgpa,

        Boolean finalYear
) {}
