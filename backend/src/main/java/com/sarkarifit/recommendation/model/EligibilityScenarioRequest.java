package com.sarkarifit.recommendation.model;

import com.sarkarifit.profile.entity.QualificationLevel;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record EligibilityScenarioRequest(@NotNull UUID postId, @NotNull LocalDate asOf,
        boolean continueCurrentEmployment,
        @Size(max = 10) List<@NotNull @Valid ProjectedQualification> projectedQualifications) {

    public record ProjectedQualification(@NotNull QualificationLevel level,
            @NotBlank @Size(max = 150) String degree, @Size(max = 150) String branch,
            @NotNull LocalDate completionDate) {}
}
