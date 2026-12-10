package com.sarkarifit.recruitment.dto;

import com.sarkarifit.recruitment.entity.Recruitment;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class RecruitmentData {

    private RecruitmentData() {}

    public record Request(
            @NotNull UUID organizationId,
            UUID sourceId,
            @NotBlank @Size(max = 100) String noticeNumber,
            @NotBlank @Size(max = 250) String title,
            @NotBlank @Size(max = 2048) String officialNoticeUrl,
            LocalDate noticeDate) {}

    public record Response(
            UUID id, UUID organizationId, UUID sourceId, String noticeNumber, String title,
            String officialNoticeUrl, LocalDate noticeDate, String status, Instant publishedAt) {
        public static Response from(Recruitment recruitment) {
            return new Response(recruitment.getId(), recruitment.getOrganization().getId(),
                    recruitment.getSource() == null ? null : recruitment.getSource().getId(),
                    recruitment.getNoticeNumber(), recruitment.getTitle(), recruitment.getOfficialNoticeUrl(),
                    recruitment.getNoticeDate(), recruitment.getPublishedAt() == null ? "DRAFT" : "PUBLISHED",
                    recruitment.getPublishedAt());
        }
    }
}
