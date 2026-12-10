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
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Candidate work/apprenticeship experience entry.
 */
@Entity
@Table(name = "candidate_experiences")
public class ExperienceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "organization_name", nullable = false, length = 200)
    private String organizationName;

    @Column(name = "role_title", nullable = false, length = 150)
    private String roleTitle;

    @Enumerated(EnumType.STRING)
    @Column(name = "employment_sector", nullable = false, length = 30)
    private EmploymentSector employmentSector;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "currently_working", nullable = false)
    private boolean currentlyWorking;

    @Column(name = "description", length = 1000)
    private String description;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ExperienceEntity() {
        // JPA requirement
    }

    public static ExperienceEntity create(
            UUID userId,
            String organizationName,
            String roleTitle,
            EmploymentSector employmentSector,
            LocalDate startDate,
            LocalDate endDate,
            boolean currentlyWorking,
            String description,
            Instant now) {

        ExperienceEntity entity = new ExperienceEntity();
        entity.userId = userId;
        entity.createdAt = now;
        entity.update(organizationName, roleTitle, employmentSector, startDate, endDate, currentlyWorking, description, now);
        return entity;
    }

    public void update(
            String organizationName,
            String roleTitle,
            EmploymentSector employmentSector,
            LocalDate startDate,
            LocalDate endDate,
            boolean currentlyWorking,
            String description,
            Instant now) {

        this.organizationName = organizationName.trim();
        this.roleTitle = roleTitle.trim();
        this.employmentSector = employmentSector;
        this.startDate = startDate;
        this.endDate = currentlyWorking ? null : endDate;
        this.currentlyWorking = currentlyWorking;
        this.description = description == null || description.trim().isEmpty() ? null : description.trim();
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getOrganizationName() {
        return organizationName;
    }

    public String getRoleTitle() {
        return roleTitle;
    }

    public EmploymentSector getEmploymentSector() {
        return employmentSector;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public boolean isCurrentlyWorking() {
        return currentlyWorking;
    }

    public String getDescription() {
        return description;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
