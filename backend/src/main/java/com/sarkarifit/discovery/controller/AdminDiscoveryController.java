package com.sarkarifit.discovery.controller;

import com.sarkarifit.common.api.PageResponse;
import com.sarkarifit.common.security.AuthenticatedUser;
import com.sarkarifit.config.OpenApiConfig;
import com.sarkarifit.discovery.DiscoverySettings;
import com.sarkarifit.discovery.adapter.RrbChandigarhAdapter;
import com.sarkarifit.discovery.adapter.SscNoticeBoardAdapter;
import com.sarkarifit.discovery.service.ManualDiscoveryIntake;
import java.time.LocalDate;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import com.sarkarifit.discovery.model.Discovery.*;
import com.sarkarifit.discovery.repository.DiscoveryNotices;
import com.sarkarifit.discovery.repository.DiscoveryRuns;
import com.sarkarifit.discovery.service.DiscoveryIntake;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Recruitment discovery")
public class AdminDiscoveryController {

    private final DiscoveryRuns runs;
    private final DiscoveryNotices notices;
    private final DiscoverySettings settings;
    private final RrbChandigarhAdapter rrb;
    private final DiscoveryIntake intake;
    private final SscNoticeBoardAdapter ssc;
    private final ManualDiscoveryIntake manual;

    public AdminDiscoveryController(DiscoveryRuns runs, DiscoveryNotices notices, DiscoverySettings settings,
            RrbChandigarhAdapter rrb, DiscoveryIntake intake, SscNoticeBoardAdapter ssc, ManualDiscoveryIntake manual) {
        this.runs = runs;
        this.notices = notices;
        this.settings = settings;
        this.rrb = rrb;
        this.intake = intake;
        this.ssc = ssc;
        this.manual = manual;
    }

    @GetMapping("/api/v1/admin/discovery/sources")
    public ResponseEntity<List<SourceStatus>> sources() {
        return response(List.of(runs.status(rrb.code(), settings.enabled(), rrb.listing().toString()),
                runs.status(ssc.code(), settings.enabled(), "https://ssc.gov.in/home/notice-board"),
                unavailable("UP_POLICE", "AUTOMATED_ACCESS_PROHIBITED", "https://uppbpb.gov.in/home/notice")));
    }

    @GetMapping("/api/v1/admin/discovery-runs")
    public ResponseEntity<PageResponse<Run>> runs(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return response(PageResponse.from(runs.recent(paging(page, size))));
    }

    @GetMapping("/api/v1/admin/discovery/notices")
    public ResponseEntity<PageResponse<Notice>> notices(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return response(PageResponse.from(notices.recent(paging(page, size))));
    }

    @GetMapping("/api/v1/admin/discovery/notices/{id}")
    public ResponseEntity<Notice> notice(@PathVariable UUID id) {
        return response(notices.get(id));
    }

    @PostMapping("/api/v1/admin/discovery/notices/{id}/import")
    public ResponseEntity<Notice> importDraft(@PathVariable UUID id, @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody ImportRequest request) throws IOException {
        return response(intake.importDraft(id, user.userId(), request));
    }

    @PostMapping("/api/v1/admin/discovery/notices/{id}/dismiss")
    public ResponseEntity<Notice> dismiss(@PathVariable UUID id, @AuthenticationPrincipal AuthenticatedUser user) {
        return response(intake.dismiss(id, user.userId()));
    }

    @PostMapping(value = "/api/v1/admin/discovery/notices/manual/{organization}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Notice> submitManual(@PathVariable String organization, @AuthenticationPrincipal AuthenticatedUser user,
            @RequestPart("file") MultipartFile file, @RequestParam String officialUrl, @RequestParam(required = false) String noticeNumber,
            @RequestParam String title, @RequestParam Kind kind, @RequestParam(required = false) LocalDate noticeDate,
            @RequestParam(required = false) String remarks)
            throws IOException {
        return response(manual.submit(organization, user.userId(), file, officialUrl, noticeNumber, title, kind, noticeDate, remarks));
    }

    @PostMapping("/api/v1/admin/discovery/notices/{id}/retry")
    public ResponseEntity<Notice> retry(@PathVariable UUID id) {
        return response(notices.retry(id));
    }

    private static SourceStatus unavailable(String code, String reason, String url) {
        return new SourceStatus(code, false, reason, url, null, null, null, null, 0);
    }

    private static PageRequest paging(int page, int size) {
        return PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100));
    }

    private static <T> ResponseEntity<T> response(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
