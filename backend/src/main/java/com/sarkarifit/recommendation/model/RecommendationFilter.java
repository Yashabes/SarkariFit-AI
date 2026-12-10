package com.sarkarifit.recommendation.model;

import com.sarkarifit.eligibility.model.EligibilityDecision.Status;
import com.sarkarifit.recruitment.entity.ApplicationStatus;

public record RecommendationFilter(String organization, String category, String location,
        ApplicationStatus applicationStatus, Status eligibilityStatus) {}
