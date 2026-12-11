package com.sarkarifit.profile.service;

import com.sarkarifit.profile.dto.JobPreferencesRequest;
import com.sarkarifit.profile.dto.JobPreferencesResponse;
import com.sarkarifit.profile.dto.NotificationPreferencesRequest;
import com.sarkarifit.profile.dto.NotificationPreferencesResponse;
import com.sarkarifit.profile.entity.JobPreferenceEntity;
import com.sarkarifit.profile.entity.NotificationPreferenceEntity;
import com.sarkarifit.profile.repository.JobPreferenceRepository;
import com.sarkarifit.profile.repository.NotificationPreferenceRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages candidate job discovery preferences and notification channel consent preferences.
 */
@Service
public class PreferenceService {

    private final JobPreferenceRepository jobPreferenceRepository;
    private final NotificationPreferenceRepository notificationPreferenceRepository;
    private final ProfileService profileService;
    private final Clock clock;

    public PreferenceService(
            JobPreferenceRepository jobPreferenceRepository,
            NotificationPreferenceRepository notificationPreferenceRepository,
            ProfileService profileService,
            Clock clock) {
        this.jobPreferenceRepository = jobPreferenceRepository;
        this.notificationPreferenceRepository = notificationPreferenceRepository;
        this.profileService = profileService;
        this.clock = clock;
    }

    @Transactional
    public JobPreferencesResponse getJobPreferences(UUID userId) {
        profileService.lockCandidate(userId);
        JobPreferenceEntity entity = getOrCreateJobPreferences(userId);
        return JobPreferencesResponse.from(entity);
    }

    @Transactional
    public JobPreferencesResponse updateJobPreferences(UUID userId, JobPreferencesRequest request) {
        profileService.lockCandidate(userId);
        JobPreferenceEntity entity = getOrCreateJobPreferences(userId);
        entity.update(
                normalizeSet(request.preferredOrganizations()),
                normalizeSet(request.preferredCategories()),
                normalizeSet(request.preferredLocations()),
                request.technicalFocus(),
                request.preferredLanguage(),
                request.willingToRelocate(),
                Instant.now(clock));

        JobPreferenceEntity saved = jobPreferenceRepository.save(entity);
        profileService.bumpProfileVersion(userId, "JOB_PREFERENCES_UPDATED");
        return JobPreferencesResponse.from(saved);
    }

    @Transactional
    public NotificationPreferencesResponse getNotificationPreferences(UUID userId) {
        profileService.lockCandidate(userId);
        NotificationPreferenceEntity entity = getOrCreateNotificationPreferences(userId);
        return NotificationPreferencesResponse.from(entity);
    }

    @Transactional
    public NotificationPreferencesResponse updateNotificationPreferences(
            UUID userId, NotificationPreferencesRequest request) {
        profileService.lockCandidate(userId);
        NotificationPreferenceEntity entity = getOrCreateNotificationPreferences(userId);
        entity.update(
                request.inAppEnabled(),
                request.emailAlertsEnabled(),
                request.deadlineRemindersEnabled(),
                request.amendmentAlertsEnabled(),
                request.conditionalMatchesEnabled(),
                request.alertFrequency(),
                Instant.now(clock));

        return NotificationPreferencesResponse.from(notificationPreferenceRepository.save(entity));
    }

    private JobPreferenceEntity getOrCreateJobPreferences(UUID userId) {
        return jobPreferenceRepository.findByUserId(userId)
                .orElseGet(() -> jobPreferenceRepository.save(
                        JobPreferenceEntity.initializeForUser(userId, Instant.now(clock))));
    }

    private NotificationPreferenceEntity getOrCreateNotificationPreferences(UUID userId) {
        return notificationPreferenceRepository.findByUserId(userId)
                .orElseGet(() -> notificationPreferenceRepository.save(
                        NotificationPreferenceEntity.initializeForUser(userId, Instant.now(clock))));
    }

    private Set<String> normalizeSet(Set<String> values) {
        if (values == null || values.isEmpty()) {
            return Set.of();
        }
        return values.stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
