package com.sarkarifit.recruitment.dto;

import com.sarkarifit.recruitment.entity.RecruitmentSource;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public final class RecruitmentSourceData {

    private RecruitmentSourceData() {}

    public record Request(
            @NotNull UUID organizationId,
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Size(max = 2048) String sourceUrl) {}

    public record Response(UUID id, UUID organizationId, String name, String sourceUrl) {
        public static Response from(RecruitmentSource source) {
            return new Response(source.getId(), source.getOrganization().getId(),
                    source.getName(), source.getSourceUrl());
        }
    }
}
