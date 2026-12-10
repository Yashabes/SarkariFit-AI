package com.sarkarifit.document.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record DocumentView(
        UUID id, String scope, String fileName, long sizeBytes, Instant createdAt,
        UUID recruitmentId, String officialUrl, LocalDate publicationDate) {}
