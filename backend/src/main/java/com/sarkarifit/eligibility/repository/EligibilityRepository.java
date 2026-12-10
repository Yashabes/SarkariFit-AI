package com.sarkarifit.eligibility.repository;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.eligibility.model.EligibilityDecision;
import com.sarkarifit.eligibility.model.EligibilityPolicy;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class EligibilityRepository {

    private static final String SNAPSHOTS = """
            SELECT p.id, p.opens_on, p.closes_on, v.data::text,
                   encode(digest(v.data::text, 'sha256'), 'hex') AS version
            FROM job_posts p JOIN recruitments r ON r.id = p.recruitment_id
            LEFT JOIN eligibility_rules e ON e.post_id = p.id
            LEFT JOIN post_eligibility_policies policy ON policy.post_id = p.id
            LEFT JOIN documents doc ON doc.id = policy.source_document_id
            CROSS JOIN LATERAL (SELECT jsonb_build_object(
                'engine', '0.7.0',
                'policy', policy.policy,
                'baseline', to_jsonb(e),
                'sourceDocumentId', policy.source_document_id,
                'url', COALESCE(doc.official_url, r.official_notice_url),
                'latestDocumentId', (SELECT id FROM documents WHERE recruitment_id = r.id AND scope = 'OFFICIAL'
                   ORDER BY created_at DESC, id DESC LIMIT 1)
            ) AS data) v
            """;

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    public EligibilityRepository(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public Optional<UUID> recruitmentForPost(UUID postId) {
        return jdbc.sql("SELECT recruitment_id FROM job_posts WHERE id = :id")
                .param("id", postId).query(UUID.class).optional();
    }

    public boolean lockPublishedRecruitment(UUID postId) {
        return jdbc.sql("""
                SELECT r.id FROM job_posts p JOIN recruitments r ON r.id = p.recruitment_id
                WHERE p.id = :id AND r.published_at IS NOT NULL FOR SHARE OF r
                """).param("id", postId).query(UUID.class).optional().isPresent();
    }

    public Optional<PostSnapshot> find(UUID postId, boolean publishedOnly) {
        return jdbc.sql(SNAPSHOTS + " WHERE p.id = :id AND (:publishedOnly = false OR r.published_at IS NOT NULL)")
                .param("id", postId).param("publishedOnly", publishedOnly).query(this::mapSnapshot)
                .optional().map(PublishedSnapshot::snapshot);
    }

    public Map<UUID, PostSnapshot> findPublished(List<UUID> postIds) {
        if (postIds.isEmpty()) {
            return Map.of();
        }
        return jdbc.sql(SNAPSHOTS + " WHERE p.id IN (:ids) AND r.published_at IS NOT NULL")
                .param("ids", postIds).query(this::mapSnapshot).list().stream()
                .collect(Collectors.toMap(PublishedSnapshot::postId, PublishedSnapshot::snapshot));
    }

    private PublishedSnapshot mapSnapshot(java.sql.ResultSet row, int index) throws java.sql.SQLException {
        return new PublishedSnapshot(row.getObject("id", UUID.class),
                new PostSnapshot(row.getObject("opens_on", LocalDate.class),
                        row.getObject("closes_on", LocalDate.class), row.getString("version"), read(row.getString("data"))));
    }

    private record PublishedSnapshot(UUID postId, PostSnapshot snapshot) {}

    public String sourcePage(UUID documentId, int page) {
        return jdbc.sql("""
                SELECT extracted_text FROM document_pages
                WHERE document_id = :id AND page_number = :page AND ocr_required = false
                """).param("id", documentId).param("page", page).query(String.class).optional().orElse(null);
    }

    public void savePolicy(UUID postId, UUID sourceDocumentId, EligibilityPolicy policy) {
        jdbc.sql("""
                INSERT INTO post_eligibility_policies (post_id, source_document_id, policy)
                VALUES (:post, :document, CAST(:policy AS jsonb))
                ON CONFLICT (post_id) DO UPDATE SET policy = EXCLUDED.policy,
                    source_document_id = EXCLUDED.source_document_id, updated_at = clock_timestamp()
                """).param("post", postId).param("document", sourceDocumentId)
                .param("policy", write(policy)).update();
    }

    public void deletePolicy(UUID postId) {
        jdbc.sql("DELETE FROM post_eligibility_policies WHERE post_id = :id").param("id", postId).update();
    }

    public void saveResult(UUID userId, EligibilityDecision result) {
        jdbc.sql("""
                INSERT INTO eligibility_results (user_id, post_id, profile_version, rule_version,
                    evaluated_at, status, rule_results)
                VALUES (:user, :post, :profile, :version, :evaluated, :status, CAST(:results AS jsonb))
                ON CONFLICT (user_id, post_id) DO UPDATE SET profile_version = EXCLUDED.profile_version,
                    rule_version = EXCLUDED.rule_version, evaluated_at = EXCLUDED.evaluated_at,
                    status = EXCLUDED.status, rule_results = EXCLUDED.rule_results
                """).param("user", userId).param("post", result.postId()).param("profile", result.profileVersion())
                .param("version", result.ruleVersion()).param("evaluated", result.evaluatedAt().atOffset(ZoneOffset.UTC))
                .param("status", result.status().name()).param("results", write(result)).update();
    }

    private JsonNode read(String json) {
        try {
            return mapper.readTree(json);
        } catch (IOException ex) {
            throw new IllegalStateException("Stored eligibility snapshot could not be read.", ex);
        }
    }

    private String write(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (IOException ex) {
            throw new IllegalStateException("Eligibility data could not be serialized.", ex);
        }
    }

    public record PostSnapshot(LocalDate opensOn, LocalDate closesOn, String version, JsonNode data) {
        public UUID sourceDocumentId() {
            return data.hasNonNull("sourceDocumentId") ? UUID.fromString(data.get("sourceDocumentId").asText()) : null;
        }
    }
}
