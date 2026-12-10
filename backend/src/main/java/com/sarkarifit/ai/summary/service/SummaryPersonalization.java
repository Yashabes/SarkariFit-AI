package com.sarkarifit.ai.summary.service;

import com.sarkarifit.ai.rag.repository.RagSourceRepository;
import com.sarkarifit.ai.rag.repository.RagSourceRepository.Review;
import com.sarkarifit.ai.summary.model.Summary.CandidateAssessment;
import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.eligibility.repository.EligibilityRepository;
import com.sarkarifit.eligibility.service.EligibilityService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class SummaryPersonalization {

    private static final ZoneId NOTICE_ZONE = ZoneId.of("Asia/Kolkata");
    private final RagSourceRepository reviewedPosts;
    private final EligibilityRepository rules;
    private final EligibilityService eligibility;
    private final Clock clock;

    SummaryPersonalization(RagSourceRepository reviewedPosts, EligibilityRepository rules,
            EligibilityService eligibility, Clock clock) {
        this.reviewedPosts = reviewedPosts;
        this.rules = rules;
        this.eligibility = eligibility;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Assessment assess(UUID user, UUID document, UUID post) {
        var reviewed = reviewedPosts.source(user, null, post).filter(source -> document.equals(source.documentId()))
                .orElseThrow(() -> new ConflictException("Use the current reviewed official PDF for the selected post."));
        var snapshot = rules.find(post, true)
                .orElseThrow(() -> new ConflictException("The selected post is unavailable."));
        var now = clock.instant();
        var date = now.atZone(NOTICE_ZONE).toLocalDate();
        var decision = eligibility.assess(post, snapshot, eligibility.candidateFacts(user), date, now);
        return new Assessment(reviewed.reviewId(), reviewed.review(), date,
                new CandidateAssessment(decision.status(), decision.applicationStatus(), decision.profileVersion(),
                        decision.ruleVersion(), decision.evaluatedAt(), decision.mandatory(), decision.optional()));
    }

    record Assessment(UUID reviewId, Review review, LocalDate date, CandidateAssessment outcome) {}
}
