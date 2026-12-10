package com.sarkarifit.ai.summary.service;

import com.sarkarifit.ai.summary.SummarySettings;
import com.sarkarifit.ai.summary.model.Summary.*;
import com.sarkarifit.ai.summary.provider.SummaryProvider;
import com.sarkarifit.ai.summary.repository.SummaryDocuments;
import com.sarkarifit.ai.summary.repository.SummaryDocuments.Source;
import com.sarkarifit.ai.summary.repository.SummaryRepository;
import com.sarkarifit.ai.summary.repository.SummaryRepository.Job;
import com.sarkarifit.ai.summary.repository.SummaryRepository.Plan;
import com.sarkarifit.common.exception.ApiErrorCode;
import com.sarkarifit.common.exception.BusinessValidationException;
import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.common.exception.SarkariFitException;
import com.sarkarifit.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SummaryService {

    private final SummaryRepository summaries;
    private final SummaryDocuments documents;
    private final UserRepository users;
    private final SummarySettings settings;
    private final SummaryPersonalization personalization;
    private final ObjectProvider<SummaryProvider> providers;

    public SummaryService(SummaryRepository summaries, SummaryDocuments documents, UserRepository users,
            SummarySettings settings, SummaryPersonalization personalization, ObjectProvider<SummaryProvider> providers) {
        this.summaries = summaries;
        this.documents = documents;
        this.users = users;
        this.settings = settings;
        this.personalization = personalization;
        this.providers = providers;
    }

    @Transactional
    public View request(UUID documentId, UUID caller, boolean admin, Request request) {
        Source current = documents.accessible(documentId, caller, admin, false);
        boolean comparing = request.mode() == Mode.AMENDMENT_COMPARISON;
        boolean personalized = request.mode() == Mode.PERSONALIZED;
        if (comparing != (request.earlierDocumentId() != null)) {
            throw new BusinessValidationException("Amendment comparison requires exactly one earlier document.");
        }
        if (personalized != (request.postId() != null) || personalized && (admin || !current.official())) {
            throw new BusinessValidationException("Personalized mode requires a published post and its current official PDF.");
        }
        Source earlier = comparing ? documents.accessible(request.earlierDocumentId(), caller, admin, true) : null;
        if (earlier != null && (current.id().equals(earlier.id())
                || current.official() != earlier.official()
                || !Objects.equals(current.recruitment(), earlier.recruitment())
                || earlier.createdAt().isAfter(current.createdAt())
                || earlier.createdAt().equals(current.createdAt()) && earlier.id().compareTo(current.id()) >= 0)) {
            throw new BusinessValidationException("Select an older PDF in the same private or official scope.");
        }
        if (!current.official() && !request.allowPrivateDocumentProcessing()) {
            throw new BusinessValidationException("Consent is required to send private document text to the summary provider.");
        }
        if (!current.processed() || earlier != null && !earlier.processed()) {
            throw new ConflictException("Wait for PDF text processing before requesting a summary.");
        }
        users.lockCandidateAccount(caller).orElseThrow(SummaryService::missing);
        var assessment = personalized ? personalization.assess(caller, current.id(), request.postId()) : null;
        UUID owner = current.official() && !personalized ? null : caller;
        UUID review = assessment == null ? null : assessment.reviewId();
        var outcome = assessment == null ? null : assessment.outcome();
        var profile = outcome == null ? null : outcome.profileVersion();
        var rule = outcome == null ? null : outcome.ruleVersion();
        var day = assessment == null ? null : assessment.date();
        UUID prior = earlier == null ? null : earlier.id();
        String key = key("v1", current.id(), current.checksum(), prior, earlier == null ? null : earlier.checksum(),
                request.mode(), request.language(), request.postId(), owner, review, profile, rule, day,
                settings.model(), settings.chunkTokens());
        var existing = summaries.cached(key);
        if (existing.isPresent()) {
            return existing.get().view();
        }
        if (providers.getIfAvailable() == null) {
            throw new SummaryApiFailure(HttpStatus.SERVICE_UNAVAILABLE, ApiErrorCode.SERVICE_UNAVAILABLE,
                    "Document summarization is disabled.");
        }
        if (!summaries.canEnqueue(caller)) {
            throw new SummaryApiFailure(HttpStatus.TOO_MANY_REQUESTS, ApiErrorCode.RATE_LIMIT_EXCEEDED,
                    "The account has reached its summary job quota.");
        }
        summaries.insert(new Plan(current.id(), prior, request.postId(), owner, request.mode(), request.language(),
                key, settings.model(), settings.chunkTokens(), profile, rule, review, day), caller);
        return summaries.cached(key).orElseThrow().view();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public View read(UUID document, UUID summary, UUID caller, boolean admin) {
        documents.accessible(document, caller, admin, false);
        Job job = summaries.read(document, summary, caller, admin).orElseThrow(SummaryService::missing);
        if (job.view().earlierDocumentId() != null) {
            documents.accessible(job.view().earlierDocumentId(), caller, admin, true);
        }
        if (job.view().mode() == Mode.PERSONALIZED) {
            assessCurrent(job);
        }
        return job.view();
    }

    SummaryPersonalization.Assessment assessCurrent(Job job) {
        var assessment = personalization.assess(job.owner(), job.view().documentId(), job.view().postId());
        if (!assessment.reviewId().equals(job.review()) || !assessment.outcome().ruleVersion().equals(job.rule())
                || !Objects.equals(assessment.outcome().profileVersion(), job.profile())
                || !assessment.date().equals(job.day())) {
            throw new ConflictException("The personalized inputs changed. Request a new summary.");
        }
        return assessment;
    }

    private static String key(Object... values) {
        try {
            byte[] bytes = Arrays.toString(values).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable.", ex);
        }
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("Document summary was not found.");
    }

    private static class SummaryApiFailure extends SarkariFitException {
        SummaryApiFailure(HttpStatus status, ApiErrorCode code, String message) {
            super(status, code, message);
        }
    }
}
