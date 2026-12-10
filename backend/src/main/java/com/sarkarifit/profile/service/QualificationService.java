package com.sarkarifit.profile.service;

import com.sarkarifit.common.api.PageResponse;
import com.sarkarifit.common.exception.BusinessValidationException;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.profile.dto.QualificationRequest;
import com.sarkarifit.profile.dto.QualificationResponse;
import com.sarkarifit.profile.entity.QualificationEntity;
import com.sarkarifit.profile.entity.QualificationStatus;
import com.sarkarifit.profile.repository.QualificationRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.data.domain.Pageable;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CRUD service for candidate academic qualifications with strict ownership enforcement.
 */
@Service
public class QualificationService {

    private final QualificationRepository qualificationRepository;
    private final ProfileService profileService;
    private final Clock clock;

    public QualificationService(
            QualificationRepository qualificationRepository,
            ProfileService profileService,
            Clock clock) {
        this.qualificationRepository = qualificationRepository;
        this.profileService = profileService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<QualificationResponse> listForUser(UUID userId, Pageable pageable) {
        return PageResponse.from(qualificationRepository.findAllByUserIdOrderByCreatedAtDescIdAsc(userId, pageable)
                .map(QualificationResponse::from));
    }

    @Transactional(readOnly = true)
    public QualificationResponse getForUser(UUID userId, UUID qualificationId) {
        return QualificationResponse.from(findOwnedOrThrow(userId, qualificationId));
    }

    @Transactional
    public QualificationResponse create(UUID userId, QualificationRequest request) {
        validateQualification(request);
        profileService.lockCandidate(userId);
        Instant now = Instant.now(clock);

        QualificationEntity saved = qualificationRepository.save(QualificationEntity.create(
                userId,
                request.level(),
                request.degreeName(),
                request.branchOrStream(),
                request.boardOrUniversity(),
                request.status(),
                request.completionDate(),
                request.expectedCompletionDate(),
                request.percentageMarks(),
                request.cgpa(),
                request.finalYear(),
                now));

        profileService.bumpProfileVersion(userId, "QUALIFICATION_ADDED");
        return QualificationResponse.from(saved);
    }

    @Transactional
    public QualificationResponse update(UUID userId, UUID qualificationId, QualificationRequest request) {
        profileService.lockCandidate(userId);
        QualificationEntity entity = findOwnedOrThrow(userId, qualificationId);
        validateQualification(request);

        entity.update(
                request.level(),
                request.degreeName(),
                request.branchOrStream(),
                request.boardOrUniversity(),
                request.status(),
                request.completionDate(),
                request.expectedCompletionDate(),
                request.percentageMarks(),
                request.cgpa(),
                request.finalYear(),
                Instant.now(clock));

        QualificationEntity saved = qualificationRepository.save(entity);
        profileService.bumpProfileVersion(userId, "QUALIFICATION_UPDATED");
        return QualificationResponse.from(saved);
    }

    @Transactional
    public void delete(UUID userId, UUID qualificationId) {
        profileService.lockCandidate(userId);
        QualificationEntity entity = findOwnedOrThrow(userId, qualificationId);
        qualificationRepository.delete(entity);
        profileService.bumpProfileVersion(userId, "QUALIFICATION_DELETED");
    }

    private QualificationEntity findOwnedOrThrow(UUID userId, UUID qualificationId) {
        QualificationEntity entity = qualificationRepository.findById(qualificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Qualification record was not found."));
        if (!entity.getUserId().equals(userId)) {
            throw new AccessDeniedException("You do not have permission to access this qualification.");
        }
        return entity;
    }

    private void validateQualification(QualificationRequest request) {
        LocalDate today = LocalDate.now(clock);
        if (request.status() == QualificationStatus.COMPLETED) {
            if (request.finalYear() != null) {
                throw new BusinessValidationException("Final-year status applies only to pursuing qualifications.");
            }
            if (request.expectedCompletionDate() != null) {
                throw new BusinessValidationException(
                        "Expected completion date cannot be set for a COMPLETED qualification.");
            }
            if (request.completionDate() != null && request.completionDate().isAfter(today)) {
                throw new BusinessValidationException(
                        "Completion date cannot be in the future for a COMPLETED qualification.");
            }
        } else if (request.status() == QualificationStatus.PURSUING) {
            if (request.completionDate() != null) {
                throw new BusinessValidationException(
                        "Actual completion date cannot be set for a PURSUING qualification.");
            }
        }
    }
}
