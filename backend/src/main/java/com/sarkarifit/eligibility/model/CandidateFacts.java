package com.sarkarifit.eligibility.model;

import com.sarkarifit.profile.entity.EmploymentSector;
import com.sarkarifit.profile.entity.QualificationLevel;
import com.sarkarifit.profile.entity.QualificationStatus;
import com.sarkarifit.profile.entity.ReservationCategory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record CandidateFacts(
        Long profileVersion, LocalDate birthDate, ReservationCategory category,
        String nationality, String domicile, String gender, Boolean disabled, Integer disabilityPercentage,
        Boolean exServiceman, BigDecimal height, BigDecimal weight, BigDecimal chestUnexpanded,
        BigDecimal chestExpanded, List<Qualification> qualifications, List<Employment> experience) {

    public record Qualification(QualificationLevel level, String degree, String branch,
            QualificationStatus status, LocalDate completionDate, LocalDate expectedCompletionDate,
            Boolean finalYear) {}

    public record Employment(EmploymentSector sector, String role, LocalDate start, LocalDate end,
            boolean current) {}
}
