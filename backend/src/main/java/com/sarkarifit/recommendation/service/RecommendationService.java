package com.sarkarifit.recommendation.service;

import com.sarkarifit.common.api.PageResponse;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.eligibility.model.CandidateFacts;
import com.sarkarifit.eligibility.model.EligibilityDecision;
import com.sarkarifit.eligibility.model.EligibilityDecision.Status;
import com.sarkarifit.eligibility.repository.EligibilityRepository;
import com.sarkarifit.eligibility.service.EligibilityService;
import com.sarkarifit.recommendation.model.RecommendationFilter;
import com.sarkarifit.recommendation.model.Recommendations;
import com.sarkarifit.recommendation.model.RecommendedJob;
import com.sarkarifit.recommendation.repository.RecommendationRepository;
import com.sarkarifit.recommendation.repository.RecommendationRepository.ShortlistedPost;
import com.sarkarifit.user.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecommendationService {

    private static final ZoneId NOTICE_ZONE = ZoneId.of("Asia/Kolkata");
    private static final int SHORTLIST_LIMIT = 200;

    private static final Comparator<RecommendedJob> RANKING = Comparator
            .comparingInt((RecommendedJob job) -> tier(job.eligibility().status()))
            .thenComparing(Comparator.comparingInt(RecommendedJob::preferenceScore).reversed())
            .thenComparing(RecommendedJob::closesOn, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(RecommendedJob::postId);

    private final RecommendationRepository matches;
    private final EligibilityRepository policies;
    private final EligibilityService eligibility;
    private final UserRepository users;
    private final Clock clock;

    public RecommendationService(RecommendationRepository matches, EligibilityRepository policies,
            EligibilityService eligibility, UserRepository users, Clock clock) {
        this.matches = matches;
        this.policies = policies;
        this.eligibility = eligibility;
        this.users = users;
        this.clock = clock;
    }

    @Transactional
    public Recommendations recommend(UUID userId, RecommendationFilter filter, PageRequest page) {
        users.lockCandidateAccount(userId).orElseThrow(() -> new ResourceNotFoundException("Candidate was not found."));
        var timestamp = clock.instant();
        LocalDate today = timestamp.atZone(NOTICE_ZONE).toLocalDate();
        CandidateFacts candidate = eligibility.candidateFacts(userId);
        List<ShortlistedPost> shortlist = matches.shortlist(userId, filter, today, SHORTLIST_LIMIT + 1);
        boolean truncated = shortlist.size() > SHORTLIST_LIMIT;
        if (truncated) {
            shortlist = shortlist.subList(0, SHORTLIST_LIMIT);
        }

        List<UUID> ids = shortlist.stream().map(ShortlistedPost::postId).toList();
        var snapshots = policies.findPublished(ids);
        var cache = matches.cached(userId, candidate.profileVersion(), today, ids);
        var refreshed = new ArrayList<EligibilityDecision>();
        var ranked = new ArrayList<RecommendedJob>();
        for (ShortlistedPost post : shortlist) {
            var snapshot = snapshots.get(post.postId());
            if (snapshot == null) {
                continue;
            }
            var applicationStatus = com.sarkarifit.recruitment.entity.ApplicationStatus.at(
                    snapshot.opensOn(), snapshot.closesOn(), today);
            EligibilityDecision decision = cache.get(post.postId());
            if (decision == null || !snapshot.version().equals(decision.ruleVersion())
                    || decision.applicationStatus() != applicationStatus) {
                decision = eligibility.assess(post.postId(), snapshot, candidate, today, timestamp);
                refreshed.add(decision);
            }
            if (decision.status() != Status.NOT_ELIGIBLE
                    && (filter.eligibilityStatus() == null || decision.status() == filter.eligibilityStatus())) {
                ranked.add(new RecommendedJob(post.postId(), post.title(), post.organization(), post.category(),
                        post.location(), snapshot.opensOn(), snapshot.closesOn(), post.officialNoticeUrl(),
                        post.officialApplicationUrl(), post.matchedPreferences().size(), post.matchedPreferences(), decision));
            }
        }
        matches.removePreviousDays(userId, today);
        matches.save(userId, candidate.profileVersion(), today, refreshed);
        ranked.sort(RANKING);
        int from = (int) Math.min(page.getOffset(), ranked.size());
        int to = Math.min(from + page.getPageSize(), ranked.size());
        return new Recommendations(PageResponse.from(new PageImpl<>(ranked.subList(from, to), page, ranked.size())),
                missingFields(candidate, matches.needsLocationPreference(userId)), candidate.profileVersion(), today, truncated);
    }

    private static int tier(Status status) {
        return switch (status) {
            case ELIGIBLE -> 0;
            case CONDITIONALLY_ELIGIBLE -> 1;
            case NEEDS_VERIFICATION -> 2;
            case NOT_ELIGIBLE -> 3;
        };
    }

    private static List<String> missingFields(CandidateFacts candidate, boolean needsPreferredLocations) {
        var fields = new ArrayList<String>();
        if (candidate.birthDate() == null) {
            fields.add("dateOfBirth");
        }
        if (candidate.category() == null) {
            fields.add("category");
        }
        if (candidate.nationality() == null) {
            fields.add("nationality");
        }
        if (candidate.domicile() == null) {
            fields.add("domicileState");
        }
        if (candidate.qualifications().isEmpty()) {
            fields.add("qualifications");
        }
        if (candidate.experience().isEmpty()) {
            fields.add("experiences");
        }
        if (needsPreferredLocations) {
            fields.add("preferredLocations");
        }
        return List.copyOf(fields);
    }
}
