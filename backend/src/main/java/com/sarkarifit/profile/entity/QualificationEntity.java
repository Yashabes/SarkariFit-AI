package com.sarkarifit.profile.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Candidate academic qualification record (10th, 12th, Diploma, UG, PG, Doctorate, Other).
 */
@Entity
@Table(name = "candidate_qualifications")
public class QualificationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "level", nullable = false, length = 30)
    private QualificationLevel level;

    @Column(name = "degree_name", nullable = false, length = 150)
    private String degreeName;

    @Column(name = "branch_or_stream", length = 150)
    private String branchOrStream;

    @Column(name = "board_or_university", length = 200)
    private String boardOrUniversity;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private QualificationStatus status;

    @Column(name = "completion_date")
    private LocalDate completionDate;

    @Column(name = "expected_completion_date")
    private LocalDate expectedCompletionDate;

    @Column(name = "percentage_marks", precision = 5, scale = 2)
    private BigDecimal percentageMarks;

    @Column(name = "cgpa", precision = 4, scale = 2)
    private BigDecimal cgpa;

    @Column(name = "final_year")
    private Boolean finalYear;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected QualificationEntity() {
        // JPA requirement
    }

    public static QualificationEntity create(
            UUID userId,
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
            Instant now) {

        QualificationEntity entity = new QualificationEntity();
        entity.userId = userId;
        entity.createdAt = now;
        entity.update(
                level,
                degreeName,
                branchOrStream,
                boardOrUniversity,
                status,
                completionDate,
                expectedCompletionDate,
                percentageMarks,
                cgpa,
                finalYear,
                now);
        return entity;
    }

    public void update(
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
            Instant now) {

        this.level = level;
        this.degreeName = degreeName.trim();
        this.branchOrStream = trimToNull(branchOrStream);
        this.boardOrUniversity = trimToNull(boardOrUniversity);
        this.status = status;
        this.completionDate = completionDate;
        this.expectedCompletionDate = expectedCompletionDate;
        this.percentageMarks = percentageMarks;
        this.cgpa = cgpa;
        this.finalYear = finalYear;
        this.updatedAt = now;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public QualificationLevel getLevel() {
        return level;
    }

    public String getDegreeName() {
        return degreeName;
    }

    public String getBranchOrStream() {
        return branchOrStream;
    }

    public String getBoardOrUniversity() {
        return boardOrUniversity;
    }

    public QualificationStatus getStatus() {
        return status;
    }

    public LocalDate getCompletionDate() {
        return completionDate;
    }

    public LocalDate getExpectedCompletionDate() {
        return expectedCompletionDate;
    }

    public BigDecimal getPercentageMarks() {
        return percentageMarks;
    }

    public BigDecimal getCgpa() {
        return cgpa;
    }

    public Boolean getFinalYear() {
        return finalYear;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
