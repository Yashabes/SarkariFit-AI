package com.sarkarifit.profile.dto;

import com.sarkarifit.profile.entity.AlertFrequency;
import com.sarkarifit.profile.entity.NotificationPreferenceEntity;
import java.time.Instant;

/**
 * Candidate notification preferences response DTO.
 */
public record NotificationPreferencesResponse(
        boolean inAppEnabled,
        boolean emailAlertsEnabled,
        boolean deadlineRemindersEnabled,
        boolean amendmentAlertsEnabled,
        AlertFrequency alertFrequency,
        Instant updatedAt
) {
    public static NotificationPreferencesResponse from(NotificationPreferenceEntity entity) {
        return new NotificationPreferencesResponse(
                entity.isInAppEnabled(),
                entity.isEmailAlertsEnabled(),
                entity.isDeadlineRemindersEnabled(),
                entity.isAmendmentAlertsEnabled(),
                entity.getAlertFrequency(),
                entity.getUpdatedAt()
        );
    }
}
