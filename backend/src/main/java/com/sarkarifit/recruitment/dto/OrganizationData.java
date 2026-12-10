package com.sarkarifit.recruitment.dto;

import com.sarkarifit.recruitment.entity.Organization;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public final class OrganizationData {

    private OrganizationData() {}

    public record Request(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_-]{0,39}") String code,
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Size(max = 2048) String websiteUrl) {}

    public record Response(UUID id, String code, String name, String websiteUrl) {
        public static Response from(Organization organization) {
            return new Response(organization.getId(), organization.getCode(),
                    organization.getName(), organization.getWebsiteUrl());
        }
    }
}
