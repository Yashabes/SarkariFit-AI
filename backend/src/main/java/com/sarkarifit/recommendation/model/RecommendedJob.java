package com.sarkarifit.recommendation.model;

import com.sarkarifit.eligibility.model.EligibilityDecision;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record RecommendedJob(UUID postId, String title, String organization, String category, String location,
        LocalDate opensOn, LocalDate closesOn, String officialNoticeUrl, String officialApplicationUrl,
        int preferenceScore, List<String> matchedPreferences, EligibilityDecision eligibility) {}
