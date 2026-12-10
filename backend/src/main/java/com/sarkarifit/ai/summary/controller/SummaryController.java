package com.sarkarifit.ai.summary.controller;

import com.sarkarifit.ai.summary.model.Summary.Request;
import com.sarkarifit.ai.summary.model.Summary.State;
import com.sarkarifit.ai.summary.model.Summary.View;
import com.sarkarifit.ai.summary.service.SummaryService;
import com.sarkarifit.common.security.AuthenticatedUser;
import com.sarkarifit.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Document summaries")
public class SummaryController {

    private static final String DOCUMENTS = "/api/v1/documents";
    private static final String OFFICIAL = "/api/v1/admin/documents";
    private static final String SUMMARIES = "/{documentId}/summaries";

    private final SummaryService summaries;

    public SummaryController(SummaryService summaries) {
        this.summaries = summaries;
    }

    @PostMapping(DOCUMENTS + SUMMARIES)
    public ResponseEntity<View> request(@PathVariable UUID documentId, @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody Request input) {
        return accepted(DOCUMENTS, summaries.request(documentId, user.userId(), false, input));
    }

    @GetMapping(DOCUMENTS + SUMMARIES + "/{summaryId}")
    public ResponseEntity<View> read(@PathVariable UUID documentId, @PathVariable UUID summaryId,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(summaries.read(documentId, summaryId, user.userId(), false));
    }

    @PostMapping(OFFICIAL + SUMMARIES)
    public ResponseEntity<View> requestOfficial(@PathVariable UUID documentId, @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody Request input) {
        return accepted(OFFICIAL, summaries.request(documentId, user.userId(), true, input));
    }

    @GetMapping(OFFICIAL + SUMMARIES + "/{summaryId}")
    public ResponseEntity<View> readOfficial(@PathVariable UUID documentId, @PathVariable UUID summaryId,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(summaries.read(documentId, summaryId, user.userId(), true));
    }

    private static ResponseEntity<View> accepted(String base, View view) {
        boolean active = view.state() == State.PENDING || view.state() == State.PROCESSING;
        return ResponseEntity.status(active ? HttpStatus.ACCEPTED : HttpStatus.OK)
                .location(URI.create(base + "/" + view.documentId() + "/summaries/" + view.id()))
                .cacheControl(CacheControl.noStore()).body(view);
    }
}
