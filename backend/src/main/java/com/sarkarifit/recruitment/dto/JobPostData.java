package com.sarkarifit.recruitment.dto;

import com.sarkarifit.profile.entity.QualificationLevel;
import com.sarkarifit.recruitment.entity.ApplicationStatus;
import com.sarkarifit.recruitment.entity.EligibilityRules;
import com.sarkarifit.recruitment.entity.JobPost;
import com.sarkarifit.recruitment.entity.Recruitment;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class JobPostData {

    private JobPostData() {}

    public record Request(
            @NotNull UUID recruitmentId,
            @NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_-]{0,39}") String code,
            @NotBlank @Size(max = 250) String title,
            @NotBlank @Size(max = 100) String category,
            @Size(max = 120) String location,
            @PositiveOrZero Integer vacancyCount,
            @Size(max = 2048) String officialApplicationUrl,
            LocalDate opensOn,
            LocalDate closesOn,
            @Valid Rules eligibilityRules) {}

    public record Rules(
            @PositiveOrZero @Max(100) Integer minimumAge,
            @PositiveOrZero @Max(100) Integer maximumAge,
            LocalDate ageCutoffDate,
            QualificationLevel qualificationLevel,
            @Size(max = 1500) String qualificationDetails,
            @PositiveOrZero Integer minimumExperienceMonths,
            @Size(max = 80) String nationality,
            @Size(max = 100) String domicile,
            @Size(max = 3000) String additionalRequirements,
            @Size(max = 300) String officialReference) {

        public EligibilityRules toEntity() {
            return new EligibilityRules(minimumAge, maximumAge, ageCutoffDate, qualificationLevel,
                    qualificationDetails, minimumExperienceMonths, nationality, domicile,
                    additionalRequirements, officialReference);
        }

        public static Rules from(EligibilityRules rules) {
            if (rules == null) {
                return null;
            }
            return new Rules(rules.minimumAge(), rules.maximumAge(), rules.ageCutoffDate(),
                    rules.qualificationLevel(), rules.qualificationDetails(), rules.minimumExperienceMonths(),
                    rules.nationality(), rules.domicile(), rules.additionalRequirements(), rules.officialReference());
        }
    }

    public record Response(
            UUID id, String code, String title, String category, String location, Integer vacancyCount,
            OrganizationData.Response organization, UUID recruitmentId, String recruitmentTitle,
            String noticeNumber, LocalDate noticeDate, String officialNoticeUrl, String officialApplicationUrl,
            LocalDate opensOn, LocalDate closesOn, ApplicationStatus applicationStatus,
            Instant publishedAt, Rules eligibilityRules) {

        public static Response from(JobPost post, LocalDate today) {
            Recruitment recruitment = post.getRecruitment();
            return new Response(post.getId(), post.getCode(), post.getTitle(), post.getCategory(),
                    post.getLocation(), post.getVacancyCount(), OrganizationData.Response.from(recruitment.getOrganization()),
                    recruitment.getId(), recruitment.getTitle(), recruitment.getNoticeNumber(), recruitment.getNoticeDate(),
                    recruitment.getOfficialNoticeUrl(), post.getOfficialApplicationUrl(), post.getOpensOn(),
                    post.getClosesOn(), ApplicationStatus.at(post.getOpensOn(), post.getClosesOn(), today),
                    recruitment.getPublishedAt(), Rules.from(post.getEligibilityRules()));
        }
    }
}
