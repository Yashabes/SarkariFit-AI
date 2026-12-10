package com.sarkarifit.recommendation.controller;

import com.sarkarifit.common.security.AuthenticatedUser;
import com.sarkarifit.config.OpenApiConfig;
import com.sarkarifit.eligibility.model.EligibilityDecision.Status;
import com.sarkarifit.recommendation.model.EligibilityScenario;
import com.sarkarifit.recommendation.model.EligibilityScenarioRequest;
import com.sarkarifit.recommendation.model.RecommendationFilter;
import com.sarkarifit.recommendation.model.Recommendations;
import com.sarkarifit.recommendation.service.EligibilityScenarioService;
import com.sarkarifit.recommendation.service.RecommendationService;
import com.sarkarifit.recruitment.entity.ApplicationStatus;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Recommendations and eligibility scenarios")
public class RecommendationController {

    private final RecommendationService recommendations;
    private final EligibilityScenarioService scenarios;

    public RecommendationController(RecommendationService recommendations, EligibilityScenarioService scenarios) {
        this.recommendations = recommendations;
        this.scenarios = scenarios;
    }

    @GetMapping("/api/v1/jobs/recommended")
    public ResponseEntity<Recommendations> recommend(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(required = false) @Size(max = 40) String organization,
            @RequestParam(required = false) @Size(max = 100) String category,
            @RequestParam(required = false) @Size(max = 120) String location,
            @RequestParam(required = false) ApplicationStatus applicationStatus,
            @RequestParam(required = false) Status eligibilityStatus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var filter = new RecommendationFilter(organization, category, location, applicationStatus, eligibilityStatus);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(recommendations.recommend(
                user.userId(), filter, PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 50))));
    }

    @PostMapping("/api/v1/eligibility/scenarios")
    public ResponseEntity<EligibilityScenario> scenario(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody EligibilityScenarioRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(scenarios.evaluate(user.userId(), request));
    }
}
