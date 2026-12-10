package com.sarkarifit.profile.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Candidate recruitment discovery and localization preferences.
 */
@Entity
@Table(name = "job_preferences")
public class JobPreferenceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, unique = true, updatable = false)
    private UUID userId;

    @ElementCollection
    @CollectionTable(name = "job_preference_organizations", joinColumns = @JoinColumn(name = "job_preference_id"))
    @Column(name = "organization_code", nullable = false, length = 80)
    private Set<String> preferredOrganizations = new LinkedHashSet<>();

    @ElementCollection
    @CollectionTable(name = "job_preference_categories", joinColumns = @JoinColumn(name = "job_preference_id"))
    @Column(name = "category_name", nullable = false, length = 80)
    private Set<String> preferredCategories = new LinkedHashSet<>();

    @ElementCollection
    @CollectionTable(name = "job_preference_locations", joinColumns = @JoinColumn(name = "job_preference_id"))
    @Column(name = "location_name", nullable = false, length = 100)
    private Set<String> preferredLocations = new LinkedHashSet<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "technical_focus", nullable = false, length = 30)
    private TechnicalFocus technicalFocus;

    @Enumerated(EnumType.STRING)
    @Column(name = "preferred_language", nullable = false, length = 10)
    private PreferredLanguage preferredLanguage;

    @Column(name = "willing_to_relocate", nullable = false)
    private boolean willingToRelocate;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected JobPreferenceEntity() {
        // JPA requirement
    }

    public static JobPreferenceEntity initializeForUser(UUID userId, Instant now) {
        JobPreferenceEntity entity = new JobPreferenceEntity();
        entity.userId = userId;
        entity.technicalFocus = TechnicalFocus.ANY;
        entity.preferredLanguage = PreferredLanguage.EN;
        entity.willingToRelocate = true;
        entity.createdAt = now;
        entity.updatedAt = now;
        return entity;
    }

    public void update(
            Set<String> organizations,
            Set<String> categories,
            Set<String> locations,
            TechnicalFocus technicalFocus,
            PreferredLanguage preferredLanguage,
            boolean willingToRelocate,
            Instant now) {

        this.preferredOrganizations.clear();
        if (organizations != null) {
            this.preferredOrganizations.addAll(organizations);
        }

        this.preferredCategories.clear();
        if (categories != null) {
            this.preferredCategories.addAll(categories);
        }

        this.preferredLocations.clear();
        if (locations != null) {
            this.preferredLocations.addAll(locations);
        }

        this.technicalFocus = technicalFocus;
        this.preferredLanguage = preferredLanguage;
        this.willingToRelocate = willingToRelocate;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public Set<String> getPreferredOrganizations() {
        return preferredOrganizations;
    }

    public Set<String> getPreferredCategories() {
        return preferredCategories;
    }

    public Set<String> getPreferredLocations() {
        return preferredLocations;
    }

    public TechnicalFocus getTechnicalFocus() {
        return technicalFocus;
    }

    public PreferredLanguage getPreferredLanguage() {
        return preferredLanguage;
    }

    public boolean isWillingToRelocate() {
        return willingToRelocate;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
