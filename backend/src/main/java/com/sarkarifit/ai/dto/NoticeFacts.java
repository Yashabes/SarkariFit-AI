package com.sarkarifit.ai.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public record NoticeFacts(
        @Valid Fact<String> organization,
        @Valid Fact<String> noticeNumber,
        @NotEmpty @Size(max = 100) List<@NotNull @Valid PostFacts> posts,
        @Size(max = 50) List<@NotNull @Valid Conflict> conflicts) {

    public record PostFacts(
            @NotNull @Valid Fact<String> name,
            @Valid Fact<Integer> vacancyCount,
            @Valid Fact<String> qualifications,
            @Valid Fact<String> branch,
            @Valid Fact<Integer> minimumAge,
            @Valid Fact<Integer> maximumAge,
            @Valid Fact<LocalDate> ageCutoff,
            @Valid Fact<String> ageRelaxations,
            @Valid Fact<String> domicile,
            @Valid Fact<String> nationality,
            @Valid Fact<String> experience,
            @Valid Fact<String> physicalCriteria,
            @Valid Fact<String> fees,
            @Valid Fact<String> salary,
            @Valid Fact<LocalDate> opensOn,
            @Valid Fact<LocalDate> closesOn,
            @Valid Fact<String> selectionStages,
            @Valid Fact<String> syllabus,
            @Valid Fact<String> applicationUrl,
            @Valid Fact<String> additionalConditions) {}

    public record Fact<T>(@NotNull T value, @NotNull @Valid Evidence evidence) {}

    public record Evidence(@Positive int page, @NotBlank @Size(max = 1000) String quote) {}

    public record Conflict(@NotBlank @Size(max = 250) String description,
            @NotNull @Valid Evidence first, @NotNull @Valid Evidence second) {}
}
