package com.sarkarifit.ai.summary;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.summaries")
public record SummarySettings(
        @NotBlank @Size(max = 150) String model,
        @Min(256) @Max(2048) int chunkTokens) {
}
