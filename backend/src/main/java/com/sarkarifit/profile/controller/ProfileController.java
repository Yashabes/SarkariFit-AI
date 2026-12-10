package com.sarkarifit.profile.controller;

import com.sarkarifit.common.security.AuthenticatedUser;
import com.sarkarifit.config.OpenApiConfig;
import com.sarkarifit.profile.dto.ProfileResponse;
import com.sarkarifit.profile.dto.UpdateProfileRequest;
import com.sarkarifit.profile.service.ProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for reading and updating the authenticated candidate's profile.
 */
@RestController
@RequestMapping("/api/v1/profile")
@Tag(name = "Candidate Profile", description = "Candidate profile and completeness endpoints")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    @Operation(summary = "Get current candidate profile and completeness status")
    public ProfileResponse getProfile(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return profileService.getProfile(currentUser.userId());
    }

    @PatchMapping
    @Operation(summary = "Partially update candidate profile and increment profile version")
    public ProfileResponse updateProfile(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody UpdateProfileRequest request) {
        return profileService.updateProfile(currentUser.userId(), request);
    }
}
