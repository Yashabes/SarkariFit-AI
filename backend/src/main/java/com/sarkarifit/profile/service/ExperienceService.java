package com.sarkarifit.profile.service;

import com.sarkarifit.common.api.PageResponse;
import com.sarkarifit.common.exception.BusinessValidationException;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.profile.dto.ExperienceRequest;
import com.sarkarifit.profile.dto.ExperienceResponse;
import com.sarkarifit.profile.entity.ExperienceEntity;
import com.sarkarifit.profile.repository.ExperienceRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.data.domain.Pageable;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CRUD service for candidate work experiences with strict ownership enforcement.
 */
@Service
public class ExperienceService {

    private final ExperienceRepository experienceRepository;
    private final ProfileService profileService;
    private final Clock clock;

    public ExperienceService(
            ExperienceRepository experienceRepository,
            ProfileService profileService,
            Clock clock) {
        this.experienceRepository = experienceRepository;
        this.profileService = profileService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<ExperienceResponse> listForUser(UUID userId, Pageable pageable) {
        return PageResponse.from(experienceRepository.findAllByUserIdOrderByStartDateDescIdAsc(userId, pageable)
                .map(ExperienceResponse::from));
    }

    @Transactional(readOnly = true)
    public ExperienceResponse getForUser(UUID userId, UUID experienceId) {
        return ExperienceResponse.from(findOwnedOrThrow(userId, experienceId));
    }

    @Transactional
    public ExperienceResponse create(UUID userId, ExperienceRequest request) {
        validateExperience(request);
        profileService.lockCandidate(userId);
        Instant now = Instant.now(clock);

        ExperienceEntity saved = experienceRepository.save(ExperienceEntity.create(
                userId,
                request.organizationName(),
                request.roleTitle(),
                request.employmentSector(),
                request.startDate(),
                request.endDate(),
                request.currentlyWorking(),
                request.description(),
                now));

        profileService.bumpProfileVersion(userId, "EXPERIENCE_ADDED");
        return ExperienceResponse.from(saved);
    }

    @Transactional
    public ExperienceResponse update(UUID userId, UUID experienceId, ExperienceRequest request) {
        profileService.lockCandidate(userId);
        ExperienceEntity entity = findOwnedOrThrow(userId, experienceId);
        validateExperience(request);

        entity.update(
                request.organizationName(),
                request.roleTitle(),
                request.employmentSector(),
                request.startDate(),
                request.endDate(),
                request.currentlyWorking(),
                request.description(),
                Instant.now(clock));

        ExperienceEntity saved = experienceRepository.save(entity);
        profileService.bumpProfileVersion(userId, "EXPERIENCE_UPDATED");
        return ExperienceResponse.from(saved);
    }

    @Transactional
    public void delete(UUID userId, UUID experienceId) {
        profileService.lockCandidate(userId);
        ExperienceEntity entity = findOwnedOrThrow(userId, experienceId);
        experienceRepository.delete(entity);
        profileService.bumpProfileVersion(userId, "EXPERIENCE_DELETED");
    }

    private ExperienceEntity findOwnedOrThrow(UUID userId, UUID experienceId) {
        ExperienceEntity entity = experienceRepository.findById(experienceId)
                .orElseThrow(() -> new ResourceNotFoundException("Experience record was not found."));
        if (!entity.getUserId().equals(userId)) {
            throw new AccessDeniedException("You do not have permission to access this experience.");
        }
        return entity;
    }

    private void validateExperience(ExperienceRequest request) {
        LocalDate today = LocalDate.now(clock);
        if (request.startDate().isAfter(today)) {
            throw new BusinessValidationException("Experience start date cannot be in the future.");
        }
        if (request.currentlyWorking()) {
            if (request.endDate() != null) {
                throw new BusinessValidationException(
                        "End date must be omitted when currentlyWorking is true.");
            }
        } else {
            if (request.endDate() == null) {
                throw new BusinessValidationException(
                        "End date is required when currentlyWorking is false.");
            }
            if (request.endDate().isAfter(today)) {
                throw new BusinessValidationException("Experience end date cannot be in the future.");
            }
            if (request.endDate().isBefore(request.startDate())) {
                throw new BusinessValidationException("Experience end date cannot precede start date.");
            }
        }
    }
}
