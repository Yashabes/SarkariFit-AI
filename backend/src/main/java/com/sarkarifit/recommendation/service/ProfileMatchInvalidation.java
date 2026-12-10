package com.sarkarifit.recommendation.service;

import com.sarkarifit.profile.event.CandidateProfileChangedEvent;
import com.sarkarifit.recommendation.repository.RecommendationRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class ProfileMatchInvalidation {

    private final RecommendationRepository matches;

    public ProfileMatchInvalidation(RecommendationRepository matches) {
        this.matches = matches;
    }

    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void invalidate(CandidateProfileChangedEvent event) {
        matches.invalidateOlderProfiles(event.userId(), event.profileVersion());
    }
}
