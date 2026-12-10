package com.sarkarifit.profile.controller;

import com.sarkarifit.common.api.PageResponse;
import com.sarkarifit.common.security.AuthenticatedUser;
import com.sarkarifit.config.OpenApiConfig;
import com.sarkarifit.profile.dto.QualificationRequest;
import com.sarkarifit.profile.dto.QualificationResponse;
import com.sarkarifit.profile.service.QualificationService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/profile/qualifications")
@Tag(name = "Candidate qualifications")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class QualificationController {

    private final QualificationService service;

    public QualificationController(QualificationService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<QualificationResponse> list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.listForUser(user.userId(), PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public QualificationResponse create(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody QualificationRequest request) {
        return service.create(user.userId(), request);
    }

    @GetMapping("/{id}")
    public QualificationResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.getForUser(user.userId(), id);
    }

    @PutMapping("/{id}")
    public QualificationResponse update(
            @AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody QualificationRequest request) {
        return service.update(user.userId(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        service.delete(user.userId(), id);
    }
}
