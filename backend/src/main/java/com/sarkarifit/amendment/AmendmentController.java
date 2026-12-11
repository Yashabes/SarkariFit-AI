package com.sarkarifit.amendment;

import com.fasterxml.jackson.databind.JsonNode;
import com.sarkarifit.common.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.IOException;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/amendments")
public class AmendmentController {
    public record Link(@NotNull UUID noticeId, @NotNull UUID recruitmentId, @NotBlank @Size(max=1000) String reason) {}
    public record Activation(@NotBlank @Pattern(regexp="[0-9a-f]{64}") String catalogFingerprint,
            @NotBlank @Size(max=1000) String reason) {}

    private final AmendmentService amendments;

    public AmendmentController(AmendmentService amendments) {
        this.amendments = amendments;
    }

    @PostMapping
    public JsonNode link(@Valid @RequestBody Link request, @AuthenticationPrincipal AuthenticatedUser admin) throws IOException {
        return amendments.link(request.noticeId(), request.recruitmentId(), admin.userId(), request.reason());
    }

    @GetMapping("/{id}")
    public JsonNode details(@PathVariable UUID id) {
        return amendments.details(id);
    }

    @PostMapping("/{id}/activate")
    public JsonNode activate(@PathVariable UUID id, @Valid @RequestBody Activation request,
            @AuthenticationPrincipal AuthenticatedUser admin) {
        return amendments.activate(id, admin.userId(), request.reason(), request.catalogFingerprint());
    }
}
