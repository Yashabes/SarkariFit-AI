package com.sarkarifit.recruitment.controller;

import com.sarkarifit.common.api.PageResponse;
import com.sarkarifit.recruitment.dto.JobPostData;
import com.sarkarifit.recruitment.entity.ApplicationStatus;
import com.sarkarifit.recruitment.service.RecruitmentCatalog;
import com.sarkarifit.recruitment.service.RecruitmentSearch;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/jobs")
@Tag(name = "Public job catalog")
public class JobCatalogController {

    private final RecruitmentCatalog catalog;

    public JobCatalogController(RecruitmentCatalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    public PageResponse<JobPostData.Response> search(
            @RequestParam(required = false) @Size(max = 150) String q,
            @RequestParam(required = false) @Size(max = 40) String organization,
            @RequestParam(required = false) @Size(max = 100) String category,
            @RequestParam(required = false) @Size(max = 120) String location,
            @RequestParam(required = false) ApplicationStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Sort sort = Sort.by(Sort.Order.desc("recruitment.publishedAt"), Sort.Order.asc("id"));
        PageRequest pagination = PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100), sort);
        return catalog.search(new RecruitmentSearch(q, organization, category, location, status), pagination);
    }

    @GetMapping("/{id}")
    public JobPostData.Response detail(@PathVariable UUID id) {
        return catalog.publicPost(id);
    }
}
