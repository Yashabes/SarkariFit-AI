package com.sarkarifit.eligibility.controller;

import com.sarkarifit.common.security.AuthenticatedUser;
import com.sarkarifit.config.OpenApiConfig;
import com.sarkarifit.eligibility.model.EligibilityDecision;
import com.sarkarifit.eligibility.service.EligibilityService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Candidate eligibility")
public class EligibilityController {

    private final EligibilityService eligibility;

    public EligibilityController(EligibilityService eligibility) {
        this.eligibility = eligibility;
    }

    @GetMapping("/api/v1/jobs/{postId}/eligibility")
    public ResponseEntity<EligibilityDecision> evaluate(@PathVariable UUID postId,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(eligibility.evaluate(postId, user.userId()));
    }
}
