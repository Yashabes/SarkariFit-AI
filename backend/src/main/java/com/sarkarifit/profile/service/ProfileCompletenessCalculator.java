package com.sarkarifit.profile.service;

import com.sarkarifit.profile.dto.ProfileCompletenessResponse;
import com.sarkarifit.profile.entity.CandidateProfileEntity;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Computes candidate profile completeness and identifies missing eligibility facts.
 */
@Component
public class ProfileCompletenessCalculator {

    private static final int TOTAL_CORE_FACTS = 6;

    public ProfileCompletenessResponse calculate(CandidateProfileEntity profile, long qualificationsCount) {
        List<String> missing = new ArrayList<>();
        int present = 0;

        if (profile.getDateOfBirth() != null) {
            present++;
        } else {
            missing.add("dateOfBirth");
        }

        if (profile.getCategory() != null) {
            present++;
        } else {
            missing.add("category");
        }

        if (profile.getNationality() != null && !profile.getNationality().isBlank()) {
            present++;
        } else {
            missing.add("nationality");
        }

        if (profile.getDomicileState() != null && !profile.getDomicileState().isBlank()) {
            present++;
        } else {
            missing.add("domicileState");
        }

        if (profile.getGender() != null) {
            present++;
        } else {
            missing.add("gender");
        }

        if (qualificationsCount > 0) {
            present++;
        } else {
            missing.add("qualifications");
        }

        int percentage = (present * 100) / TOTAL_CORE_FACTS;
        boolean readyForBasicMatching = profile.getDateOfBirth() != null
                && profile.getCategory() != null
                && profile.getNationality() != null
                && qualificationsCount > 0;

        return new ProfileCompletenessResponse(percentage, List.copyOf(missing), readyForBasicMatching);
    }
}
