package com.sarkarifit.eligibility.service;

import com.sarkarifit.eligibility.model.CandidateFacts;
import com.sarkarifit.eligibility.model.CandidateFacts.Employment;
import com.sarkarifit.eligibility.model.CandidateFacts.Qualification;
import com.sarkarifit.eligibility.model.EligibilityDecision.Check;
import com.sarkarifit.eligibility.model.EligibilityDecision.Evidence;
import com.sarkarifit.eligibility.model.EligibilityDecision.Outcome;
import com.sarkarifit.eligibility.model.EligibilityDecision.Status;
import com.sarkarifit.eligibility.model.EligibilityRule;
import com.sarkarifit.eligibility.model.EligibilityRule.*;
import com.sarkarifit.profile.entity.QualificationStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class EligibilityEngine {

    public Check evaluate(EligibilityRule rule, CandidateFacts candidate, LocalDate asOf, Source source) {
        return switch (rule) {
            case Group group -> group(group, candidate, asOf, source);
            case Age age -> age(age, candidate, source);
            case Education education -> leaf("EDUCATION", education.evidence(), source,
                    education(education, candidate, asOf));
            case Experience experience -> leaf("EXPERIENCE", experience.evidence(), source,
                    experience(experience, candidate, asOf));
            case Attribute attribute -> leaf(attribute.attribute().name(), attribute.evidence(), source,
                    attribute(attribute, candidate));
            case Physical physical -> leaf(physical.measurement().name(), physical.evidence(), source,
                    physical(physical, candidate));
            case Manual manual -> leaf("MANUAL", manual.evidence(), source,
                    new Result(Outcome.UNKNOWN, manual.requirement()));
        };
    }

    public Status status(Check mandatory) {
        return switch (mandatory.outcome()) {
            case PASS -> Status.ELIGIBLE;
            case CONDITIONAL -> Status.CONDITIONALLY_ELIGIBLE;
            case FAIL -> Status.NOT_ELIGIBLE;
            case UNKNOWN -> Status.NEEDS_VERIFICATION;
        };
    }

    private Check group(Group rule, CandidateFacts candidate, LocalDate asOf, Source source) {
        List<Check> checks = rule.rules().stream().map(child -> evaluate(child, candidate, asOf, source)).toList();
        List<Outcome> outcomes = checks.stream().map(Check::outcome).toList();
        Outcome outcome;
        String explanation;
        if (rule.operator() == Operator.ALL) {
            outcome = aggregate(outcomes, List.of(Outcome.FAIL, Outcome.UNKNOWN, Outcome.CONDITIONAL, Outcome.PASS));
            explanation = switch (outcome) {
                case PASS -> "All requirements in this group are met.";
                case FAIL -> "At least one requirement in this group is not met.";
                case UNKNOWN -> "At least one requirement in this group needs verification.";
                case CONDITIONAL -> "This group is met subject to the stated conditions.";
            };
        } else {
            outcome = aggregate(outcomes, List.of(Outcome.PASS, Outcome.CONDITIONAL, Outcome.UNKNOWN, Outcome.FAIL));
            explanation = switch (outcome) {
                case PASS -> "At least one alternative is met.";
                case FAIL -> "None of the alternatives is met.";
                case UNKNOWN -> "An alternative may apply once the missing facts are verified.";
                case CONDITIONAL -> "At least one alternative is met subject to its stated conditions.";
            };
        }
        return new Check(rule.operator().name(), outcome, explanation, List.of(), checks);
    }

    private static Outcome aggregate(List<Outcome> outcomes, List<Outcome> precedence) {
        return precedence.stream().filter(outcomes::contains).findFirst().orElse(Outcome.UNKNOWN);
    }

    private static Check age(Age rule, CandidateFacts candidate, Source source) {
        if (candidate.birthDate() == null || candidate.birthDate().isAfter(rule.cutoff())) {
            return leaf("AGE", rule.evidence(), source,
                    new Result(Outcome.UNKNOWN, "A valid date of birth is required for the official age cutoff."));
        }

        int years = yearsAt(candidate.birthDate(), rule.cutoff(), rule.leapBirthday());
        if (rule.minimum() != null && years < rule.minimum()) {
            return leaf("AGE", rule.evidence(), source,
                    new Result(Outcome.FAIL, "Age is below the minimum at the official cutoff " + rule.cutoff() + "."));
        }
        if (rule.maximum() == null || years <= rule.maximum()) {
            return leaf("AGE", rule.evidence(), source,
                    new Result(Outcome.PASS, "Age meets the inclusive limits at the official cutoff " + rule.cutoff() + "."));
        }

        int confirmed = 0;
        int possible = 0;
        List<Evidence> citations = new ArrayList<>();
        citations.add(source.resolve(rule.evidence()));
        for (Relaxation relaxation : list(rule.relaxations())) {
            Outcome applies = applies(relaxation, candidate);
            if (applies != Outcome.FAIL) {
                if (relaxation.evidence() != null) {
                    citations.add(source.resolve(relaxation.evidence()));
                }
                possible = combineYears(possible, relaxation.extraYears(), rule.allowStacking());
            }
            if (applies == Outcome.PASS) {
                confirmed = combineYears(confirmed, relaxation.extraYears(), rule.allowStacking());
            }
        }
        if (years <= rule.maximum() + confirmed) {
            return ageResult(Outcome.PASS, "Age meets the upper limit with the stated relaxation.", citations);
        }
        if (years <= rule.maximum() + possible) {
            return ageResult(Outcome.UNKNOWN, "A relaxation could apply if the candidate conditions are verified.", citations);
        }
        return ageResult(Outcome.FAIL, "Age exceeds the upper limit after applying documented relaxations.", citations);
    }

    private static Check ageResult(Outcome outcome, String explanation, List<Evidence> evidence) {
        return new Check("AGE", outcome, explanation, List.copyOf(evidence), List.of());
    }

    private static int yearsAt(LocalDate birth, LocalDate cutoff, LeapBirthday leapBirthday) {
        int years = (int) ChronoUnit.YEARS.between(birth, cutoff);
        if (leapBirthday == LeapBirthday.FEBRUARY_28 && birth.getMonth() == Month.FEBRUARY
                && birth.getDayOfMonth() == 29 && !cutoff.isLeapYear()
                && cutoff.getMonth() == Month.FEBRUARY && cutoff.getDayOfMonth() == 28) {
            return years + 1;
        }
        return years;
    }

    private static int combineYears(int previous, int added, boolean stacking) {
        return stacking ? previous + added : Math.max(previous, added);
    }

    private static Outcome applies(Relaxation rule, CandidateFacts candidate) {
        var outcomes = new ArrayList<Outcome>();
        if (hasValues(rule.categories())) {
            outcomes.add(candidate.category() == null ? Outcome.UNKNOWN
                    : outcome(rule.categories().contains(candidate.category())));
        }
        if (rule.disability() != null || rule.minimumDisabilityPercentage() != null) {
            boolean required = rule.disability() == null || rule.disability();
            outcomes.add(candidate.disabled() == null ? Outcome.UNKNOWN : outcome(candidate.disabled() == required));
        }
        if (rule.minimumDisabilityPercentage() != null) {
            outcomes.add(candidate.disabilityPercentage() == null ? Outcome.UNKNOWN
                    : outcome(candidate.disabilityPercentage() >= rule.minimumDisabilityPercentage()));
        }
        if (rule.exServiceman() != null) {
            outcomes.add(candidate.exServiceman() == null ? Outcome.UNKNOWN
                    : outcome(candidate.exServiceman().equals(rule.exServiceman())));
        }
        return aggregate(outcomes, List.of(Outcome.FAIL, Outcome.UNKNOWN, Outcome.PASS));
    }

    private static Result education(Education rule, CandidateFacts candidate, LocalDate asOf) {
        if (candidate.qualifications().isEmpty()) {
            return new Result(Outcome.UNKNOWN, "Add qualification information to verify this requirement.");
        }
        List<Outcome> qualifications = candidate.qualifications().stream()
                .map(qualification -> matchQualification(rule, qualification, asOf)).toList();
        return switch (aggregate(qualifications, List.of(Outcome.PASS, Outcome.CONDITIONAL, Outcome.UNKNOWN, Outcome.FAIL))) {
            case PASS -> new Result(Outcome.PASS, "A completed qualification satisfies this requirement.");
            case CONDITIONAL -> new Result(Outcome.CONDITIONAL,
                    "The stated final-year route requires proof of completion by " + rule.finalYearProofBy() + ".");
            case UNKNOWN -> new Result(Outcome.UNKNOWN, "Qualification details, completion date, or final-year status need verification.");
            case FAIL -> new Result(Outcome.FAIL, "The recorded qualifications do not meet this requirement.");
        };
    }

    private static Outcome matchQualification(Education rule, Qualification qualification, LocalDate asOf) {
        if (hasValues(rule.levels()) && !rule.levels().contains(qualification.level())) {
            return Outcome.FAIL;
        }
        Outcome degree = matchText(rule.degrees(), qualification.degree());
        Outcome branch = matchText(rule.branches(), qualification.branch());
        Outcome completion;
        if (qualification.status() == QualificationStatus.COMPLETED) {
            completion = rule.completionCutoff() == null ? Outcome.PASS
                    : qualification.completionDate() == null ? Outcome.UNKNOWN
                    : outcome(!qualification.completionDate().isAfter(rule.completionCutoff()));
        } else if (rule.finalYearProofBy() == null || asOf.isAfter(rule.finalYearProofBy())
                || Boolean.FALSE.equals(qualification.finalYear())) {
            completion = Outcome.FAIL;
        } else if (qualification.expectedCompletionDate() != null
                && qualification.expectedCompletionDate().isAfter(rule.finalYearProofBy())) {
            completion = Outcome.FAIL;
        } else if (qualification.finalYear() == null || qualification.expectedCompletionDate() == null) {
            completion = Outcome.UNKNOWN;
        } else {
            completion = Outcome.CONDITIONAL;
        }
        return aggregate(List.of(degree, branch, completion),
                List.of(Outcome.FAIL, Outcome.UNKNOWN, Outcome.CONDITIONAL, Outcome.PASS));
    }

    private static Result experience(Experience rule, CandidateFacts candidate, LocalDate asOf) {
        if (candidate.experience().isEmpty()) {
            return new Result(Outcome.UNKNOWN, "Add work history to verify the experience requirement.");
        }
        LocalDate cutoff = asOf.isBefore(rule.cutoff()) ? asOf : rule.cutoff();
        List<Employment> relevant = candidate.experience().stream()
                .filter(job -> !hasValues(rule.sectors()) || rule.sectors().contains(job.sector()))
                .filter(job -> !job.start().isAfter(cutoff))
                .filter(job -> matchText(rule.roles(), job.role()) != Outcome.FAIL).toList();
        List<Interval> ranges = relevant.stream()
                .filter(job -> hasVerifiedPeriod(job) && matchText(rule.roles(), job.role()) == Outcome.PASS)
                .map(job -> interval(job, cutoff)).sorted(Comparator.comparing(Interval::start)).toList();
        List<Interval> merged = new ArrayList<>();
        for (Interval range : ranges) {
            if (merged.isEmpty() || range.start().isAfter(merged.getLast().endExclusive())) {
                merged.add(range);
            } else if (range.endExclusive().isAfter(merged.getLast().endExclusive())) {
                Interval previous = merged.removeLast();
                merged.add(new Interval(previous.start(), range.endExclusive()));
            }
        }
        boolean sufficient = rule.minimumDays() != null
                ? merged.stream().mapToLong(range -> ChronoUnit.DAYS.between(range.start(), range.endExclusive()))
                        .sum() >= rule.minimumDays()
                : merged.stream().mapToLong(range -> ChronoUnit.MONTHS.between(range.start(), range.endExclusive()))
                        .sum() >= rule.minimumMonths();
        if (!sufficient && relevant.stream().anyMatch(job -> !hasVerifiedPeriod(job)
                || matchText(rule.roles(), job.role()) == Outcome.UNKNOWN)) {
            return new Result(Outcome.UNKNOWN, "Some relevant employment details need verification.");
        }
        return new Result(outcome(sufficient), sufficient ? "Recorded experience meets the requirement."
                : "Insufficient qualifying experience is recorded by " + cutoff + ".");
    }

    private static boolean hasVerifiedPeriod(Employment job) {
        return job.current() || (job.end() != null && !job.end().isBefore(job.start()));
    }

    private static Interval interval(Employment job, LocalDate cutoff) {
        LocalDate end = job.current() || job.end() == null || job.end().isAfter(cutoff) ? cutoff : job.end();
        return new Interval(job.start(), end.plusDays(1));
    }

    private static Result attribute(Attribute rule, CandidateFacts candidate) {
        String value = switch (rule.attribute()) {
            case NATIONALITY -> candidate.nationality();
            case DOMICILE -> candidate.domicile();
            case GENDER -> "PREFER_NOT_TO_SAY".equals(candidate.gender()) ? null : candidate.gender();
        };
        Outcome outcome = matchText(rule.accepted(), value);
        return new Result(outcome, switch (outcome) {
            case PASS -> "The recorded attribute matches an accepted value.";
            case FAIL -> "The recorded attribute does not match the accepted values.";
            default -> "This candidate attribute needs verification.";
        });
    }

    private static Result physical(Physical rule, CandidateFacts candidate) {
        BigDecimal value = switch (rule.measurement()) {
            case HEIGHT_CM -> candidate.height();
            case WEIGHT_KG -> candidate.weight();
            case CHEST_UNEXPANDED_CM -> candidate.chestUnexpanded();
            case CHEST_EXPANDED_CM -> candidate.chestExpanded();
            case CHEST_EXPANSION_CM -> candidate.chestExpanded() == null || candidate.chestUnexpanded() == null
                    ? null : candidate.chestExpanded().subtract(candidate.chestUnexpanded());
        };
        if (value == null || value.signum() < 0) {
            return new Result(Outcome.UNKNOWN, "The required measurement needs verification.");
        }
        boolean meets = (rule.minimum() == null || value.compareTo(rule.minimum()) >= 0)
                && (rule.maximum() == null || value.compareTo(rule.maximum()) <= 0);
        return new Result(outcome(meets), meets ? "The measurement meets the inclusive limits."
                : "The measurement is outside the inclusive limits.");
    }

    private static Outcome matchText(Set<String> accepted, String value) {
        if (!hasValues(accepted)) {
            return Outcome.PASS;
        }
        if (value == null || value.isBlank()) {
            return Outcome.UNKNOWN;
        }
        return outcome(accepted.stream().anyMatch(option -> option.strip().equalsIgnoreCase(value.strip())));
    }

    private static boolean hasValues(Set<?> values) {
        return values != null && !values.isEmpty();
    }

    private static <T> List<T> list(List<T> values) {
        return values == null ? List.of() : values;
    }

    private static Outcome outcome(boolean passes) {
        return passes ? Outcome.PASS : Outcome.FAIL;
    }

    private static Check leaf(String name, Citation citation, Source source, Result result) {
        return new Check(name, result.outcome(), result.explanation(),
                List.of(source.resolve(citation)), List.of());
    }

    public record Source(String url, UUID documentId) {
        Evidence resolve(Citation citation) {
            if (citation == null) {
                return new Evidence(url, documentId, null, null, null);
            }
            return new Evidence(url, documentId, citation.section(), citation.page(), citation.quote());
        }
    }

    private record Result(Outcome outcome, String explanation) {}
    private record Interval(LocalDate start, LocalDate endExclusive) {}
}
