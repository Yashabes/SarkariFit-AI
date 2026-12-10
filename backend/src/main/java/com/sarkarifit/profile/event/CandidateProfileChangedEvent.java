package com.sarkarifit.profile.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Domain event published when eligibility-relevant candidate profile data changes.
 */
public record CandidateProfileChangedEvent(
        UUID userId,
        long profileVersion,
        String changeType,
        Instant occurredAt
) {}
