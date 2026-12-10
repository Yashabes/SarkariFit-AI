package com.sarkarifit.ai.rag.model;

import com.sarkarifit.eligibility.model.EligibilityDecision.Status;
import com.sarkarifit.recruitment.entity.ApplicationStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class Chat {

    private Chat() {}

    public enum Language { EN, HI }
    public enum Outcome { ANSWERED, INSUFFICIENT_EVIDENCE, CONFLICTING_EVIDENCE }

    public record Create(UUID documentId, UUID postId, boolean allowPrivateDocumentProcessing) {}

    public record Ask(@NotBlank @Size(max = 1000) String question, @NotNull Language language,
            boolean includeEligibility) {}

    public record Session(UUID id, UUID documentId, UUID postId, Instant createdAt, int turns) {}

    public record History(Session session, List<Turn> messages) {}

    public record Turn(int turn, String question, Answer response, Instant createdAt) {}

    public record Answer(Outcome outcome, String text, List<Citation> citations, EligibilitySummary eligibility) {}

    public record Citation(UUID documentId, UUID reviewId, String documentTitle, int page,
            String section, String officialUrl, String quote) {}

    public record EligibilitySummary(Status status, ApplicationStatus applicationStatus) {}
}
