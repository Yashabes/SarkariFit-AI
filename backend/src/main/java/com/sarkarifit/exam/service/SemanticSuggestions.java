package com.sarkarifit.exam.service;

import com.sarkarifit.ai.rag.RagSettings;
import com.sarkarifit.ai.rag.provider.RagProvider;
import com.sarkarifit.ai.service.AiRequestBudget;
import com.sarkarifit.ai.service.OfficialSourceRedactor;
import com.sarkarifit.common.exception.ApiErrorCode;
import com.sarkarifit.common.exception.SarkariFitException;
import com.sarkarifit.exam.model.ExamComparison.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
class SemanticSuggestions {

    private static final int MAX_INPUTS = 60;
    private static final int MAX_SUGGESTIONS = 10;
    private static final double MINIMUM_SIMILARITY = 0.82;

    private final AiRequestBudget budget;
    private final ObjectProvider<RagProvider> providers;

    SemanticSuggestions(AiRequestBudget budget, ObjectProvider<RagProvider> providers) {
        this.budget = budget;
        this.providers = providers;
    }

    Output propose(UUID caller, List<Topic> common, List<Topic> unique) {
        var candidates = Stream.concat(common.stream(), unique.stream())
                .map(topic -> new Candidate(topic, OfficialSourceRedactor.redactText(topic.occurrences().getFirst().officialTerm())))
                .filter(candidate -> !candidate.label().contains("[REDACTED")).limit(MAX_INPUTS + 1L).toList();
        boolean limited = candidates.size() > MAX_INPUTS;
        if (limited) {
            candidates = candidates.subList(0, MAX_INPUTS);
        }
        if (candidates.size() < 2 || !hasCrossExamCandidates(candidates)) {
            return new Output(SuggestionStatus.NO_CANDIDATES, List.of());
        }
        RagProvider provider = providers.getIfAvailable();
        if (provider == null) {
            return new Output(SuggestionStatus.UNAVAILABLE, List.of());
        }
        if (!budget.acquire(caller)) {
            throw new RateLimited();
        }
        List<float[]> vectors;
        try {
            vectors = provider.embed(candidates.stream().map(Candidate::label).toList());
            if (vectors == null || vectors.size() != candidates.size() || vectors.stream().anyMatch(v -> norm(v) <= 0)) {
                return new Output(SuggestionStatus.UNAVAILABLE, List.of());
            }
        } catch (RuntimeException failure) {
            return new Output(SuggestionStatus.UNAVAILABLE, List.of());
        }
        var matches = new ArrayList<CandidateMatch>();
        var norms = vectors.stream().map(SemanticSuggestions::norm).toList();
        for (int first = 0; first < candidates.size(); first++) {
            for (int second = first + 1; second < candidates.size(); second++) {
                var left = candidates.get(first).topic();
                var right = candidates.get(second).topic();
                if (!crossExam(left, right)) {
                    continue;
                }
                double score = dot(vectors.get(first), vectors.get(second)) / (norms.get(first) * norms.get(second));
                if (score >= MINIMUM_SIMILARITY) {
                    matches.add(new CandidateMatch(left.key(), right.key(), Math.min(score, 1.0)));
                }
            }
        }
        return new Output(limited ? SuggestionStatus.LIMITED : SuggestionStatus.COMPLETE,
                matches.stream().sorted(Comparator.comparingDouble(CandidateMatch::similarity).reversed()
                        .thenComparing(CandidateMatch::firstTopicKey).thenComparing(CandidateMatch::secondTopicKey))
                        .limit(MAX_SUGGESTIONS).toList());
    }

    private static boolean hasCrossExamCandidates(List<Candidate> candidates) {
        Topic first = candidates.getFirst().topic();
        return candidates.stream().skip(1).anyMatch(candidate -> crossExam(first, candidate.topic()));
    }

    private static boolean crossExam(Topic first, Topic second) {
        var left = first.occurrences().stream().map(Occurrence::postId).collect(Collectors.toSet());
        var right = second.occurrences().stream().map(Occurrence::postId).collect(Collectors.toSet());
        return !left.equals(right);
    }

    private static double norm(float[] values) {
        if (values == null || values.length != RagSettings.DIMENSIONS) {
            return -1;
        }
        double squared = dot(values, values);
        return Double.isFinite(squared) ? Math.sqrt(squared) : -1;
    }

    private static double dot(float[] left, float[] right) {
        double product = 0;
        for (int i = 0; i < left.length; i++) {
            product += (double) left[i] * right[i];
        }
        return product;
    }

    record Output(SuggestionStatus status, List<CandidateMatch> matches) {}
    private record Candidate(Topic topic, String label) {}

    private static final class RateLimited extends SarkariFitException {
        RateLimited() {
            super(HttpStatus.TOO_MANY_REQUESTS, ApiErrorCode.RATE_LIMIT_EXCEEDED,
                    "Too many AI requests. Try again in the next minute.");
        }
    }
}
