package com.sarkarifit.document.controller;

import com.sarkarifit.common.security.AuthenticatedUser;
import com.sarkarifit.config.OpenApiConfig;
import com.sarkarifit.document.dto.DocumentAccepted;
import com.sarkarifit.document.dto.DocumentPage;
import com.sarkarifit.document.dto.DocumentStatus;
import com.sarkarifit.document.dto.DocumentView;
import com.sarkarifit.document.service.DocumentService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/documents")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Private documents")
public class DocumentController {

    private final DocumentService documents;

    public DocumentController(DocumentService documents) {
        this.documents = documents;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentAccepted> upload(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestPart("file") MultipartFile file) throws IOException {
        DocumentAccepted upload = documents.uploadPrivate(user.userId(), file);
        return ResponseEntity.accepted().location(URI.create(upload.statusUrl())).body(upload);
    }

    @GetMapping("/{id}")
    public DocumentView details(@PathVariable UUID id, @AuthenticationPrincipal AuthenticatedUser user) {
        return documents.details(id, user.userId());
    }

    @GetMapping("/{id}/status")
    public DocumentStatus status(@PathVariable UUID id, @AuthenticationPrincipal AuthenticatedUser user) {
        return documents.status(id, user.userId());
    }

    @GetMapping("/{id}/pages/{number}")
    public DocumentPage page(@PathVariable UUID id, @PathVariable int number,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return documents.page(id, user.userId(), number);
    }
}
