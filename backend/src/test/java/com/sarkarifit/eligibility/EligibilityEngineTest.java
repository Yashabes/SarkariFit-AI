package com.sarkarifit.eligibility;

import static org.assertj.core.api.Assertions.assertThat;

import com.sarkarifit.eligibility.model.CandidateFacts;
import com.sarkarifit.eligibility.model.CandidateFacts.Employment;
import com.sarkarifit.eligibility.model.CandidateFacts.Qualification;
import com.sarkarifit.eligibility.model.EligibilityDecision.Outcome;
import com.sarkarifit.eligibility.model.EligibilityDecision.Status;
import com.sarkarifit.eligibility.model.EligibilityRule;
import com.sarkarifit.eligibility.model.EligibilityRule.*;
import com.sarkarifit.eligibility.service.EligibilityEngine;
import com.sarkarifit.profile.entity.EmploymentSector;
import com.sarkarifit.profile.entity.QualificationLevel;
import com.sarkarifit.profile.entity.QualificationStatus;
import com.sarkarifit.profile.entity.ReservationCategory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EligibilityEngineTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 11);
    private static final Citation CITATION = new Citation("Example Official Notice", 2, "Synthetic source evidence");
    private static final EligibilityEngine.Source SOURCE =
            new EligibilityEngine.Source("https://example.test/notice", UUID.randomUUID());

    private final EligibilityEngine engine = new EligibilityEngine();

    @Test
    void usesInclusiveBoundsAtTheNoticeCutoffAndRespectsCutoffChanges() {
        Age rule = new Age(date("2026-01-01"), 18, 25, null, false, List.of(), CITATION);
        assertThat(status(rule, candidate("2008-01-01"))).isEqualTo(Status.ELIGIBLE);
        assertThat(status(rule, candidate("2001-01-01"))).isEqualTo(Status.ELIGIBLE);
        assertThat(status(rule, candidate("2008-01-02"))).isEqualTo(Status.NOT_ELIGIBLE);
        assertThat(status(rule, candidate("2000-01-01"))).isEqualTo(Status.NOT_ELIGIBLE);
        Age newerDate = new Age(date("2026-01-02"), 18, 25, null, false, List.of(), CITATION);
        assertThat(status(newerDate, candidate("2008-01-02"))).isEqualTo(Status.ELIGIBLE);
        assertThat(status(rule, candidate(null))).isEqualTo(Status.NEEDS_VERIFICATION);
    }

    @Test
    void handlesFebruary29WithBothExplicitBirthdayConventions() {
        var candidate = candidate("2004-02-29");
        Age feb = new Age(date("2022-02-28"), 18, null, LeapBirthday.FEBRUARY_28, false, null, CITATION);
        Age march = new Age(date("2022-02-28"), 18, null, LeapBirthday.MARCH_1, false, null, CITATION);
        assertThat(status(feb, candidate)).isEqualTo(Status.ELIGIBLE);
        assertThat(status(march, candidate)).isEqualTo(Status.NOT_ELIGIBLE);
        assertThat(status(new Age(date("2022-03-01"), 18, null, LeapBirthday.MARCH_1, false, null, CITATION), candidate))
                .isEqualTo(Status.ELIGIBLE);
        assertThat(status(new Age(date("2024-02-29"), 20, 20, LeapBirthday.FEBRUARY_28, false, null, CITATION), candidate))
                .isEqualTo(Status.ELIGIBLE);
    }

    @Test
    void appliesOnlyMatchingRelaxationsAndStacksOnlyWhenAllowed() {
        var category = new Relaxation(3, Set.of(ReservationCategory.OBC_NCL), null, null, null, CITATION);
        var disability = new Relaxation(5, null, true, 40, null, CITATION);
        Age nonStacking = new Age(date("2026-01-01"), 18, 25, null, false, List.of(category, disability), CITATION);
        Age stacking = new Age(date("2026-01-01"), 18, 25, null, true, List.of(category, disability), CITATION);
        var both = candidate("1993-01-01", ReservationCategory.OBC_NCL, true, 40, List.of(), List.of());
        assertThat(status(nonStacking, both)).isEqualTo(Status.NOT_ELIGIBLE);
        assertThat(status(stacking, both)).isEqualTo(Status.ELIGIBLE);
        var percentUnknown = candidate("1993-01-01", ReservationCategory.OBC_NCL, true, null, List.of(), List.of());
        assertThat(status(stacking, percentUnknown)).isEqualTo(Status.NEEDS_VERIFICATION);
        var categoryOnly = candidate("1998-01-01", ReservationCategory.OBC_NCL, false, null, List.of(), List.of());
        assertThat(status(nonStacking, categoryOnly)).isEqualTo(Status.ELIGIBLE);
        assertThat(engine.evaluate(stacking, both, TODAY, SOURCE).evidence()).hasSize(3);
    }

    @Test
    void acceptsAnExplicitEquivalentAndNeverCombinesFieldsAcrossDegrees() {
        var ug = new Education(Set.of(QualificationLevel.UG), Set.of("B.Tech"), Set.of("Civil"),
                date("2026-06-01"), null, CITATION);
        var diploma = new Education(Set.of(QualificationLevel.DIPLOMA), Set.of("Civil Diploma"), null,
                date("2026-06-01"), null, CITATION);
        var first = completed(QualificationLevel.UG, "B.Tech", "Electrical", "2026-05-01");
        var second = completed(QualificationLevel.DIPLOMA, "Civil Diploma", "Civil", "2026-06-01");
        var person = candidate(null, null, null, null, List.of(first, second), List.of());
        assertThat(status(ug, person)).isEqualTo(Status.NOT_ELIGIBLE);
        assertThat(status(new Group(Operator.ANY, List.of(ug, diploma)), person)).isEqualTo(Status.ELIGIBLE);
        var late = candidate(null, null, null, null,
                List.of(completed(QualificationLevel.DIPLOMA, "Civil Diploma", "Civil", "2026-06-02")), List.of());
        assertThat(status(diploma, late)).isEqualTo(Status.NOT_ELIGIBLE);
    }

    @Test
    void requiresExplicitFinalYearPermissionAndAnUnexpiredDeadline() {
        var allowed = new Education(Set.of(QualificationLevel.UG), null, null,
                date("2026-11-01"), date("2027-01-01"), CITATION);
        var disallowed = new Education(Set.of(QualificationLevel.UG), null, null,
                date("2026-11-01"), null, CITATION);
        var candidate = candidate(null, null, null, null,
                List.of(pursuing(true, "2027-01-01")), List.of());
        assertThat(status(allowed, candidate)).isEqualTo(Status.CONDITIONALLY_ELIGIBLE);
        assertThat(status(disallowed, candidate)).isEqualTo(Status.NOT_ELIGIBLE);
        assertThat(engine.evaluate(allowed, candidate, date("2027-01-02"), SOURCE).outcome()).isEqualTo(Outcome.FAIL);
        var unknown = candidate(null, null, null, null, List.of(pursuing(null, "2027-01-01")), List.of());
        assertThat(status(allowed, unknown)).isEqualTo(Status.NEEDS_VERIFICATION);
        var late = candidate(null, null, null, null, List.of(pursuing(true, "2027-01-02")), List.of());
        assertThat(status(allowed, late)).isEqualTo(Status.NOT_ELIGIBLE);
    }

    @Test
    void appliesAndOrPrecedenceForFailedUnknownAndConditionalAlternatives() {
        var person = candidate("2000-01-01", null, null, null, List.of(pursuing(true, "2027-01-01")), List.of());
        var conditional = new Education(Set.of(QualificationLevel.UG), null, null, null, date("2027-01-01"), CITATION);
        var unknown = new Manual("Verify certificate", CITATION);
        var fail = new Physical(Measurement.HEIGHT_CM, new BigDecimal("170"), null, CITATION);
        assertThat(status(new Group(Operator.ANY, List.of(unknown, conditional)), person))
                .isEqualTo(Status.CONDITIONALLY_ELIGIBLE);
        assertThat(status(new Group(Operator.ALL, List.of(conditional, unknown)), person))
                .isEqualTo(Status.NEEDS_VERIFICATION);
        assertThat(status(new Group(Operator.ALL, List.of(unknown, fail)), person))
                .isEqualTo(Status.NOT_ELIGIBLE);
        assertThat(status(new Group(Operator.ANY, List.of(unknown, fail)), person))
                .isEqualTo(Status.NEEDS_VERIFICATION);
    }

    @Test
    void countsQualifyingDaysOnceAndSeparatesCutoffFromCurrentEmployment() {
        var first = new Employment(EmploymentSector.PRIVATE, "Analyst", date("2026-01-01"), date("2026-01-31"), false);
        var second = new Employment(EmploymentSector.PRIVATE, "Analyst", date("2026-01-20"), date("2026-02-10"), false);
        var ignored = new Employment(EmploymentSector.GOVERNMENT, "Analyst", date("2025-01-01"), date("2025-12-31"), false);
        var person = candidate(null, null, null, null, List.of(), List.of(first, second, ignored));
        assertThat(status(new Experience(date("2026-02-10"), null, 41,
                Set.of(EmploymentSector.PRIVATE), Set.of("analyst"), CITATION), person)).isEqualTo(Status.ELIGIBLE);
        assertThat(status(new Experience(date("2026-02-10"), null, 42,
                Set.of(EmploymentSector.PRIVATE), null, CITATION), person)).isEqualTo(Status.NOT_ELIGIBLE);
        var ongoing = candidate(null, null, null, null, List.of(),
                List.of(new Employment(EmploymentSector.PRIVATE, "Analyst", date("2026-12-01"), null, true)));
        assertThat(status(new Experience(date("2027-01-01"), null, 12,
                null, null, CITATION), ongoing)).isEqualTo(Status.NOT_ELIGIBLE);
    }

    @Test
    void checksNationalityDomicileAndPhysicalBoundariesWithOfficialEvidence() {
        var rule = new Group(Operator.ALL, List.of(
                new Attribute(AttributeKind.NATIONALITY, Set.of("INDIAN"), CITATION),
                new Attribute(AttributeKind.DOMICILE, Set.of("Uttar Pradesh"), CITATION),
                new Physical(Measurement.CHEST_EXPANSION_CM, new BigDecimal("5.00"), new BigDecimal("5"), CITATION)));
        var check = engine.evaluate(rule, candidate("2001-01-01"), TODAY, SOURCE);
        assertThat(engine.status(check)).isEqualTo(Status.ELIGIBLE);
        assertThat(check.children().getLast().evidence().getFirst().officialUrl()).isEqualTo(SOURCE.url());
    }

    private Status status(EligibilityRule rule, CandidateFacts person) {
        return engine.status(engine.evaluate(rule, person, TODAY, SOURCE));
    }

    private static CandidateFacts candidate(String birth) {
        return candidate(birth, null, null, null, List.of(), List.of());
    }

    private static CandidateFacts candidate(String birth, ReservationCategory category, Boolean disabled,
            Integer percentage, List<Qualification> qualifications, List<Employment> experience) {
        return new CandidateFacts(1L, birth == null ? null : date(birth), category, "Indian", "Uttar Pradesh",
                "MALE", disabled, percentage, null, new BigDecimal("165"), null,
                new BigDecimal("80"), new BigDecimal("85"), qualifications, experience);
    }

    private static Qualification completed(QualificationLevel level, String degree, String branch, String completion) {
        return new Qualification(level, degree, branch, QualificationStatus.COMPLETED, date(completion), null, null);
    }

    private static Qualification pursuing(Boolean finalYear, String expected) {
        return new Qualification(QualificationLevel.UG, "B.Tech", "Civil", QualificationStatus.PURSUING,
                null, date(expected), finalYear);
    }

    private static LocalDate date(String date) {
        return LocalDate.parse(date);
    }
}
