package com.sarkarifit.eligibility.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.sarkarifit.common.exception.BusinessValidationException;
import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.eligibility.model.CandidateFacts;
import com.sarkarifit.eligibility.model.EligibilityDecision;
import com.sarkarifit.eligibility.model.EligibilityPolicy;
import com.sarkarifit.eligibility.model.EligibilityRule;
import com.sarkarifit.eligibility.model.EligibilityRule.*;
import com.sarkarifit.eligibility.repository.EligibilityRepository;
import com.sarkarifit.eligibility.repository.EligibilityRepository.PostSnapshot;
import com.sarkarifit.profile.entity.CandidateProfileEntity;
import com.sarkarifit.profile.entity.QualificationLevel;
import com.sarkarifit.profile.repository.CandidateProfileRepository;
import com.sarkarifit.profile.repository.ExperienceRepository;
import com.sarkarifit.profile.repository.QualificationRepository;
import com.sarkarifit.recruitment.entity.ApplicationStatus;
import com.sarkarifit.recruitment.repository.CatalogReviewRepository;
import com.sarkarifit.recruitment.repository.RecruitmentRepository;
import com.sarkarifit.user.repository.UserRepository;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EligibilityService {

    private static final ZoneId NOTICE_ZONE = ZoneId.of("Asia/Kolkata");

    private final EligibilityRepository repository;
    private final CatalogReviewRepository catalogReview;
    private final RecruitmentRepository recruitments;
    private final CandidateProfileRepository profiles;
    private final QualificationRepository qualifications;
    private final ExperienceRepository experiences;
    private final UserRepository users;
    private final EligibilityEngine engine;
    private final PolicyValidation validation;
    private final ObjectReader policyReader;
    private final Clock clock;

    public EligibilityService(EligibilityRepository repository, CatalogReviewRepository catalogReview,
            RecruitmentRepository recruitments, CandidateProfileRepository profiles, QualificationRepository qualifications,
            ExperienceRepository experiences, UserRepository users, EligibilityEngine engine,
            PolicyValidation validation, ObjectMapper mapper, Clock clock) {
        this.repository = repository;
        this.catalogReview = catalogReview;
        this.recruitments = recruitments;
        this.profiles = profiles;
        this.qualifications = qualifications;
        this.experiences = experiences;
        this.users = users;
        this.engine = engine;
        this.validation = validation;
        this.policyReader = mapper.readerFor(EligibilityPolicy.class)
                .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
        this.clock = clock;
    }

    @Transactional
    public EligibilityDecision evaluate(UUID postId, UUID userId) {
        users.lockCandidateAccount(userId).orElseThrow(() -> new ResourceNotFoundException("Candidate was not found."));
        if (!repository.lockPublishedRecruitment(postId)) {
            throw missingPost();
        }
        PostSnapshot snapshot = repository.find(postId, true).orElseThrow(EligibilityService::missingPost);
        Instant timestamp = clock.instant();
        var result = assess(postId, snapshot, candidateFacts(userId), timestamp.atZone(NOTICE_ZONE).toLocalDate(), timestamp);
        repository.saveResult(userId, result);
        return result;
    }

    public EligibilityDecision assess(UUID postId, PostSnapshot snapshot, CandidateFacts candidate,
            LocalDate asOf, Instant timestamp) {
        EligibilityPolicy policy = snapshot.data().hasNonNull("policy")
                ? storedPolicy(snapshot.data().get("policy")) : baseline(snapshot.data());
        var source = new EligibilityEngine.Source(snapshot.data().get("url").asText(), snapshot.sourceDocumentId());
        var mandatory = engine.evaluate(policy.mandatory(), candidate, asOf, source);
        List<EligibilityRule> optional = policy.optional() == null ? List.of() : policy.optional();
        return new EligibilityDecision(postId, engine.status(mandatory),
                ApplicationStatus.at(snapshot.opensOn(), snapshot.closesOn(), asOf), candidate.profileVersion(),
                snapshot.version(), timestamp, mandatory,
                optional.stream().map(rule -> engine.evaluate(rule, candidate, asOf, source)).toList());
    }

    @Transactional(readOnly = true)
    public PolicyView getPolicy(UUID postId) {
        PostSnapshot snapshot = repository.find(postId, false).orElseThrow(EligibilityService::missingPost);
        return new PolicyView(snapshot.version(), snapshot.sourceDocumentId(), snapshot.data().hasNonNull("policy")
                ? storedPolicy(snapshot.data().get("policy")) : null);
    }

    @Transactional
    public PolicyView putPolicy(UUID postId, JsonNode json) {
        UUID recruitment = lockDraft(postId);
        EligibilityPolicy policy;
        try {
            policy = policyReader.readValue(json);
        } catch (IOException ex) {
            throw new BusinessValidationException("Invalid eligibility policy structure or rule value.");
        }
        UUID document = catalogReview.latestOfficialDocument(recruitment).orElse(null);
        var pageText = new HashMap<Integer, String>();
        validation.validate(policy, document != null, number ->
                pageText.computeIfAbsent(number, key -> repository.sourcePage(document, key)));
        repository.savePolicy(postId, document, policy);
        return getPolicy(postId);
    }

    @Transactional
    public void deletePolicy(UUID postId) {
        lockDraft(postId);
        repository.deletePolicy(postId);
    }

    private UUID lockDraft(UUID postId) {
        UUID id = repository.recruitmentForPost(postId).orElseThrow(EligibilityService::missingPost);
        var recruitment = recruitments.lockById(id).orElseThrow(EligibilityService::missingPost);
        if (recruitment.getPublishedAt() != null) {
            throw new ConflictException("Unpublish the recruitment before editing an eligibility policy.");
        }
        if (repository.recruitmentForPost(postId).isEmpty()) {
            throw missingPost();
        }
        return id;
    }

    public CandidateFacts candidateFacts(UUID userId) {
        CandidateProfileEntity profile = profiles.findByUserId(userId).orElse(null);
        var education = qualifications.findAllByUserIdOrderByCreatedAtDescIdAsc(userId, Pageable.unpaged())
                .map(q -> new CandidateFacts.Qualification(q.getLevel(), q.getDegreeName(), q.getBranchOrStream(),
                        q.getStatus(), q.getCompletionDate(), q.getExpectedCompletionDate(), q.getFinalYear())).getContent();
        var history = experiences.findAllByUserIdOrderByStartDateDescIdAsc(userId, Pageable.unpaged())
                .map(e -> new CandidateFacts.Employment(e.getEmploymentSector(), e.getRoleTitle(),
                        e.getStartDate(), e.getEndDate(), e.isCurrentlyWorking())).getContent();
        if (profile == null) {
            return new CandidateFacts(null, null, null, null, null, null, null, null, null,
                    null, null, null, null, education, history);
        }
        return new CandidateFacts(profile.getProfileVersion(), profile.getDateOfBirth(), profile.getCategory(),
                profile.getNationality(), profile.getDomicileState(),
                profile.getGender() == null ? null : profile.getGender().name(),
                profile.isPwd(), profile.getPwdBenchmarkPercentage(), profile.isExServiceman(), profile.getHeightCm(),
                profile.getWeightKg(), profile.getChestUnexpandedCm(), profile.getChestExpandedCm(), education, history);
    }

    private static EligibilityPolicy baseline(JsonNode snapshot) {
        var legacy = snapshot.path("baseline");
        var citation = new Citation(legacy.path("official_reference").asText(null), null, null);
        var rules = new ArrayList<EligibilityRule>();
        if (!snapshot.hasNonNull("latestDocumentId") && !legacy.hasNonNull("additional_requirements")) {
            if (legacy.hasNonNull("age_cutoff_date")) {
                Integer min = legacy.hasNonNull("minimum_age") ? legacy.get("minimum_age").intValue() : null;
                Integer max = legacy.hasNonNull("maximum_age") ? legacy.get("maximum_age").intValue() : null;
                if (min != null || max != null) {
                    rules.add(new Age(LocalDate.parse(legacy.get("age_cutoff_date").asText()), min, max, null,
                            false, List.of(), citation));
                }
            }
            if (legacy.hasNonNull("qualification_level") && !legacy.hasNonNull("qualification_details")) {
                rules.add(new Education(Set.of(QualificationLevel.valueOf(legacy.get("qualification_level").asText())),
                        Set.of(), Set.of(), null, null, citation));
            }
            addLegacyAttribute(rules, legacy, "nationality", AttributeKind.NATIONALITY, citation);
            addLegacyAttribute(rules, legacy, "domicile", AttributeKind.DOMICILE, citation);
        }
        rules.add(new Manual("Verify the complete official eligibility terms. This post has no reviewed structured policy.", citation));
        return new EligibilityPolicy(new Group(Operator.ALL, rules), List.of());
    }

    private static void addLegacyAttribute(List<EligibilityRule> rules, JsonNode legacy,
            String field, AttributeKind kind, Citation citation) {
        if (legacy.hasNonNull(field) && !legacy.get(field).asText().isBlank()) {
            rules.add(new Attribute(kind, Set.of(legacy.get(field).asText()), citation));
        }
    }

    private EligibilityPolicy storedPolicy(JsonNode json) {
        try {
            return policyReader.readValue(json);
        } catch (IOException ex) {
            throw new IllegalStateException("Stored eligibility policy is invalid.", ex);
        }
    }

    private static ResourceNotFoundException missingPost() {
        return new ResourceNotFoundException("Job post was not found.");
    }

    public record PolicyView(String ruleVersion, UUID sourceDocumentId, EligibilityPolicy policy) {}
}
