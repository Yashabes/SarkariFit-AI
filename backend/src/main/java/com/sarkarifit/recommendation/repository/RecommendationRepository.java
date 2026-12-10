package com.sarkarifit.recommendation.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.eligibility.model.EligibilityDecision;
import com.sarkarifit.recommendation.model.RecommendationFilter;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class RecommendationRepository {

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    public RecommendationRepository(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public List<ShortlistedPost> shortlist(UUID userId, RecommendationFilter filter, LocalDate today, int limit) {
        return jdbc.sql("""
                WITH saved AS (
                    SELECT id, technical_focus, willing_to_relocate
                    FROM job_preferences WHERE user_id = :user
                )
                SELECT p.id, p.title, o.code AS organization, p.category, p.location, p.opens_on, p.closes_on,
                       r.official_notice_url, p.official_application_url,
                       fit.organization_match, fit.category_match, fit.location_match, fit.focus_match,
                       fit.organization_match::integer + fit.category_match::integer
                           + fit.location_match::integer + fit.focus_match::integer AS score
                FROM job_posts p
                JOIN recruitments r ON r.id = p.recruitment_id
                JOIN organizations o ON o.id = r.organization_id
                LEFT JOIN saved s ON true
                CROSS JOIN LATERAL (SELECT
                    CASE WHEN p.opens_on > :today THEN 'UPCOMING'
                         WHEN p.closes_on < :today THEN 'CLOSED'
                         WHEN p.opens_on IS NULL OR p.closes_on IS NULL THEN 'UNKNOWN'
                         ELSE 'OPEN' END AS application_status,
                    EXISTS (SELECT 1 FROM job_preference_organizations v WHERE v.job_preference_id = s.id
                        AND lower(v.organization_code) = lower(o.code)) AS organization_match,
                    EXISTS (SELECT 1 FROM job_preference_categories v WHERE v.job_preference_id = s.id
                        AND lower(v.category_name) = lower(p.category)) AS category_match,
                    EXISTS (SELECT 1 FROM job_preference_locations v WHERE v.job_preference_id = s.id
                        AND lower(v.location_name) = lower(p.location)) AS location_match,
                    COALESCE(s.technical_focus <> 'ANY' AND s.technical_focus =
                        upper(translate(btrim(p.category), '- ', '__')), false) AS focus_match
                ) fit
                WHERE r.published_at IS NOT NULL
                  AND (CASE WHEN :application IS NULL THEN fit.application_status <> 'CLOSED'
                            ELSE fit.application_status = :application END)
                  AND (:organization IS NULL OR lower(o.code) = lower(:organization))
                  AND (:category IS NULL OR lower(p.category) = lower(:category))
                  AND (:location IS NULL OR lower(p.location) = lower(:location))
                  AND (COALESCE(s.willing_to_relocate, true) OR fit.location_match OR NOT EXISTS
                       (SELECT 1 FROM job_preference_locations v WHERE v.job_preference_id = s.id))
                ORDER BY score DESC, p.closes_on NULLS LAST, p.id
                LIMIT :limit FOR SHARE OF r
                """).param("user", userId).param("today", today)
                .param("application", filter.applicationStatus() == null ? null : filter.applicationStatus().name(), Types.VARCHAR)
                .param("organization", normalize(filter.organization()), Types.VARCHAR)
                .param("category", normalize(filter.category()), Types.VARCHAR)
                .param("location", normalize(filter.location()), Types.VARCHAR)
                .param("limit", limit)
                .query((row, index) -> {
                    var reasons = new ArrayList<String>(4);
                    if (row.getBoolean("organization_match")) {
                        reasons.add("PREFERRED_ORGANIZATION");
                    }
                    if (row.getBoolean("category_match")) {
                        reasons.add("PREFERRED_CATEGORY");
                    }
                    if (row.getBoolean("location_match")) {
                        reasons.add("PREFERRED_LOCATION");
                    }
                    if (row.getBoolean("focus_match")) {
                        reasons.add("TECHNICAL_FOCUS");
                    }
                    return new ShortlistedPost(row.getObject("id", UUID.class), row.getString("title"),
                            row.getString("organization"), row.getString("category"), row.getString("location"),
                            row.getObject("opens_on", LocalDate.class), row.getObject("closes_on", LocalDate.class),
                            row.getString("official_notice_url"), row.getString("official_application_url"), List.copyOf(reasons));
                }).list();
    }

    public boolean needsLocationPreference(UUID userId) {
        return jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM job_preferences p
                    WHERE p.user_id = :user AND NOT p.willing_to_relocate AND NOT EXISTS (
                        SELECT 1 FROM job_preference_locations v WHERE v.job_preference_id = p.id
                    )
                )
                """).param("user", userId).query(Boolean.class).single();
    }

    public Map<UUID, EligibilityDecision> cached(UUID userId, Long profileVersion, LocalDate today, List<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return jdbc.sql("""
                SELECT decision::text FROM job_matches
                WHERE user_id = :user AND profile_version IS NOT DISTINCT FROM :version
                  AND matched_on = :today AND post_id IN (:ids)
                """).param("user", userId).param("version", profileVersion, Types.BIGINT)
                .param("today", today).param("ids", ids)
                .query((row, index) -> readDecision(row.getString(1))).list().stream()
                .collect(Collectors.toMap(EligibilityDecision::postId, Function.identity()));
    }

    public void save(UUID userId, Long profileVersion, LocalDate today, List<EligibilityDecision> decisions) {
        if (decisions.isEmpty()) {
            return;
        }
        jdbc.sql("""
                INSERT INTO job_matches (user_id, post_id, profile_version, rule_version, matched_on, decision)
                SELECT :user, entry."postId", :version, entry."ruleVersion", :today, entry.decision
                FROM jsonb_to_recordset(CAST(:entries AS jsonb)) AS entry("postId" uuid, "ruleVersion" text, decision jsonb)
                ON CONFLICT (user_id, post_id) DO UPDATE SET profile_version = EXCLUDED.profile_version,
                    rule_version = EXCLUDED.rule_version, matched_on = EXCLUDED.matched_on, decision = EXCLUDED.decision
                """).param("user", userId).param("version", profileVersion, Types.BIGINT).param("today", today)
                .param("entries", write(decisions.stream().map(decision ->
                        new CacheEntry(decision.postId(), decision.ruleVersion(), decision)).toList())).update();
    }

    public void removePreviousDays(UUID userId, LocalDate today) {
        jdbc.sql("DELETE FROM job_matches WHERE user_id = :user AND matched_on < :today")
                .param("user", userId).param("today", today).update();
    }

    public void invalidateOlderProfiles(UUID userId, long version) {
        jdbc.sql("""
                DELETE FROM job_matches
                WHERE user_id = :user AND (profile_version IS NULL OR profile_version < :version)
                """).param("user", userId).param("version", version).update();
    }

    private EligibilityDecision readDecision(String json) {
        try {
            return mapper.readValue(json, EligibilityDecision.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored recommendation decision could not be read.", ex);
        }
    }

    private String write(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Recommendation decisions could not be serialized.", ex);
        }
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private record CacheEntry(UUID postId, String ruleVersion, EligibilityDecision decision) {}

    public record ShortlistedPost(UUID postId, String title, String organization, String category, String location,
            LocalDate opensOn, LocalDate closesOn, String officialNoticeUrl, String officialApplicationUrl,
            List<String> matchedPreferences) {}
}
