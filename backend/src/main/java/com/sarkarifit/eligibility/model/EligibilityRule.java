package com.sarkarifit.eligibility.model;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.sarkarifit.profile.entity.EmploymentSector;
import com.sarkarifit.profile.entity.ReservationCategory;
import com.sarkarifit.profile.entity.QualificationLevel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = EligibilityRule.Group.class, name = "GROUP"),
    @JsonSubTypes.Type(value = EligibilityRule.Age.class, name = "AGE"),
    @JsonSubTypes.Type(value = EligibilityRule.Education.class, name = "EDUCATION"),
    @JsonSubTypes.Type(value = EligibilityRule.Experience.class, name = "EXPERIENCE"),
    @JsonSubTypes.Type(value = EligibilityRule.Attribute.class, name = "ATTRIBUTE"),
    @JsonSubTypes.Type(value = EligibilityRule.Physical.class, name = "PHYSICAL"),
    @JsonSubTypes.Type(value = EligibilityRule.Manual.class, name = "MANUAL")
})
public sealed interface EligibilityRule {

    default Citation evidence() {
        return null;
    }

    record Group(Operator operator, List<EligibilityRule> rules) implements EligibilityRule {}
    record Age(LocalDate cutoff, Integer minimum, Integer maximum, LeapBirthday leapBirthday,
            boolean allowStacking, List<Relaxation> relaxations, Citation evidence) implements EligibilityRule {}
    record Relaxation(int extraYears, Set<ReservationCategory> categories, Boolean disability,
            Integer minimumDisabilityPercentage, Boolean exServiceman, Citation evidence) {}
    record Education(Set<QualificationLevel> levels, Set<String> degrees, Set<String> branches,
            LocalDate completionCutoff, LocalDate finalYearProofBy, Citation evidence) implements EligibilityRule {}
    record Experience(LocalDate cutoff, Integer minimumMonths, Integer minimumDays,
            Set<EmploymentSector> sectors, Set<String> roles, Citation evidence) implements EligibilityRule {}
    record Attribute(AttributeKind attribute, Set<String> accepted, Citation evidence) implements EligibilityRule {}
    record Physical(Measurement measurement, BigDecimal minimum, BigDecimal maximum,
            Citation evidence) implements EligibilityRule {}
    record Manual(String requirement, Citation evidence) implements EligibilityRule {}

    record Citation(String section, Integer page, String quote) {}

    enum Operator { ALL, ANY }
    enum LeapBirthday { FEBRUARY_28, MARCH_1 }
    enum AttributeKind { NATIONALITY, DOMICILE, GENDER }
    enum Measurement { HEIGHT_CM, WEIGHT_KG, CHEST_UNEXPANDED_CM, CHEST_EXPANDED_CM, CHEST_EXPANSION_CM }
}
