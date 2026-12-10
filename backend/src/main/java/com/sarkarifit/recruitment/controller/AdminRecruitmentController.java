package com.sarkarifit.recruitment.controller;

import com.sarkarifit.common.api.PageResponse;
import com.sarkarifit.config.OpenApiConfig;
import com.sarkarifit.recruitment.dto.JobPostData;
import com.sarkarifit.recruitment.dto.OrganizationData;
import com.sarkarifit.recruitment.dto.RecruitmentData;
import com.sarkarifit.recruitment.dto.RecruitmentSourceData;
import com.sarkarifit.recruitment.service.RecruitmentCatalog;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Recruitment administration")
public class AdminRecruitmentController {

    private final RecruitmentCatalog catalog;

    public AdminRecruitmentController(RecruitmentCatalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/organizations")
    public PageResponse<OrganizationData.Response> organizations(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return catalog.organizations(pageRequest(page, size));
    }

    @GetMapping("/organizations/{id}")
    public OrganizationData.Response organization(@PathVariable UUID id) {
        return catalog.organizationDetails(id);
    }

    @PostMapping("/organizations")
    @ResponseStatus(HttpStatus.CREATED)
    public OrganizationData.Response createOrganization(@Valid @RequestBody OrganizationData.Request request) {
        return catalog.createOrganization(request);
    }

    @PutMapping("/organizations/{id}")
    public OrganizationData.Response updateOrganization(
            @PathVariable UUID id, @Valid @RequestBody OrganizationData.Request request) {
        return catalog.updateOrganization(id, request);
    }

    @DeleteMapping("/organizations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteOrganization(@PathVariable UUID id) {
        catalog.deleteOrganization(id);
    }

    @GetMapping("/sources")
    public PageResponse<RecruitmentSourceData.Response> sources(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return catalog.sources(pageRequest(page, size));
    }

    @GetMapping("/sources/{id}")
    public RecruitmentSourceData.Response source(@PathVariable UUID id) {
        return catalog.sourceDetails(id);
    }

    @PostMapping("/sources")
    @ResponseStatus(HttpStatus.CREATED)
    public RecruitmentSourceData.Response createSource(@Valid @RequestBody RecruitmentSourceData.Request request) {
        return catalog.createSource(request);
    }

    @PutMapping("/sources/{id}")
    public RecruitmentSourceData.Response updateSource(
            @PathVariable UUID id, @Valid @RequestBody RecruitmentSourceData.Request request) {
        return catalog.updateSource(id, request);
    }

    @DeleteMapping("/sources/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSource(@PathVariable UUID id) {
        catalog.deleteSource(id);
    }

    @GetMapping("/recruitments")
    public PageResponse<RecruitmentData.Response> recruitments(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return catalog.recruitments(pageRequest(page, size));
    }

    @GetMapping("/recruitments/{id}")
    public RecruitmentData.Response recruitment(@PathVariable UUID id) {
        return catalog.recruitmentDetails(id);
    }

    @PostMapping("/recruitments")
    @ResponseStatus(HttpStatus.CREATED)
    public RecruitmentData.Response createRecruitment(@Valid @RequestBody RecruitmentData.Request request) {
        return catalog.createRecruitment(request);
    }

    @PutMapping("/recruitments/{id}")
    public RecruitmentData.Response updateRecruitment(
            @PathVariable UUID id, @Valid @RequestBody RecruitmentData.Request request) {
        return catalog.updateRecruitment(id, request);
    }

    @DeleteMapping("/recruitments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRecruitment(@PathVariable UUID id) {
        catalog.deleteRecruitment(id);
    }

    @GetMapping("/posts")
    public PageResponse<JobPostData.Response> posts(
            @RequestParam(required = false) UUID recruitmentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return catalog.posts(recruitmentId, pageRequest(page, size));
    }

    @GetMapping("/posts/{id}")
    public JobPostData.Response post(@PathVariable UUID id) {
        return catalog.postDetails(id);
    }

    @PostMapping("/posts")
    @ResponseStatus(HttpStatus.CREATED)
    public JobPostData.Response createPost(@Valid @RequestBody JobPostData.Request request) {
        return catalog.createPost(request);
    }

    @PutMapping("/posts/{id}")
    public JobPostData.Response updatePost(
            @PathVariable UUID id, @Valid @RequestBody JobPostData.Request request) {
        return catalog.updatePost(id, request);
    }

    @DeleteMapping("/posts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePost(@PathVariable UUID id) {
        catalog.deletePost(id);
    }

    @PostMapping("/recruitments/{id}/publish")
    public RecruitmentData.Response publish(@PathVariable UUID id) {
        return catalog.publish(id);
    }

    @PostMapping("/recruitments/{id}/unpublish")
    public RecruitmentData.Response unpublish(@PathVariable UUID id) {
        return catalog.unpublish(id);
    }

    private static PageRequest pageRequest(int page, int size) {
        return PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100), Sort.by("id"));
    }
}
