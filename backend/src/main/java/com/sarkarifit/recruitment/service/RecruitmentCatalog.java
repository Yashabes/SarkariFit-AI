package com.sarkarifit.recruitment.service;

import com.sarkarifit.notification.NotificationOutbox;
import com.sarkarifit.common.api.PageResponse;
import com.sarkarifit.common.exception.BusinessValidationException;
import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.recruitment.dto.JobPostData;
import com.sarkarifit.recruitment.dto.OrganizationData;
import com.sarkarifit.recruitment.dto.RecruitmentData;
import com.sarkarifit.recruitment.dto.RecruitmentSourceData;
import com.sarkarifit.recruitment.entity.JobPost;
import com.sarkarifit.recruitment.entity.Organization;
import com.sarkarifit.recruitment.entity.Recruitment;
import com.sarkarifit.recruitment.entity.RecruitmentSource;
import com.sarkarifit.recruitment.repository.CatalogReviewRepository;
import com.sarkarifit.recruitment.repository.JobPostRepository;
import com.sarkarifit.recruitment.repository.OrganizationRepository;
import com.sarkarifit.recruitment.repository.RecruitmentRepository;
import com.sarkarifit.recruitment.repository.RecruitmentSourceRepository;
import java.net.URI;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class RecruitmentCatalog {

    private static final ZoneId APPLICATION_ZONE = ZoneId.of("Asia/Kolkata");

    private final OrganizationRepository organizations;
    private final RecruitmentSourceRepository sources;
    private final RecruitmentRepository recruitments;
    private final JobPostRepository posts;
    private final Clock clock;
    private final NotificationOutbox outbox;
    private final CatalogReviewRepository publicationReview;

    public RecruitmentCatalog(OrganizationRepository organizations, RecruitmentSourceRepository sources,
            RecruitmentRepository recruitments, JobPostRepository posts, Clock clock,
            CatalogReviewRepository publicationReview, NotificationOutbox outbox) {
        this.outbox = outbox;
        this.organizations = organizations;
        this.sources = sources;
        this.recruitments = recruitments;
        this.posts = posts;
        this.clock = clock;
        this.publicationReview = publicationReview;
    }

    public PageResponse<JobPostData.Response> search(RecruitmentSearch search, Pageable page) {
        LocalDate today = applicationDate();
        return PageResponse.from(posts.findAll(search.publishedPosts(today), page)
                .map(post -> JobPostData.Response.from(post, today)));
    }

    public JobPostData.Response publicPost(UUID id) {
        return posts.findByIdAndRecruitmentPublishedAtIsNotNull(id)
                .map(post -> JobPostData.Response.from(post, applicationDate()))
                .orElseThrow(() -> missing("Job post"));
    }

    public PageResponse<OrganizationData.Response> organizations(Pageable page) {
        return PageResponse.from(organizations.findAll(page).map(OrganizationData.Response::from));
    }

    public OrganizationData.Response organizationDetails(UUID id) {
        return OrganizationData.Response.from(organization(id));
    }

    @Transactional
    public OrganizationData.Response createOrganization(OrganizationData.Request request) {
        Organization organization = new Organization(code(request.code()), request.name().strip(),
                officialUrl(request.websiteUrl()));
        return OrganizationData.Response.from(persist(() -> organizations.saveAndFlush(organization),
                "The organization code is already in use."));
    }

    @Transactional
    public OrganizationData.Response updateOrganization(UUID id, OrganizationData.Request request) {
        Organization organization = organization(id);
        organization.update(code(request.code()), request.name().strip(), officialUrl(request.websiteUrl()));
        return OrganizationData.Response.from(persist(() -> organizations.saveAndFlush(organization),
                "The organization code is already in use."));
    }

    @Transactional
    public void deleteOrganization(UUID id) {
        organizations.delete(organization(id));
        flushDelete(organizations::flush, "The organization still has recruitment notices or sources.");
    }

    public PageResponse<RecruitmentSourceData.Response> sources(Pageable page) {
        return PageResponse.from(sources.findAll(page).map(RecruitmentSourceData.Response::from));
    }

    public RecruitmentSourceData.Response sourceDetails(UUID id) {
        return RecruitmentSourceData.Response.from(source(id));
    }

    @Transactional
    public RecruitmentSourceData.Response createSource(RecruitmentSourceData.Request request) {
        RecruitmentSource source = new RecruitmentSource(organization(request.organizationId()),
                request.name().strip(), officialUrl(request.sourceUrl()));
        return RecruitmentSourceData.Response.from(persist(() -> sources.saveAndFlush(source),
                "This organization already has the source URL."));
    }

    @Transactional
    public RecruitmentSourceData.Response updateSource(UUID id, RecruitmentSourceData.Request request) {
        RecruitmentSource source = source(id);
        requireSameParent(source.getOrganization().getId(), request.organizationId(), "organization");
        source.update(request.name().strip(), officialUrl(request.sourceUrl()));
        return RecruitmentSourceData.Response.from(persist(() -> sources.saveAndFlush(source),
                "This organization already has the source URL."));
    }

    @Transactional
    public void deleteSource(UUID id) {
        sources.delete(source(id));
        flushDelete(sources::flush, "The source is still linked to recruitment notices.");
    }

    public PageResponse<RecruitmentData.Response> recruitments(Pageable page) {
        return PageResponse.from(recruitments.findAll(page).map(RecruitmentData.Response::from));
    }

    public RecruitmentData.Response recruitmentDetails(UUID id) {
        return RecruitmentData.Response.from(recruitments.findById(id).orElseThrow(() -> missing("Recruitment")));
    }

    @Transactional
    public RecruitmentData.Response createRecruitment(RecruitmentData.Request request) {
        Organization organization = organization(request.organizationId());
        Recruitment recruitment = new Recruitment(organization, sourceFor(request.sourceId(), organization.getId()),
                request.noticeNumber().strip(), request.title().strip(), officialUrl(request.officialNoticeUrl()),
                request.noticeDate());
        return saveRecruitment(recruitment);
    }

    @Transactional
    public RecruitmentData.Response updateRecruitment(UUID id, RecruitmentData.Request request) {
        Recruitment recruitment = draft(id);
        requireSameParent(recruitment.getOrganization().getId(), request.organizationId(), "organization");
        recruitment.update(sourceFor(request.sourceId(), request.organizationId()), request.noticeNumber().strip(),
                request.title().strip(), officialUrl(request.officialNoticeUrl()), request.noticeDate());
        return saveRecruitment(recruitment);
    }

    @Transactional
    public void deleteRecruitment(UUID id) {
        recruitments.delete(draft(id));
        flushDelete(recruitments::flush, "The recruitment still has official documents.");
    }

    @Transactional
    public RecruitmentData.Response publish(UUID id) {
        return publishVersion(id, false);
    }

    @Transactional
    public RecruitmentData.Response publishVersion(UUID id, boolean amendment) {
        Recruitment recruitment = lockedRecruitment(id);
        if (recruitment.getPublishedAt() == null) {
            if (!posts.existsByRecruitmentId(id)) {
                throw new BusinessValidationException("Add at least one post before publishing a recruitment.");
            }
            publicationReview.requirePublishableVersion(id);
            publicationReview.requireApprovedIfDocumentLinked(id);
            recruitment.publish(clock.instant());
            recruitments.flush();
            outbox.published(id, amendment);
        }
        return RecruitmentData.Response.from(recruitment);
    }

    @Transactional
    public RecruitmentData.Response unpublish(UUID id) {
        Recruitment recruitment = lockedRecruitment(id);
        recruitment.unpublish();
        return RecruitmentData.Response.from(recruitment);
    }

    public PageResponse<JobPostData.Response> posts(UUID recruitmentId, Pageable page) {
        Specification<JobPost> filter = (post, query, cb) -> recruitmentId == null
                ? cb.conjunction() : cb.equal(post.get("recruitment").get("id"), recruitmentId);
        LocalDate today = applicationDate();
        return PageResponse.from(posts.findAll(filter, page).map(post -> JobPostData.Response.from(post, today)));
    }

    public JobPostData.Response postDetails(UUID id) {
        return JobPostData.Response.from(post(id), applicationDate());
    }

    @Transactional
    public JobPostData.Response createPost(JobPostData.Request request) {
        Recruitment recruitment = draft(request.recruitmentId());
        validatePost(request);
        JobPost post = new JobPost(recruitment, code(request.code()), request.title().strip(),
                request.category().strip(), optionalText(request.location()), request.vacancyCount(),
                optionalUrl(request.officialApplicationUrl()), request.opensOn(), request.closesOn(),
                request.eligibilityRules() == null ? null : request.eligibilityRules().toEntity());
        return savePost(post);
    }

    @Transactional
    public JobPostData.Response updatePost(UUID id, JobPostData.Request request) {
        UUID recruitmentId = lockPostParent(id);
        requireSameParent(recruitmentId, request.recruitmentId(), "recruitment");
        JobPost post = post(id);
        validatePost(request);
        post.update(code(request.code()), request.title().strip(), request.category().strip(),
                optionalText(request.location()), request.vacancyCount(), optionalUrl(request.officialApplicationUrl()),
                request.opensOn(), request.closesOn(),
                request.eligibilityRules() == null ? null : request.eligibilityRules().toEntity());
        return savePost(post);
    }

    @Transactional
    public void deletePost(UUID id) {
        lockPostParent(id);
        posts.delete(post(id));
    }

    private void validatePost(JobPostData.Request request) {
        if (request.opensOn() != null && request.closesOn() != null
                && request.opensOn().isAfter(request.closesOn())) {
            throw new BusinessValidationException("The application opening date must be on or before the closing date.");
        }
        JobPostData.Rules rules = request.eligibilityRules();
        if (rules == null) {
            return;
        }
        if ((rules.minimumAge() != null || rules.maximumAge() != null) && rules.ageCutoffDate() == null) {
            throw new BusinessValidationException("An official age cutoff date is required when age limits are supplied.");
        }
        if (rules.minimumAge() != null && rules.maximumAge() != null && rules.minimumAge() > rules.maximumAge()) {
            throw new BusinessValidationException("Minimum age must be at most the maximum age.");
        }
    }

    private RecruitmentData.Response saveRecruitment(Recruitment recruitment) {
        return RecruitmentData.Response.from(persist(() -> recruitments.saveAndFlush(recruitment),
                "The notice number is already in use for this organization, or the selected reference changed."));
    }

    private JobPostData.Response savePost(JobPost post) {
        return JobPostData.Response.from(persist(() -> posts.saveAndFlush(post),
                "The post code is already in use for this recruitment."), applicationDate());
    }

    private Recruitment draft(UUID id) {
        Recruitment recruitment = lockedRecruitment(id);
        if (recruitment.getPublishedAt() != null) {
            throw new ConflictException("Unpublish this recruitment before changing its notice or posts.");
        }
        return recruitment;
    }

    private UUID lockPostParent(UUID id) {
        UUID parent = posts.findRecruitmentId(id).orElseThrow(() -> missing("Job post"));
        draft(parent);
        return parent;
    }

    private Recruitment lockedRecruitment(UUID id) {
        return recruitments.lockById(id).orElseThrow(() -> missing("Recruitment"));
    }

    private Organization organization(UUID id) {
        return organizations.findById(id).orElseThrow(() -> missing("Organization"));
    }

    private RecruitmentSource source(UUID id) {
        return sources.findById(id).orElseThrow(() -> missing("Recruitment source"));
    }

    private RecruitmentSource sourceFor(UUID sourceId, UUID organizationId) {
        if (sourceId == null) {
            return null;
        }
        RecruitmentSource source = source(sourceId);
        requireSameParent(source.getOrganization().getId(), organizationId, "organization");
        return source;
    }

    private JobPost post(UUID id) {
        return posts.findById(id).orElseThrow(() -> missing("Job post"));
    }

    private LocalDate applicationDate() {
        return LocalDate.now(clock.withZone(APPLICATION_ZONE));
    }

    private static ResourceNotFoundException missing(String resource) {
        return new ResourceNotFoundException(resource + " was not found.");
    }

    private static void requireSameParent(UUID existingId, UUID requestedId, String parent) {
        if (!existingId.equals(requestedId)) {
            throw new BusinessValidationException("The resource must belong to the selected " + parent + ".");
        }
    }

    private static String code(String value) {
        return value.strip().toUpperCase(Locale.ROOT);
    }

    private static String optionalText(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String optionalUrl(String value) {
        return optionalText(value) == null ? null : officialUrl(value);
    }

    private static String officialUrl(String value) {
        try {
            URI uri = URI.create(value.strip());
            if (uri.getHost() != null && uri.getUserInfo() == null
                    && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
                return uri.toString();
            }
        } catch (IllegalArgumentException ignored) {
            // Return the same validation error for malformed and unsupported URLs.
        }
        throw new BusinessValidationException("Official links must be absolute HTTP or HTTPS URLs without credentials.");
    }

    private static <T> T persist(Supplier<T> operation, String conflict) {
        try {
            return operation.get();
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(conflict);
        }
    }

    private static void flushDelete(Runnable flush, String conflict) {
        persist(() -> {
            flush.run();
            return null;
        }, conflict);
    }
}
