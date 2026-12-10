package com.sarkarifit.document.dto;

import java.time.Instant;
import java.util.UUID;

public record DocumentStatus(
        UUID documentId, String state, int attempts, Integer pageCount, String errorCode, Instant updatedAt) {}
