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
 * Candidate demographic, reservation, domicile, and optional physical attributes.
 * Unknown attributes remain null rather than invented defaults.
 */
@Entity
@Table(name = "candidate_profiles")
public class CandidateProfileEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, unique = true, updatable = false)
    private UUID userId;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Enumerated(EnumType.STRING)
    @Column(name = "gender", length = 30)
    private Gender gender;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", length = 30)
    private ReservationCategory category;

    @Column(name = "nationality", length = 80)
    private String nationality;

    @Column(name = "domicile_state", length = 100)
    private String domicileState;

    @Column(name = "pwd", nullable = false)
    private boolean pwd;

    @Column(name = "pwd_benchmark_percentage")
    private Integer pwdBenchmarkPercentage;

    @Column(name = "ex_serviceman", nullable = false)
    private boolean exServiceman;

    @Column(name = "height_cm", precision = 5, scale = 2)
    private BigDecimal heightCm;

    @Column(name = "weight_kg", precision = 5, scale = 2)
    private BigDecimal weightKg;

    @Column(name = "chest_unexpanded_cm", precision = 5, scale = 2)
    private BigDecimal chestUnexpandedCm;

    @Column(name = "chest_expanded_cm", precision = 5, scale = 2)
    private BigDecimal chestExpandedCm;

    @Column(name = "profile_version", nullable = false)
    private long profileVersion;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CandidateProfileEntity() {
        // JPA requirement
    }

    public static CandidateProfileEntity initializeForUser(UUID userId, Instant now) {
        CandidateProfileEntity entity = new CandidateProfileEntity();
        entity.userId = userId;
        entity.pwd = false;
        entity.exServiceman = false;
        entity.profileVersion = 1L;
        entity.createdAt = now;
        entity.updatedAt = now;
        return entity;
    }

    public void bumpProfileVersion(Instant now) {
        this.profileVersion += 1L;
        this.updatedAt = now;
    }

    public void applyUpdate(
            LocalDate dateOfBirth,
            Gender gender,
            ReservationCategory category,
            String nationality,
            String domicileState,
            Boolean pwd,
            Integer pwdBenchmarkPercentage,
            Boolean exServiceman,
            BigDecimal heightCm,
            BigDecimal weightKg,
            BigDecimal chestUnexpandedCm,
            BigDecimal chestExpandedCm,
            Instant now) {

        if (dateOfBirth != null) {
            this.dateOfBirth = dateOfBirth;
        }
        if (gender != null) {
            this.gender = gender;
        }
        if (category != null) {
            this.category = category;
        }
        if (nationality != null) {
            this.nationality = nationality.trim();
        }
        if (domicileState != null) {
            this.domicileState = domicileState.trim();
        }
        if (pwd != null) {
            this.pwd = pwd;
            if (!pwd) {
                this.pwdBenchmarkPercentage = null;
            }
        }
        if (pwdBenchmarkPercentage != null) {
            this.pwdBenchmarkPercentage = pwdBenchmarkPercentage;
        }
        if (exServiceman != null) {
            this.exServiceman = exServiceman;
        }
        if (heightCm != null) {
            this.heightCm = heightCm;
        }
        if (weightKg != null) {
            this.weightKg = weightKg;
        }
        if (chestUnexpandedCm != null) {
            this.chestUnexpandedCm = chestUnexpandedCm;
        }
        if (chestExpandedCm != null) {
            this.chestExpandedCm = chestExpandedCm;
        }
        bumpProfileVersion(now);
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public Gender getGender() {
        return gender;
    }

    public ReservationCategory getCategory() {
        return category;
    }

    public String getNationality() {
        return nationality;
    }

    public String getDomicileState() {
        return domicileState;
    }

    public boolean isPwd() {
        return pwd;
    }

    public Integer getPwdBenchmarkPercentage() {
        return pwdBenchmarkPercentage;
    }

    public boolean isExServiceman() {
        return exServiceman;
    }

    public BigDecimal getHeightCm() {
        return heightCm;
    }

    public BigDecimal getWeightKg() {
        return weightKg;
    }

    public BigDecimal getChestUnexpandedCm() {
        return chestUnexpandedCm;
    }

    public BigDecimal getChestExpandedCm() {
        return chestExpandedCm;
    }

    public long getProfileVersion() {
        return profileVersion;
    }

    public long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
