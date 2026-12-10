package com.sarkarifit.recruitment.service;

import com.sarkarifit.recruitment.entity.ApplicationStatus;
import com.sarkarifit.recruitment.entity.JobPost;
import jakarta.persistence.criteria.Path;
import java.time.LocalDate;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public record RecruitmentSearch(
        String query, String organization, String category, String location, ApplicationStatus status) {

    public Specification<JobPost> publishedPosts(LocalDate today) {
        Specification<JobPost> filter = (post, queryDefinition, cb) ->
                cb.isNotNull(post.get("recruitment").get("publishedAt"));

        if (hasText(query)) {
            String term = "%" + query.strip().toLowerCase(Locale.ROOT)
                    .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            filter = filter.and((post, queryDefinition, cb) -> cb.or(
                    cb.like(cb.lower(post.get("title")), term, '!'),
                    cb.like(cb.lower(post.get("code")), term, '!'),
                    cb.like(cb.lower(post.get("recruitment").get("title")), term, '!'),
                    cb.like(cb.lower(post.get("recruitment").get("noticeNumber")), term, '!')));
        }
        if (hasText(organization)) {
            String code = organization.strip().toUpperCase(Locale.ROOT);
            filter = filter.and((post, queryDefinition, cb) ->
                    cb.equal(post.get("recruitment").get("organization").get("code"), code));
        }
        if (hasText(category)) {
            String value = category.strip().toLowerCase(Locale.ROOT);
            filter = filter.and((post, queryDefinition, cb) -> cb.equal(cb.lower(post.get("category")), value));
        }
        if (hasText(location)) {
            String value = location.strip().toLowerCase(Locale.ROOT);
            filter = filter.and((post, queryDefinition, cb) -> cb.equal(cb.lower(post.get("location")), value));
        }
        if (status != null) {
            filter = filter.and(applicationStatus(today));
        }
        return filter;
    }

    private Specification<JobPost> applicationStatus(LocalDate today) {
        return (post, query, cb) -> {
            Path<LocalDate> opens = post.get("opensOn");
            Path<LocalDate> closes = post.get("closesOn");
            return switch (status) {
                case UPCOMING -> cb.greaterThan(opens, today);
                case CLOSED -> cb.lessThan(closes, today);
                case OPEN -> cb.and(cb.lessThanOrEqualTo(opens, today), cb.greaterThanOrEqualTo(closes, today));
                case UNKNOWN -> cb.and(
                        cb.or(cb.isNull(opens), cb.isNull(closes)),
                        cb.or(cb.isNull(opens), cb.lessThanOrEqualTo(opens, today)),
                        cb.or(cb.isNull(closes), cb.greaterThanOrEqualTo(closes, today)));
            };
        };
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
