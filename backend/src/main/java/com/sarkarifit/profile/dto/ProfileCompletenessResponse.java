package com.sarkarifit.profile.dto;

import java.util.List;

/**
 * Reports candidate profile readiness and missing mandatory/recommended facts.
 */
public record ProfileCompletenessResponse(
        int percentage,
        List<String> missingFacts,
        boolean readyForBasicMatching
) {}
