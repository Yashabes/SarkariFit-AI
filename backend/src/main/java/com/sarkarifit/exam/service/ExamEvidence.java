package com.sarkarifit.exam.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.ai.dto.NoticeFacts;
import com.sarkarifit.ai.dto.NoticeFacts.PostFacts;
import com.sarkarifit.ai.rag.repository.RagSourceRepository;
import com.sarkarifit.ai.rag.repository.RagSourceRepository.Source;
import com.sarkarifit.common.exception.BusinessValidationException;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.exam.model.ExamComparison.*;
import com.sarkarifit.exam.repository.ExamCatalogRepository;
import com.sarkarifit.exam.repository.ExamCatalogRepository.PublishedPost;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class ExamEvidence {

    private final ExamCatalogRepository catalog;
    private final RagSourceRepository sources;
    private final ObjectMapper mapper;

    ExamEvidence(ExamCatalogRepository catalog, RagSourceRepository sources, ObjectMapper mapper) {
        this.catalog = catalog;
        this.sources = sources;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Exam> load(List<UUID> ids) {
        if (new HashSet<>(ids).size() != ids.size()) {
            throw new BusinessValidationException("Select distinct posts.");
        }
        var published = catalog.findPublished(ids);
        if (published.size() != ids.size()) {
            throw new ResourceNotFoundException("One or more selected posts were not found.");
        }
        var approved = sources.findOfficialSources(ids);
        var reviews = new HashMap<UUID, NoticeFacts>();
        return ids.stream().map(id -> {
            PublishedPost post = published.get(id);
            Source source = approved.get(id);
            SourceStatus status = SourceStatus.EVIDENCE_UNAVAILABLE;
            Facts facts = emptyFacts();
            if (!post.hasOfficialPdf()) {
                status = SourceStatus.PUBLISHED_CATALOG;
                facts = fromCatalog(post);
            } else if (source != null) {
                var review = reviews.computeIfAbsent(source.reviewId(), ignored -> parse(source));
                var match = review.posts().stream().filter(candidate -> key(candidate.name().value()).equals(key(post.title())))
                        .findFirst();
                if (match.isPresent()) {
                    status = SourceStatus.APPROVED_DOCUMENT;
                    facts = fromReview(source, match.get());
                }
            }
            return new Exam(id, post.title(), post.organization(), post.noticeNumber(), post.noticeUrl(), status, facts);
        }).toList();
    }

    private NoticeFacts parse(Source source) {
        try {
            return mapper.readValue(source.review().factsJson(), NoticeFacts.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Approved exam evidence could not be read.");
        }
    }

    private static String key(String text) {
        return text.replaceAll("(?U)\\s+", " ").strip().toLowerCase(Locale.ROOT);
    }

    private static Facts fromReview(Source source, PostFacts f) {
        return new Facts(reviewed(f.qualifications(), source, "Qualifications"), reviewed(f.branch(), source, "Branch"),
                reviewed(f.minimumAge(), source, "Minimum age"), reviewed(f.maximumAge(), source, "Maximum age"),
                reviewed(f.ageCutoff(), source, "Age cutoff"), reviewed(f.ageRelaxations(), source, "Age relaxations"),
                reviewed(f.fees(), source, "Fees"), reviewed(f.salary(), source, "Pay"),
                reviewed(f.opensOn(), source, "Application opening"), reviewed(f.closesOn(), source, "Application closing"),
                reviewed(f.selectionStages(), source, "Selection stages"), reviewed(f.syllabus(), source, "Syllabus"));
    }

    private static <T> Fact<T> reviewed(NoticeFacts.Fact<T> fact, Source source, String section) {
        if (fact == null) {
            return null;
        }
        return new Fact<>(fact.value(), new Citation(source.officialUrl(), source.title(),
                source.documentId(), source.reviewId(), fact.evidence().page(), section, fact.evidence().quote()));
    }

    private static Facts fromCatalog(PublishedPost post) {
        String qualifications = post.qualificationDetails() == null ? post.qualificationLevel() : post.qualificationDetails();
        String rules = post.officialReference() == null ? "Eligibility" : post.officialReference();
        return new Facts(catalog(qualifications, post, rules), null, catalog(post.minimumAge(), post, rules),
                catalog(post.maximumAge(), post, rules), catalog(post.ageCutoff(), post, rules), null, null, null,
                catalog(post.opensOn(), post, "Application dates"), catalog(post.closesOn(), post, "Application dates"), null, null);
    }

    private static <T> Fact<T> catalog(T value, PublishedPost post, String section) {
        return value == null ? null : new Fact<>(value,
                new Citation(post.noticeUrl(), post.noticeTitle(), null, null, null, section, null));
    }

    private static Facts emptyFacts() {
        return new Facts(null, null, null, null, null, null, null, null, null, null, null, null);
    }
}
