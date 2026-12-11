package com.sarkarifit.exam.service;

import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.exam.model.ExamComparison.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class ExamComparisonService {

    private final ExamEvidence evidence;
    private final SyllabusTopics syllabus;
    private final SemanticSuggestions semantics;

    public ExamComparisonService(ExamEvidence evidence, SyllabusTopics syllabus, SemanticSuggestions semantics) {
        this.evidence = evidence;
        this.syllabus = syllabus;
        this.semantics = semantics;
    }

    public Comparison compare(CompareRequest request) {
        return new Comparison(request.language(), ExamLanguage.labels(request.language()), evidence.load(request.postIds()));
    }

    public SyllabusComparison compareSyllabus(UUID caller, SyllabusRequest request) {
        List<Exam> exams = evidence.load(request.postIds());
        var analysis = syllabus.analyze(exams);
        var suggestions = new SemanticSuggestions.Output(SuggestionStatus.NOT_REQUESTED, List.of());
        if (request.includeSuggestions()) {
            suggestions = semantics.propose(caller, analysis.common(), analysis.unique());
            if (!evidence.load(request.postIds()).equals(exams)) {
                throw new ConflictException("The verified exam evidence changed. Retry the comparison.");
            }
        }
        var language = request.language();
        return new SyllabusComparison(language, ExamLanguage.labels(language), analysis.exams(), analysis.common(),
                analysis.unique(), suggestions.matches(), suggestions.status(), ExamLanguage.scope(language));
    }

    public Preparation prepare(PreparationRequest request) {
        List<Exam> exams = evidence.load(request.postIds());
        var analysis = syllabus.analyze(exams);
        var steps = new ArrayList<PreparationStep>();
        var language = request.language();
        if (!analysis.common().isEmpty()) {
            List<UUID> covered = analysis.common().stream().flatMap(topic -> topic.occurrences().stream())
                    .map(Occurrence::postId).distinct().toList();
            steps.add(step(language, StepType.SHARED_TOPICS, covered, analysis.common(), citations(analysis.common())));
        }
        for (int index = 0; index < exams.size(); index++) {
            Exam exam = exams.get(index);
            SyllabusExam view = analysis.exams().get(index);
            var ids = List.of(exam.postId());
            var postTopics = analysis.unique().stream()
                    .filter(topic -> topic.occurrences().getFirst().postId().equals(exam.postId())).toList();
            if (!postTopics.isEmpty()) {
                steps.add(step(language, StepType.POST_TOPICS, ids, postTopics, citations(postTopics)));
            }
            if (view.status() != SyllabusStatus.REVIEWED_EXCERPT) {
                var official = view.syllabus() == null ? new Citation(exam.officialNoticeUrl(), null,
                        null, null, null, null, null) : view.syllabus().citation();
                steps.add(step(language, StepType.CHECK_OFFICIAL_SYLLABUS, ids, List.of(), List.of(official)));
            }
            if (exam.facts().selectionStages() != null) {
                steps.add(step(language, StepType.CHECK_SELECTION_STAGES, ids, List.of(),
                        List.of(exam.facts().selectionStages().citation())));
            }
        }
        return new Preparation(language, analysis.exams(), List.copyOf(steps), ExamLanguage.scope(language));
    }

    private static PreparationStep step(Language language, StepType type, List<UUID> ids,
            List<Topic> topics, List<Citation> citations) {
        return new PreparationStep(type, ExamLanguage.advice(language, type), ids, topics, citations);
    }

    private static List<Citation> citations(List<Topic> topics) {
        return topics.stream().flatMap(topic -> topic.occurrences().stream())
                .map(Occurrence::citation).distinct().toList();
    }
}
