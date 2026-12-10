package com.sarkarifit.ai.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ExtractionReview(
        @NotNull Decision decision,
        @NotBlank @Size(max = 1000) String reason,
        @Pattern(regexp = "[0-9a-f]{64}") String catalogFingerprint,
        @Valid NoticeFacts facts) {

    public enum Decision {
        APPROVE,
        REJECT
    }
}
