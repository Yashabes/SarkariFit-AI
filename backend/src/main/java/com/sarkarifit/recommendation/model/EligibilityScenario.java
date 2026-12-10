package com.sarkarifit.recommendation.model;

import com.sarkarifit.eligibility.model.EligibilityDecision;
import java.time.LocalDate;
import java.util.List;

public record EligibilityScenario(LocalDate asOf, EligibilityDecision current, EligibilityDecision projected,
        List<String> assumptions) {}
