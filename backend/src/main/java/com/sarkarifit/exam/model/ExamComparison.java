package com.sarkarifit.exam.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ExamComparison {

    private ExamComparison() {}

    public enum Language { EN, HI }
    public enum SourceStatus { APPROVED_DOCUMENT, PUBLISHED_CATALOG, EVIDENCE_UNAVAILABLE }
    public enum SyllabusStatus { REVIEWED_EXCERPT, PARTIAL_EXCERPT, UNRESOLVED, UNKNOWN }
    public enum SuggestionStatus { NOT_REQUESTED, NO_CANDIDATES, UNAVAILABLE, COMPLETE, LIMITED }
    public enum StepType { SHARED_TOPICS, POST_TOPICS, CHECK_OFFICIAL_SYLLABUS, CHECK_SELECTION_STAGES }

    public record CompareRequest(@NotNull @Size(min = 2, max = 5) List<@NotNull UUID> postIds,
            @NotNull Language language) {}

    public record SyllabusRequest(@NotNull @Size(min = 2, max = 5) List<@NotNull UUID> postIds,
            @NotNull Language language, boolean includeSuggestions) {}

    public record PreparationRequest(@NotNull @Size(min = 1, max = 5) List<@NotNull UUID> postIds,
            @NotNull Language language) {}

    public record Citation(String officialUrl, String documentTitle, UUID documentId, UUID reviewId,
            Integer page, String section, String quote) {}

    public record Fact<T>(T value, Citation citation) {}

    public record Facts(Fact<String> qualifications, Fact<String> branch, Fact<Integer> minimumAge,
            Fact<Integer> maximumAge, Fact<LocalDate> ageCutoff, Fact<String> ageRelaxations,
            Fact<String> fees, Fact<String> pay, Fact<LocalDate> opensOn, Fact<LocalDate> closesOn,
            Fact<String> selectionStages, Fact<String> syllabus) {}

    public record Exam(UUID postId, String postTitle, String organization, String noticeNumber, String officialNoticeUrl,
            SourceStatus sourceStatus, Facts facts) {}

    public record Labels(String qualifications, String age, String fees, String pay, String applicationDates,
            String selectionStages, String syllabus, String unknown, String commonTopics, String uniqueTopics,
            String possibleMatches) {}

    public record Comparison(Language language, Labels labels, List<Exam> exams) {}

    public record SyllabusExam(UUID postId, String postTitle, String officialNoticeUrl, SyllabusStatus status,
            Fact<String> syllabus, int topicCount) {}

    public record Occurrence(UUID postId, String officialTerm, Citation citation) {}

    public record Topic(String key, List<Occurrence> occurrences) {}

    public record CandidateMatch(String firstTopicKey, String secondTopicKey, double similarity) {}

    public record SyllabusComparison(Language language, Labels labels, List<SyllabusExam> exams, List<Topic> commonTopics,
            List<Topic> uniqueTopics, List<CandidateMatch> possibleMatches, SuggestionStatus suggestionStatus, String scopeNote) {}

    public record PreparationStep(StepType type, String advice, List<UUID> postIds, List<Topic> topics,
            List<Citation> citations) {}

    public record Preparation(Language language, List<SyllabusExam> exams, List<PreparationStep> steps, String scopeNote) {}
}
