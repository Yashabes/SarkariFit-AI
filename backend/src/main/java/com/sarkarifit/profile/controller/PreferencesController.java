package com.sarkarifit.profile.controller;

import com.sarkarifit.common.security.AuthenticatedUser;
import com.sarkarifit.config.OpenApiConfig;
import com.sarkarifit.profile.dto.JobPreferencesRequest;
import com.sarkarifit.profile.dto.JobPreferencesResponse;
import com.sarkarifit.profile.dto.NotificationPreferencesRequest;
import com.sarkarifit.profile.dto.NotificationPreferencesResponse;
import com.sarkarifit.profile.service.PreferenceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for candidate job discovery and notification channel preferences.
 */
@RestController
@RequestMapping("/api/v1/preferences")
@Tag(name = "Preferences", description = "Candidate job and notification preferences")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class PreferencesController {

    private final PreferenceService preferenceService;

    public PreferencesController(PreferenceService preferenceService) {
        this.preferenceService = preferenceService;
    }

    @GetMapping("/jobs")
    @Operation(summary = "Get candidate job discovery preferences")
    public JobPreferencesResponse getJobPreferences(
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return preferenceService.getJobPreferences(currentUser.userId());
    }

    @PutMapping("/jobs")
    @Operation(summary = "Update candidate job discovery preferences")
    public JobPreferencesResponse updateJobPreferences(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody JobPreferencesRequest request) {
        return preferenceService.updateJobPreferences(currentUser.userId(), request);
    }

    @GetMapping("/notifications")
    @Operation(summary = "Get candidate notification preferences")
    public NotificationPreferencesResponse getNotificationPreferences(
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return preferenceService.getNotificationPreferences(currentUser.userId());
    }

    @PutMapping("/notifications")
    @Operation(summary = "Update candidate notification preferences")
    public NotificationPreferencesResponse updateNotificationPreferences(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody NotificationPreferencesRequest request) {
        return preferenceService.updateNotificationPreferences(currentUser.userId(), request);
    }
}
