package com.sarkarifit.profile.dto;

import com.sarkarifit.profile.entity.CandidateProfileEntity;
import com.sarkarifit.profile.entity.Gender;
import com.sarkarifit.profile.entity.ReservationCategory;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Candidate profile response including version and completeness details.
 */
public record ProfileResponse(
        UUID id,
        UUID userId,
        LocalDate dateOfBirth,
        Gender gender,
        ReservationCategory category,
        String nationality,
        String domicileState,
        boolean pwd,
        Integer pwdBenchmarkPercentage,
        boolean exServiceman,
        BigDecimal heightCm,
        BigDecimal weightKg,
        BigDecimal chestUnexpandedCm,
        BigDecimal chestExpandedCm,
        long profileVersion,
        long qualificationsCount,
        long experiencesCount,
        ProfileCompletenessResponse completeness,
        Instant updatedAt
) {
    public static ProfileResponse from(
            CandidateProfileEntity entity,
            long qualificationsCount,
            long experiencesCount,
            ProfileCompletenessResponse completeness) {

        return new ProfileResponse(
                entity.getId(),
                entity.getUserId(),
                entity.getDateOfBirth(),
                entity.getGender(),
                entity.getCategory(),
                entity.getNationality(),
                entity.getDomicileState(),
                entity.isPwd(),
                entity.getPwdBenchmarkPercentage(),
                entity.isExServiceman(),
                entity.getHeightCm(),
                entity.getWeightKg(),
                entity.getChestUnexpandedCm(),
                entity.getChestExpandedCm(),
                entity.getProfileVersion(),
                qualificationsCount,
                experiencesCount,
                completeness,
                entity.getUpdatedAt()
        );
    }
}
