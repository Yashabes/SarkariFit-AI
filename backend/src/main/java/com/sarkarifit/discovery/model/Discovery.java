package com.sarkarifit.discovery.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class Discovery {

    private Discovery() {}

    public enum Kind { NOTICE, AMENDMENT, CORRIGENDUM, CANCELLATION }
    public enum RunState { RUNNING, SUCCEEDED, UNCHANGED, FAILED }
    public enum NoticeState { QUEUED, PROCESSING, NEEDS_REVIEW, FAILED, IMPORTED, DISMISSED }

    public record Candidate(URI url, String identifier, String title, LocalDate date, Kind kind) {}
    public record SourceStatus(String code, boolean enabled, String availability, String listingUrl,
            Instant nextRunAt, Instant lastSuccessAt, Instant lastFailureAt, String failureCode, int consecutiveFailures) {}
    public record Run(UUID id, String sourceCode, RunState state, Instant startedAt, Instant completedAt,
            int foundCount, int downloadedCount, int stagedCount, String errorCode) {}
    public record Notice(UUID id, String sourceCode, String canonicalUrl, String officialIdentifier, String title,
            LocalDate noticeDate, Kind kind, String sha256, int sizeBytes, NoticeState state, Integer pageCount,
            Integer readablePages, String errorCode, UUID recruitmentId, UUID documentId, UUID extractionRunId,
            String extractionState, Instant discoveredAt, String remarks, UUID summaryId, String summaryError) {}
    public record ImportRequest(@NotNull UUID organizationId, @Size(max = 100) String noticeNumber,
            @Size(max = 250) String title) {}
}
