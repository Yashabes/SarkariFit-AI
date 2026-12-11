package com.sarkarifit.profile.dto;

import com.sarkarifit.profile.entity.AlertFrequency;
import jakarta.validation.constraints.NotNull;

/**
 * Update payload for candidate notification preferences.
 */
public record NotificationPreferencesRequest(
        boolean inAppEnabled,
        boolean emailAlertsEnabled,
        boolean deadlineRemindersEnabled,
        boolean amendmentAlertsEnabled,
        boolean conditionalMatchesEnabled,
        @NotNull(message = "Alert frequency is required")
        AlertFrequency alertFrequency
) {}
