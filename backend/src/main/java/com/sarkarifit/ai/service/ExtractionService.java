package com.sarkarifit.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.sarkarifit.ai.dto.ExtractionReview;
import com.sarkarifit.ai.dto.ExtractionRun;
import com.sarkarifit.ai.dto.NoticeFacts;
import com.sarkarifit.ai.dto.NoticeFacts.Fact;
import com.sarkarifit.ai.provider.ExtractionProvider;
import com.sarkarifit.ai.repository.ExtractionRepository;
import com.sarkarifit.common.api.PageResponse;
import com.sarkarifit.common.exception.ApiErrorCode;
import com.sarkarifit.common.exception.BusinessValidationException;
import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.common.exception.SarkariFitException;
import com.sarkarifit.recruitment.repository.CatalogReviewRepository;
import com.sarkarifit.recruitment.repository.CatalogReviewRepository.Snapshot;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExtractionService {

    private final ExtractionRepository runs;
    private final CatalogReviewRepository catalog;
    private final ExtractionValidation validation;
    private final ObjectProvider<ExtractionProvider> providers;

    public ExtractionService(ExtractionRepository runs, CatalogReviewRepository catalog,
            ExtractionValidation validation, ObjectProvider<ExtractionProvider> providers) {
        this.runs = runs;
        this.catalog = catalog;
        this.validation = validation;
        this.providers = providers;
    }

    @Transactional
    public UUID request(UUID documentId, UUID admin) {
        var document = officialSource(documentId);
        if (!"SUCCEEDED".equals(document.state())) {
            throw new ConflictException("The official PDF must have completed text extraction before submitting it.");
        }
        ExtractionProvider provider = providers.getIfAvailable();
        if (provider == null) {
            throw new ExtractionUnavailable(HttpStatus.SERVICE_UNAVAILABLE, ApiErrorCode.SERVICE_UNAVAILABLE,
                    "Structured extraction is disabled.");
        }
        if (!runs.lockRequester(admin)) {
            throw new ResourceNotFoundException("Administrator was not found.");
        }
        if (runs.recentRequests(admin) >= 5) {
            throw new ExtractionUnavailable(HttpStatus.TOO_MANY_REQUESTS, ApiErrorCode.RATE_LIMIT_EXCEEDED,
                    "Too many extraction requests. Try again in a minute.");
        }
        catalog.lockRecruitment(document.recruitmentId());
        requireLatestDocument(documentId, document.recruitmentId());
        long length = runs.textLength(documentId);
        if (length == 0 || length > ExtractionWorker.MAX_SOURCE_CHARACTERS) {
            throw new BusinessValidationException("The official PDF has no usable text or exceeds the extraction input limit.");
        }

        UUID runId = UUID.randomUUID();
        if (!runs.enqueue(runId, documentId, admin, provider.name(), provider.model())) {
            throw new ConflictException("An extraction run is already active for this document.");
        }
        return runId;
    }

    @Transactional(readOnly = true)
    public ExtractionRun get(UUID id) {
        return runs.find(id).orElseThrow(() -> new ResourceNotFoundException("Extraction run was not found."));
    }

    @Transactional(readOnly = true)
    public PageResponse<ExtractionRun> list(UUID documentId, PageRequest page) {
        officialSource(documentId);
        return PageResponse.from(new PageImpl<>(runs.list(documentId, page.getPageSize(), page.getOffset()),
                page, runs.count(documentId)));
    }

    @Transactional(readOnly = true)
    public Snapshot currentCatalog(UUID runId) {
        return catalog.snapshot(get(runId).recruitmentId());
    }

    @Transactional
    public ExtractionRun review(UUID runId, UUID admin, ExtractionReview input) {
        ExtractionRun run = get(runId);
        catalog.lockRecruitment(run.recruitmentId());
        if (!"NEEDS_REVIEW".equals(run.state())) {
            throw new ConflictException("This extraction run is not awaiting review.");
        }
        if (input.reason().indexOf(0) >= 0) {
            throw new BusinessValidationException("Review reason contains an unsupported character.");
        }

        NoticeFacts facts = null;
        Snapshot snapshot = null;
        if (input.decision() == ExtractionReview.Decision.APPROVE) {
            requireLatestDocument(run.documentId(), run.recruitmentId());
            if (runs.latestRun(run.documentId()).filter(runId::equals).isEmpty()) {
                throw new ConflictException("Only the latest extraction run can be approved.");
            }
            snapshot = catalog.snapshot(run.recruitmentId());
            if (!snapshot.fingerprint().equals(input.catalogFingerprint())) {
                throw new ConflictException("The catalog draft changed or its fingerprint is missing. Refresh it before approving.");
            }
            facts = input.facts() == null ? run.proposedFacts() : input.facts();
            try {
                validation.validate(facts, runs.pages(run.documentId()));
            } catch (ExtractionValidation.InvalidFacts ex) {
                throw new BusinessValidationException(ex.getMessage());
            }
            if (facts.conflicts() != null && !facts.conflicts().isEmpty()) {
                throw new BusinessValidationException("Resolve the flagged source conflicts before approving.");
            }
            checkDraftFacts(facts, snapshot.catalog(), catalog.priorVerifiedCatalog(run.documentId()).orElse(null));
        } else if (input.facts() != null || input.catalogFingerprint() != null) {
            throw new BusinessValidationException("A rejection accepts a reason without facts or a catalog fingerprint.");
        }

        if (!runs.review(runId, admin, input.reason().strip(), facts, snapshot)) {
            throw new ConflictException("This extraction run has already been reviewed.");
        }
        return get(runId);
    }

    private ExtractionRepository.Source officialSource(UUID documentId) {
        return runs.source(documentId).orElseThrow(() -> new ResourceNotFoundException("Official document was not found."));
    }

    private void requireLatestDocument(UUID documentId, UUID recruitmentId) {
        if (catalog.latestOfficialDocument(recruitmentId).filter(documentId::equals).isEmpty()) {
            throw new ConflictException("Use the latest official PDF for this recruitment.");
        }
    }

    private static void checkDraftFacts(NoticeFacts facts, JsonNode snapshot, JsonNode previous) {
        var priorPosts = new java.util.HashMap<String, JsonNode>();
        if (previous != null) previous.path("posts").forEach(p -> priorPosts.put(p.path("id").asText(), p));
        checkAgreement(facts.noticeNumber(), snapshot.path("recruitment"), "notice_number",
                previous == null ? null : previous.path("recruitment"));
        var byName = facts.posts().stream().collect(Collectors.toMap(
                post -> ExtractionValidation.comparisonKey(post.name().value()), Function.identity()));
        for (JsonNode catalogPost : snapshot.path("posts")) {
            var proposed = byName.remove(ExtractionValidation.comparisonKey(catalogPost.path("title").asText()));
            var prior = priorPosts.get(catalogPost.path("id").asText());
            if (proposed == null && catalogPost.equals(prior)) continue;
            if (proposed == null) {
                throw postMismatch();
            }
            checkAgreement(proposed.vacancyCount(), catalogPost, "vacancy_count", prior);
            checkAgreement(proposed.opensOn(), catalogPost, "opens_on", prior);
            checkAgreement(proposed.closesOn(), catalogPost, "closes_on", prior);
            checkAgreement(proposed.applicationUrl(), catalogPost, "official_application_url", prior);
            JsonNode priorRules = prior == null ? null : prior.path("eligibility_rules");
            JsonNode rules = catalogPost.path("eligibility_rules");
            checkAgreement(proposed.minimumAge(), rules, "minimum_age", priorRules);
            checkAgreement(proposed.maximumAge(), rules, "maximum_age", priorRules);
            checkAgreement(proposed.ageCutoff(), rules, "age_cutoff_date", priorRules);
        }
        if (!byName.isEmpty()) {
            throw postMismatch();
        }
    }

    private static void checkAgreement(Fact<?> fact, JsonNode snapshot, String field, JsonNode prior) {
        if (!snapshot.hasNonNull(field) || (fact == null && prior != null && snapshot.path(field).equals(prior.path(field)))) {
            return;
        }
        if (fact == null) {
            throw new BusinessValidationException("Provide source evidence for the catalog field " + field + ".");
        }
        if (!fact.value().toString().equals(snapshot.path(field).asText())) {
            throw new BusinessValidationException("The reviewed facts disagree with the catalog field " + field + ".");
        }
    }

    private static BusinessValidationException postMismatch() {
        return new BusinessValidationException("Reviewed post names must match the catalog post titles.");
    }

    private static class ExtractionUnavailable extends SarkariFitException {
        ExtractionUnavailable(HttpStatus status, ApiErrorCode code, String message) {
            super(status, code, message);
        }
    }
}
