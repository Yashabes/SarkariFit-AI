package com.sarkarifit.eligibility.service;

import com.sarkarifit.common.exception.BusinessValidationException;
import com.sarkarifit.eligibility.model.EligibilityPolicy;
import com.sarkarifit.eligibility.model.EligibilityRule;
import com.sarkarifit.eligibility.model.EligibilityRule.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class PolicyValidation {

    private static final Pattern SPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final int MAX_NODES = 80;
    private static final int MAX_DEPTH = 8;

    public void validate(EligibilityPolicy policy, boolean documentBacked, Function<Integer, String> pages) {
        require(policy != null && policy.mandatory() != null, "A mandatory rule is required.");
        int count = rule(policy.mandatory(), 1, documentBacked, pages);
        for (EligibilityRule optional : list(policy.optional())) {
            count += rule(optional, 1, documentBacked, pages);
        }
        require(count <= MAX_NODES, "The eligibility policy contains too many rules.");
    }

    private int rule(EligibilityRule rule, int depth, boolean documentBacked, Function<Integer, String> pages) {
        require(rule != null && depth <= MAX_DEPTH, "Each rule must be present and nesting must stay within eight levels.");
        if (rule instanceof Group group) {
            require(group.operator() != null && !list(group.rules()).isEmpty(), "A rule group requires ALL or ANY and child rules.");
            int count = 1;
            for (EligibilityRule child : list(group.rules())) {
                count += rule(child, depth + 1, documentBacked, pages);
                require(count <= MAX_NODES, "The eligibility policy contains too many rules.");
            }
            return count;
        }
        citation(rule.evidence(), documentBacked, pages);
        switch (rule) {
            case Age age -> age(age, documentBacked, pages);
            case Education education -> {
                require(nonempty(education.levels()) || nonempty(education.degrees()) || nonempty(education.branches()),
                        "An education rule needs an accepted level, degree, or branch.");
                require(validValues(education.levels()), "Invalid accepted qualification levels.");
                strings(education.degrees(), 150);
                strings(education.branches(), 150);
                require(education.finalYearProofBy() == null || education.completionCutoff() == null
                        || !education.finalYearProofBy().isBefore(education.completionCutoff()),
                        "Final-year proof cannot be due before the normal qualification cutoff.");
            }
            case Experience experience -> {
                require(experience.cutoff() != null && ((experience.minimumMonths() == null) != (experience.minimumDays() == null)),
                        "An experience rule needs an official cutoff and either minimum months or minimum days.");
                require(inRange(experience.minimumMonths(), 1, 1200) && inRange(experience.minimumDays(), 1, 36600),
                        "Experience minimum is out of range.");
                require(validValues(experience.sectors()), "Invalid accepted employment sectors.");
                strings(experience.roles(), 150);
            }
            case Attribute attribute -> {
                require(attribute.attribute() != null && nonempty(attribute.accepted()),
                        "An attribute rule needs an attribute and accepted values.");
                strings(attribute.accepted(), 120);
            }
            case Physical physical -> {
                require(physical.measurement() != null && (physical.minimum() != null || physical.maximum() != null),
                        "A physical rule needs a measurement and at least one bound.");
                require(validMeasurement(physical.minimum()) && validMeasurement(physical.maximum())
                        && (physical.minimum() == null || physical.maximum() == null
                            || physical.minimum().compareTo(physical.maximum()) <= 0), "Invalid physical measurement bounds.");
            }
            case Manual manual -> require(validText(manual.requirement(), 1000), "A manual rule needs a requirement.");
            case Group ignored -> throw new IllegalStateException("Groups are handled before leaf validation.");
        }
        return 1;
    }

    private static void age(Age age, boolean documentBacked, Function<Integer, String> pages) {
        require(age.cutoff() != null && (age.minimum() != null || age.maximum() != null),
                "An age rule needs an official cutoff and at least one bound.");
        require(inRange(age.minimum(), 0, 100) && inRange(age.maximum(), 0, 100)
                && (age.minimum() == null || age.maximum() == null || age.minimum() <= age.maximum()),
                "Invalid age bounds.");
        List<Relaxation> relaxations = list(age.relaxations());
        require(relaxations.size() <= 15 && (relaxations.isEmpty() || age.maximum() != null),
                "Age relaxations require an upper age bound and at most 15 allowances.");
        require(relaxations.stream().noneMatch(java.util.Objects::isNull), "Invalid age relaxation.");
        require(relaxations.stream().map(rule -> new Relaxation(rule.extraYears(), rule.categories(), rule.disability(),
                rule.minimumDisabilityPercentage(), rule.exServiceman(), null)).distinct().count() == relaxations.size(),
                "Duplicate age relaxations are not allowed.");
        for (Relaxation relaxation : relaxations) {
            require(relaxation != null && inRange(relaxation.extraYears(), 1, 50)
                    && validValues(relaxation.categories()), "Invalid age relaxation.");
            require(nonempty(relaxation.categories()) || relaxation.disability() != null
                    || relaxation.exServiceman() != null || relaxation.minimumDisabilityPercentage() != null,
                    "An age relaxation needs at least one candidate condition.");
            require(inRange(relaxation.minimumDisabilityPercentage(), 1, 100)
                    && (relaxation.minimumDisabilityPercentage() == null || !Boolean.FALSE.equals(relaxation.disability())),
                    "Invalid disability condition.");
            citation(relaxation.evidence(), documentBacked, pages);
        }
    }

    private static void citation(Citation evidence, boolean documentBacked, Function<Integer, String> pages) {
        require(evidence != null, "Each eligibility rule requires an official citation.");
        require(evidence.section() == null || validText(evidence.section(), 300), "Invalid evidence section.");
        if (documentBacked) {
            require(evidence.page() != null && evidence.page() > 0 && validText(evidence.quote(), 1000),
                    "Document-backed rules require an official page number and quote.");
            String page = pages.apply(evidence.page());
            require(page != null && normalize(page).contains(normalize(evidence.quote())),
                    "An eligibility quote does not occur on its specified official page.");
        } else {
            require(validText(evidence.section(), 300), "Manual rules require a section reference in the official notice.");
            require(evidence.page() == null || evidence.page() > 0, "Invalid official page number.");
            require(evidence.quote() == null || validText(evidence.quote(), 1000), "Invalid official quote.");
        }
    }

    private static boolean validMeasurement(BigDecimal value) {
        return value == null || (value.signum() >= 0 && value.compareTo(BigDecimal.valueOf(500)) <= 0 && value.scale() <= 2);
    }

    private static boolean inRange(Integer value, int min, int max) {
        return value == null || (value >= min && value <= max);
    }

    private static boolean validValues(Set<?> values) {
        return values == null || (values.size() <= 20 && values.stream().noneMatch(java.util.Objects::isNull));
    }

    private static void strings(Set<String> values, int limit) {
        require(validValues(values) && (values == null || values.stream().allMatch(value -> validText(value, limit))),
                "Invalid accepted rule values.");
    }

    private static boolean nonempty(Set<?> values) {
        return values != null && !values.isEmpty();
    }

    private static boolean validText(String value, int limit) {
        return value != null && !value.isBlank() && value.length() <= limit && value.indexOf(0) < 0;
    }

    private static String normalize(String value) {
        return SPACE.matcher(value).replaceAll(" ").strip();
    }

    private static <T> List<T> list(List<T> values) {
        require(values == null || values.size() <= MAX_NODES, "The eligibility policy contains too many rules.");
        return values == null ? List.of() : values;
    }

    private static void require(boolean valid, String message) {
        if (!valid) {
            throw new BusinessValidationException(message);
        }
    }
}
