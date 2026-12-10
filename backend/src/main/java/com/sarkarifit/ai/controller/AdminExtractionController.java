package com.sarkarifit.ai.controller;

import com.sarkarifit.ai.dto.ExtractionReview;
import com.sarkarifit.ai.dto.ExtractionRun;
import com.sarkarifit.ai.service.ExtractionService;
import com.sarkarifit.common.api.PageResponse;
import com.sarkarifit.common.security.AuthenticatedUser;
import com.sarkarifit.config.OpenApiConfig;
import com.sarkarifit.recruitment.repository.CatalogReviewRepository.Snapshot;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/extractions")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Official recruitment extraction and review")
public class AdminExtractionController {

    private final ExtractionService extractions;

    public AdminExtractionController(ExtractionService extractions) {
        this.extractions = extractions;
    }

    @PostMapping
    public ResponseEntity<Accepted> request(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody Request request) {
        UUID id = extractions.request(request.documentId(), user.userId());
        String statusUrl = "/api/v1/admin/extractions/" + id;
        return ResponseEntity.accepted().location(URI.create(statusUrl)).body(new Accepted(id, statusUrl));
    }

    @GetMapping
    public PageResponse<ExtractionRun> list(@RequestParam UUID documentId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return extractions.list(documentId, PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100)));
    }

    @GetMapping("/{id}")
    public ExtractionRun get(@PathVariable UUID id) {
        return extractions.get(id);
    }

    @GetMapping("/{id}/catalog")
    public Snapshot catalog(@PathVariable UUID id) {
        return extractions.currentCatalog(id);
    }

    @PostMapping("/{id}/review")
    public ExtractionRun review(@PathVariable UUID id, @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody ExtractionReview review) {
        return extractions.review(id, user.userId(), review);
    }

    public record Request(@NotNull UUID documentId) {}

    public record Accepted(UUID id, String statusUrl) {}
}
