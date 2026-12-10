package com.sarkarifit.eligibility.model;

import java.util.List;

public record EligibilityPolicy(EligibilityRule mandatory, List<EligibilityRule> optional) {}
