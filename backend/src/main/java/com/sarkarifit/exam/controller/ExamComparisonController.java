package com.sarkarifit.exam.controller;

import com.sarkarifit.common.security.AuthenticatedUser;
import com.sarkarifit.config.OpenApiConfig;
import com.sarkarifit.exam.model.ExamComparison.*;
import com.sarkarifit.exam.service.ExamComparisonService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Exam comparison and preparation")
public class ExamComparisonController {

    private final ExamComparisonService exams;

    public ExamComparisonController(ExamComparisonService exams) {
        this.exams = exams;
    }

    @PostMapping("/api/v1/jobs/compare")
    public ResponseEntity<Comparison> compare(@Valid @RequestBody CompareRequest request) {
        return response(exams.compare(request));
    }

    @PostMapping("/api/v1/syllabus/compare")
    public ResponseEntity<SyllabusComparison> compareSyllabus(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody SyllabusRequest request) {
        return response(exams.compareSyllabus(user.userId(), request));
    }

    @PostMapping("/api/v1/syllabus/preparation")
    public ResponseEntity<Preparation> prepare(@Valid @RequestBody PreparationRequest request) {
        return response(exams.prepare(request));
    }

    private static <T> ResponseEntity<T> response(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
