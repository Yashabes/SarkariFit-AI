package com.sarkarifit.ai.rag;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.rag")
public record RagSettings(
        @Min(128) @Max(512) int chunkTokens,
        @Min(0) @Max(64) int overlapTokens,
        @DecimalMin("0.0") @DecimalMax("1.0") double minimumSimilarity,
        @Min(1) @Max(60) int requestsPerMinute) {

    public static final String EMBEDDING_MODEL = "text-embedding-3-small";
    public static final int DIMENSIONS = 1536;
}
