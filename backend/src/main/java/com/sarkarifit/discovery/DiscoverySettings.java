package com.sarkarifit.discovery;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.discovery")
public record DiscoverySettings(boolean enabled, @Min(15) @Max(1440) int intervalMinutes,
        @Min(1) @Max(8) int maxPdfsPerRun, @Min(1024) @Max(10_485_760) int maxPdfBytes) {}
