package com.sarkarifit.user.controller;

import com.sarkarifit.common.security.AuthenticatedUser;
import com.sarkarifit.config.OpenApiConfig;
import com.sarkarifit.user.dto.UserSummaryResponse;
import com.sarkarifit.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes the current authenticated user's account summary.
 */
@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "User", description = "Current authenticated user endpoints")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class MeController {

    private final UserService userService;

    public MeController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    @Operation(summary = "Get current authenticated user")
    public UserSummaryResponse getMe(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return userService.getUserSummary(currentUser.userId());
    }
}
