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
import java.util.UUID;

/**
 * Candidate alert channel and digest preferences. Optional email alerts default to opt-in false.
 */
@Entity
@Table(name = "notification_preferences")
public class NotificationPreferenceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, unique = true, updatable = false)
    private UUID userId;

    @Column(name = "in_app_enabled", nullable = false)
    private boolean inAppEnabled;

    @Column(name = "email_alerts_enabled", nullable = false)
    private boolean emailAlertsEnabled;

    @Column(name = "deadline_reminders_enabled", nullable = false)
    private boolean deadlineRemindersEnabled;

    @Column(name = "amendment_alerts_enabled", nullable = false)
    private boolean amendmentAlertsEnabled;

    @Column(name = "conditional_matches_enabled", nullable = false)
    private boolean conditionalMatchesEnabled;

    @Enumerated(EnumType.STRING)
    @Column(name = "alert_frequency", nullable = false, length = 30)
    private AlertFrequency alertFrequency;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected NotificationPreferenceEntity() {
        // JPA requirement
    }

    public static NotificationPreferenceEntity initializeForUser(UUID userId, Instant now) {
        NotificationPreferenceEntity entity = new NotificationPreferenceEntity();
        entity.userId = userId;
        entity.inAppEnabled = true;
        entity.emailAlertsEnabled = false;
        entity.deadlineRemindersEnabled = true;
        entity.amendmentAlertsEnabled = true;
        entity.alertFrequency = AlertFrequency.IMMEDIATE;
        entity.createdAt = now;
        entity.updatedAt = now;
        return entity;
    }

    public void update(
            boolean inAppEnabled,
            boolean emailAlertsEnabled,
            boolean deadlineRemindersEnabled,
            boolean amendmentAlertsEnabled,
            boolean conditionalMatchesEnabled,
            AlertFrequency alertFrequency,
            Instant now) {

        this.inAppEnabled = inAppEnabled;
        this.emailAlertsEnabled = emailAlertsEnabled;
        this.deadlineRemindersEnabled = deadlineRemindersEnabled;
        this.amendmentAlertsEnabled = amendmentAlertsEnabled;
        this.conditionalMatchesEnabled = conditionalMatchesEnabled;
        this.alertFrequency = alertFrequency;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public boolean isInAppEnabled() {
        return inAppEnabled;
    }

    public boolean isEmailAlertsEnabled() {
        return emailAlertsEnabled;
    }

    public boolean isDeadlineRemindersEnabled() {
        return deadlineRemindersEnabled;
    }

    public boolean isAmendmentAlertsEnabled() {
        return amendmentAlertsEnabled;
    }

    public boolean isConditionalMatchesEnabled() {
        return conditionalMatchesEnabled;
    }

    public AlertFrequency getAlertFrequency() {
        return alertFrequency;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
