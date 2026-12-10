package com.sarkarifit.ai.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

public record ExtractionRun(
        UUID id, UUID documentId, UUID recruitmentId, String officialUrl, String state,
        String provider, String model, UUID requestedBy, Instant createdAt, Instant updatedAt,
        String errorCode, NoticeFacts proposedFacts, NoticeFacts reviewedFacts,
        UUID reviewedBy, Instant reviewedAt, String reviewReason,
        String approvedFingerprint, JsonNode approvedCatalog) {}
