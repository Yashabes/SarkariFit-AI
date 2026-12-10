package com.sarkarifit.recruitment.entity;

import com.sarkarifit.profile.entity.QualificationLevel;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.LocalDate;

@Embeddable
public record EligibilityRules(
        @Column(name = "minimum_age", table = "eligibility_rules")
        Integer minimumAge,
        @Column(name = "maximum_age", table = "eligibility_rules")
        Integer maximumAge,
        @Column(name = "age_cutoff_date", table = "eligibility_rules")
        LocalDate ageCutoffDate,
        @Enumerated(EnumType.STRING)
        @Column(name = "qualification_level", table = "eligibility_rules", length = 30)
        QualificationLevel qualificationLevel,
        @Column(name = "qualification_details", table = "eligibility_rules", length = 1500)
        String qualificationDetails,
        @Column(name = "minimum_experience_months", table = "eligibility_rules")
        Integer minimumExperienceMonths,
        @Column(name = "nationality", table = "eligibility_rules", length = 80)
        String nationality,
        @Column(name = "domicile", table = "eligibility_rules", length = 100)
        String domicile,
        @Column(name = "additional_requirements", table = "eligibility_rules", length = 3000)
        String additionalRequirements,
        @Column(name = "official_reference", table = "eligibility_rules", length = 300)
        String officialReference) {}
