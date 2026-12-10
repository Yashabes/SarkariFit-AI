package com.sarkarifit.recommendation.service;

import com.sarkarifit.common.exception.BusinessValidationException;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.eligibility.model.CandidateFacts;
import com.sarkarifit.eligibility.model.CandidateFacts.Employment;
import com.sarkarifit.eligibility.model.CandidateFacts.Qualification;
import com.sarkarifit.eligibility.repository.EligibilityRepository;
import com.sarkarifit.eligibility.service.EligibilityService;
import com.sarkarifit.profile.entity.QualificationStatus;
import com.sarkarifit.recommendation.model.EligibilityScenario;
import com.sarkarifit.recommendation.model.EligibilityScenarioRequest;
import com.sarkarifit.recommendation.model.EligibilityScenarioRequest.ProjectedQualification;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EligibilityScenarioService {

    private static final ZoneId NOTICE_ZONE = ZoneId.of("Asia/Kolkata");

    private final EligibilityRepository policies;
    private final EligibilityService eligibility;
    private final Clock clock;

    public EligibilityScenarioService(EligibilityRepository policies, EligibilityService eligibility, Clock clock) {
        this.policies = policies;
        this.eligibility = eligibility;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public EligibilityScenario evaluate(UUID userId, EligibilityScenarioRequest request) {
        var timestamp = clock.instant();
        LocalDate today = timestamp.atZone(NOTICE_ZONE).toLocalDate();
        if (request.asOf().isBefore(today)) {
            throw new BusinessValidationException("The scenario date must be today or later.");
        }
        var snapshot = policies.find(request.postId(), true)
                .orElseThrow(() -> new ResourceNotFoundException("Job post was not found."));
        CandidateFacts candidate = eligibility.candidateFacts(userId);
        var added = request.projectedQualifications() == null ? List.<ProjectedQualification>of()
                : request.projectedQualifications();
        CandidateFacts projection = project(candidate, added, request, today);
        var assumptions = new ArrayList<String>();
        assumptions.add("The currently published eligibility rules and official dates are held fixed.");
        assumptions.add(request.continueCurrentEmployment()
                ? "Current employment is assumed to continue through the scenario date, subject to the official cutoff."
                : "Current employment accrues only through today.");
        if (!added.isEmpty()) {
            assumptions.add("Projected qualifications are assumed completed on their stated dates.");
        }
        return new EligibilityScenario(request.asOf(),
                eligibility.assess(request.postId(), snapshot, candidate, today, timestamp),
                eligibility.assess(request.postId(), snapshot, projection, request.asOf(), timestamp),
                List.copyOf(assumptions));
    }

    private static CandidateFacts project(CandidateFacts candidate, List<ProjectedQualification> added,
            EligibilityScenarioRequest request, LocalDate today) {
        var education = new ArrayList<>(candidate.qualifications());
        for (ProjectedQualification qualification : added) {
            if (qualification.completionDate().isBefore(today) || qualification.completionDate().isAfter(request.asOf())) {
                throw new BusinessValidationException("A projected completion date must fall between today and the scenario date.");
            }
            education.add(new Qualification(qualification.level(), qualification.degree(), qualification.branch(),
                    QualificationStatus.COMPLETED, qualification.completionDate(), null, null));
        }
        List<Employment> history = request.continueCurrentEmployment() ? candidate.experience()
                : candidate.experience().stream().map(job -> job.current()
                    ? new Employment(job.sector(), job.role(), job.start(), today, false) : job).toList();
        return new CandidateFacts(candidate.profileVersion(), candidate.birthDate(), candidate.category(),
                candidate.nationality(), candidate.domicile(), candidate.gender(), candidate.disabled(),
                candidate.disabilityPercentage(), candidate.exServiceman(), candidate.height(), candidate.weight(),
                candidate.chestUnexpanded(), candidate.chestExpanded(), List.copyOf(education), history);
    }
}
