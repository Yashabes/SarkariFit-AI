package com.sarkarifit.profile.dto;

import com.sarkarifit.profile.entity.QualificationEntity;
import com.sarkarifit.profile.entity.QualificationLevel;
import com.sarkarifit.profile.entity.QualificationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Candidate academic qualification response DTO.
 */
public record QualificationResponse(
        UUID id,
        QualificationLevel level,
        String degreeName,
        String branchOrStream,
        String boardOrUniversity,
        QualificationStatus status,
        LocalDate completionDate,
        LocalDate expectedCompletionDate,
        BigDecimal percentageMarks,
        BigDecimal cgpa,
        Boolean finalYear,
        Instant updatedAt
) {
    public static QualificationResponse from(QualificationEntity entity) {
        return new QualificationResponse(
                entity.getId(),
                entity.getLevel(),
                entity.getDegreeName(),
                entity.getBranchOrStream(),
                entity.getBoardOrUniversity(),
                entity.getStatus(),
                entity.getCompletionDate(),
                entity.getExpectedCompletionDate(),
                entity.getPercentageMarks(),
                entity.getCgpa(),
                entity.getFinalYear(),
                entity.getUpdatedAt()
        );
    }
}
