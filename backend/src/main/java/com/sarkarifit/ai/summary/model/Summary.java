package com.sarkarifit.ai.summary.model;

import com.sarkarifit.eligibility.model.EligibilityDecision;
import com.sarkarifit.recruitment.entity.ApplicationStatus;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class Summary {

    private Summary() {}

    public enum Mode { QUICK, SECTION_WISE, ELIGIBILITY, SYLLABUS, FEES_SALARY, DATES, PERSONALIZED, AMENDMENT_COMPARISON }
    public enum Language { EN, HI }
    public enum State { PENDING, PROCESSING, SUCCEEDED, FAILED }
    public enum Phase { QUEUED, MAPPING, REDUCING, COMPLETE, FAILED }
    public enum Kind { FACT, KEY_FACT, EXCEPTION, CONFLICT, UNKNOWN }
    public enum Side { CURRENT, EARLIER }
    public enum ChangeKind { CHANGED, UNCHANGED, EARLIER_ONLY, CURRENT_ONLY, UNCLEAR }
    public enum CoverageScope { DOCUMENT, APPROVED_POST_EVIDENCE }
    public enum EvidenceStatus { CITED_FINDINGS, NO_RELEVANT_EVIDENCE }

    public record Request(@NotNull Mode mode, @NotNull Language language, UUID earlierDocumentId,
            UUID postId, boolean allowPrivateDocumentProcessing) {}

    public record View(UUID id, UUID documentId, UUID earlierDocumentId, UUID postId, Mode mode, Language language,
            State state, Phase phase, int mappedChunks, int totalChunks, int attempts, String errorCode,
            Instant createdAt, Instant updatedAt, Result result) {}

    public record Result(EvidenceStatus evidenceStatus, CoverageScope coverageScope, List<Finding> highlights,
            List<Finding> keyFacts, List<Section> sections, List<Change> changes, List<Coverage> coverage,
            CandidateAssessment eligibility) {}

    public record Finding(Kind kind, String text, Citation citation) {}
    public record Section(String title, List<Finding> findings) {}
    public record Citation(UUID documentId, String documentTitle, int page, String section, String officialUrl, String quote) {}
    public record Change(ChangeKind kind, String text, List<Citation> citations) {}
    public record Coverage(UUID documentId, Side side, int totalPages, int processedPages, List<Integer> unreadablePages) {}
    public record CandidateAssessment(EligibilityDecision.Status status, ApplicationStatus applicationStatus,
            Long profileVersion, String ruleVersion, Instant evaluatedAt,
            EligibilityDecision.Check mandatory, List<EligibilityDecision.Check> optional) {}
}
