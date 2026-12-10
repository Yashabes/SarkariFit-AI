package com.sarkarifit.profile.service;

import com.sarkarifit.common.exception.BusinessValidationException;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.user.repository.UserRepository;
import com.sarkarifit.profile.dto.ProfileCompletenessResponse;
import com.sarkarifit.profile.dto.ProfileResponse;
import com.sarkarifit.profile.dto.UpdateProfileRequest;
import com.sarkarifit.profile.entity.CandidateProfileEntity;
import com.sarkarifit.profile.event.CandidateProfileChangedEvent;
import com.sarkarifit.profile.repository.CandidateProfileRepository;
import com.sarkarifit.profile.repository.ExperienceRepository;
import com.sarkarifit.profile.repository.QualificationRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages candidate profile records, profile versioning, and change event publication.
 * Sensitive fields such as date of birth and category are never written to logs.
 */
@Service
public class ProfileService {

    private static final Logger log = LoggerFactory.getLogger(ProfileService.class);

    private final UserRepository userRepository;
    private final CandidateProfileRepository profileRepository;
    private final QualificationRepository qualificationRepository;
    private final ExperienceRepository experienceRepository;
    private final ProfileCompletenessCalculator completenessCalculator;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public ProfileService(
            UserRepository userRepository,
            CandidateProfileRepository profileRepository,
            QualificationRepository qualificationRepository,
            ExperienceRepository experienceRepository,
            ProfileCompletenessCalculator completenessCalculator,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.qualificationRepository = qualificationRepository;
        this.experienceRepository = experienceRepository;
        this.completenessCalculator = completenessCalculator;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    public ProfileResponse getProfile(UUID userId) {
        lockCandidate(userId);
        CandidateProfileEntity profile = getOrCreateProfile(userId);
        return buildResponse(profile);
    }

    @Transactional
    public ProfileResponse updateProfile(UUID userId, UpdateProfileRequest request) {
        lockCandidate(userId);
        CandidateProfileEntity profile = getOrCreateProfile(userId);
        Instant now = Instant.now(clock);

        validateProfileUpdate(profile, request, LocalDate.now(clock));

        profile.applyUpdate(
                request.dateOfBirth(),
                request.gender(),
                request.category(),
                request.nationality(),
                request.domicileState(),
                request.pwd(),
                request.pwdBenchmarkPercentage(),
                request.exServiceman(),
                request.heightCm(),
                request.weightKg(),
                request.chestUnexpandedCm(),
                request.chestExpandedCm(),
                now);

        CandidateProfileEntity saved = profileRepository.save(profile);
        eventPublisher.publishEvent(new CandidateProfileChangedEvent(
                userId, saved.getProfileVersion(), "PROFILE_UPDATED", now));
        log.info("Updated candidate profile userId={} profileVersion={}", userId, saved.getProfileVersion());

        return buildResponse(saved);
    }

    // Called inside the transaction holding the candidate account lock.
    void bumpProfileVersion(UUID userId, String changeType) {
        CandidateProfileEntity profile = getOrCreateProfile(userId);
        Instant now = Instant.now(clock);
        profile.bumpProfileVersion(now);
        CandidateProfileEntity saved = profileRepository.save(profile);
        eventPublisher.publishEvent(new CandidateProfileChangedEvent(
                userId, saved.getProfileVersion(), changeType, now));
        log.info("Bumped candidate profile version userId={} profileVersion={} reason={}",
                userId, saved.getProfileVersion(), changeType);
    }

    void lockCandidate(UUID userId) {
        userRepository.lockCandidateAccount(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate account was not found."));
    }

    private CandidateProfileEntity getOrCreateProfile(UUID userId) {
        return profileRepository.findByUserId(userId)
                .orElseGet(() -> profileRepository.save(
                        CandidateProfileEntity.initializeForUser(userId, Instant.now(clock))));
    }

    private void validateProfileUpdate(
            CandidateProfileEntity existing,
            UpdateProfileRequest request,
            LocalDate today) {

        if (request.dateOfBirth() != null && !request.dateOfBirth().isBefore(today)) {
            throw new BusinessValidationException("Date of birth must be in the past.");
        }

        if ((request.nationality() != null && request.nationality().strip().length() < 2)
                || (request.domicileState() != null && request.domicileState().strip().length() < 2)) {
            throw new BusinessValidationException("Nationality and domicile state must contain at least two characters.");
        }

        boolean effectivePwd = request.pwd() != null ? request.pwd() : existing.isPwd();
        if (!effectivePwd && request.pwdBenchmarkPercentage() != null) {
            throw new BusinessValidationException(
                    "PwD benchmark percentage can only be set when pwd is true.");
        }

        BigDecimal effectiveUnexpanded = request.chestUnexpandedCm() != null
                ? request.chestUnexpandedCm()
                : existing.getChestUnexpandedCm();
        BigDecimal effectiveExpanded = request.chestExpandedCm() != null
                ? request.chestExpandedCm()
                : existing.getChestExpandedCm();
        if (effectiveUnexpanded != null && effectiveExpanded != null
                && effectiveExpanded.compareTo(effectiveUnexpanded) < 0) {
            throw new BusinessValidationException(
                    "Expanded chest measurement must be greater than or equal to unexpanded chest.");
        }
    }

    private ProfileResponse buildResponse(CandidateProfileEntity profile) {
        long qualificationsCount = qualificationRepository.countByUserId(profile.getUserId());
        long experiencesCount = experienceRepository.countByUserId(profile.getUserId());
        ProfileCompletenessResponse completeness =
                completenessCalculator.calculate(profile, qualificationsCount);
        return ProfileResponse.from(profile, qualificationsCount, experiencesCount, completeness);
    }
}
