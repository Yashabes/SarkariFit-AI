package com.sarkarifit.eligibility.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.sarkarifit.config.OpenApiConfig;
import com.sarkarifit.eligibility.model.EligibilityPolicy;
import com.sarkarifit.eligibility.service.EligibilityService;
import com.sarkarifit.eligibility.service.EligibilityService.PolicyView;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/posts/{postId}/eligibility-policy")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Post eligibility policies")
public class AdminEligibilityController {

    private final EligibilityService eligibility;

    public AdminEligibilityController(EligibilityService eligibility) {
        this.eligibility = eligibility;
    }

    @GetMapping
    public PolicyView get(@PathVariable UUID postId) {
        return eligibility.getPolicy(postId);
    }

    @PutMapping
    public PolicyView replace(@PathVariable UUID postId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                content = @Content(schema = @Schema(implementation = EligibilityPolicy.class)))
            @RequestBody JsonNode policy) {
        return eligibility.putPolicy(postId, policy);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID postId) {
        eligibility.deletePolicy(postId);
    }
}
