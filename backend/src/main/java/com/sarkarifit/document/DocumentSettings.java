package com.sarkarifit.document;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.documents")
public record DocumentSettings(
        @NotNull DataSize maxFileSize,
        @Min(1) int maxPages,
        @Min(1) int maxPerAccount,
        @Min(1) int uploadsPerMinute) {

    public DocumentSettings {
        if (maxFileSize != null && maxFileSize.toBytes() <= 0) {
            throw new IllegalArgumentException("Document max file size must be positive.");
        }
    }
}
