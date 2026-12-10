package com.sarkarifit.eligibility.model;

import com.sarkarifit.recruitment.entity.ApplicationStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record EligibilityDecision(UUID postId, Status status, ApplicationStatus applicationStatus,
        Long profileVersion, String ruleVersion, Instant evaluatedAt, Check mandatory, List<Check> optional) {

    public enum Status { ELIGIBLE, CONDITIONALLY_ELIGIBLE, NOT_ELIGIBLE, NEEDS_VERIFICATION }
    public enum Outcome { PASS, CONDITIONAL, FAIL, UNKNOWN }

    public record Evidence(String officialUrl, UUID documentId, String section, Integer page, String quote) {}

    public record Check(String rule, Outcome outcome, String explanation, List<Evidence> evidence, List<Check> children) {}
}
