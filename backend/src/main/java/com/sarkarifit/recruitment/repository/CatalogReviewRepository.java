package com.sarkarifit.recruitment.repository;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CatalogReviewRepository {

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    public CatalogReviewRepository(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public Optional<UUID> latestOfficialDocument(UUID recruitmentId) {
        return jdbc.sql("""
                SELECT id FROM documents
                WHERE recruitment_id = :id AND scope = 'OFFICIAL'
                ORDER BY created_at DESC, id DESC LIMIT 1
                """).param("id", recruitmentId).query(UUID.class).optional();
    }

    public void lockRecruitment(UUID id) {
        jdbc.sql("SELECT id FROM recruitments WHERE id = :id FOR NO KEY UPDATE")
                .param("id", id).query(UUID.class).optional()
                .orElseThrow(() -> new ResourceNotFoundException("Recruitment was not found."));
    }

    public Snapshot snapshot(UUID recruitmentId) {
        return jdbc.sql("""
                WITH catalog AS (
                    SELECT jsonb_build_object(
                        'recruitment', to_jsonb(r) - 'published_at',
                        'organization', jsonb_build_object('id', o.id, 'code', o.code, 'name', o.name),
                        'posts', COALESCE((
                            SELECT jsonb_agg(to_jsonb(p) || jsonb_build_object('eligibility_rules', to_jsonb(e))
                                || CASE WHEN policy.post_id IS NULL THEN '{}'::jsonb ELSE
                                    jsonb_build_object('eligibility_policy', policy.policy,
                                        'eligibility_source_document_id', policy.source_document_id) END ORDER BY p.id)
                            FROM job_posts p LEFT JOIN eligibility_rules e ON e.post_id = p.id
                            LEFT JOIN post_eligibility_policies policy ON policy.post_id = p.id
                            WHERE p.recruitment_id = r.id
                        ), '[]'::jsonb)
                    ) AS data
                    FROM recruitments r JOIN organizations o ON o.id = r.organization_id
                    WHERE r.id = :id
                )
                SELECT data::text, encode(digest(data::text, 'sha256'), 'hex') FROM catalog
                """).param("id", recruitmentId)
                .query((row, index) -> readSnapshot(row.getString(1), row.getString(2))).optional()
                .orElseThrow(() -> new ResourceNotFoundException("Recruitment was not found."));
    }

    public Optional<JsonNode> priorVerifiedCatalog(UUID documentId) {
        return jdbc.sql("""
                SELECT before_catalog::text FROM recruitment_amendments
                WHERE revised_document=:document AND prior_document IS NOT NULL
                """).param("document", documentId).query((row,i) -> readSnapshot(row.getString(1), "").catalog()).optional();
    }

    public void requirePublishableVersion(UUID recruitmentId) {
        boolean blocked = jdbc.sql("""
                SELECT EXISTS(SELECT 1 FROM recruitment_amendments WHERE recruitment_id=:id
                    AND (activated_at IS NULL OR cancelled))
                """).param("id", recruitmentId).query(Boolean.class).single();
        if (blocked) {
            throw new ConflictException("Resolve the linked amendment before publishing this recruitment.");
        }
    }

    public void requireApprovedIfDocumentLinked(UUID recruitmentId) {
        latestOfficialDocument(recruitmentId).ifPresent(documentId -> {
            requireCurrentPolicyEvidence(recruitmentId, documentId);
            String fingerprint = snapshot(recruitmentId).fingerprint();
            boolean approved = jdbc.sql("""
                    SELECT state = 'APPROVED' AND catalog_fingerprint = :fingerprint
                    FROM extraction_runs WHERE document_id = :id ORDER BY created_at DESC, id DESC LIMIT 1
                    """).param("id", documentId).param("fingerprint", fingerprint)
                    .query(Boolean.class).optional().orElse(false);
            if (!approved) {
                throw new ConflictException("Approve the latest official document extraction against this catalog draft before publishing.");
            }
        });
    }

    private void requireCurrentPolicyEvidence(UUID recruitmentId, UUID documentId) {
        boolean stale = jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM post_eligibility_policies policy
                    JOIN job_posts post ON post.id = policy.post_id
                    WHERE post.recruitment_id = :recruitment
                      AND policy.source_document_id IS DISTINCT FROM :document
                      AND NOT EXISTS (
                        SELECT 1 FROM recruitment_amendments a, jsonb_array_elements(a.before_catalog->'posts') old
                        WHERE a.revised_document=:document AND a.prior_document IS NOT NULL
                          AND old->>'id'=post.id::text AND old->'eligibility_policy'=policy.policy
                          AND old->>'eligibility_source_document_id'=policy.source_document_id::text))
                """).param("recruitment", recruitmentId).param("document", documentId).query(Boolean.class).single();
        if (stale) {
            throw new ConflictException("Review the post eligibility policies against the latest official document.");
        }
    }

    private Snapshot readSnapshot(String json, String fingerprint) {
        try {
            return new Snapshot(fingerprint, mapper.readTree(json));
        } catch (IOException ex) {
            throw new IllegalStateException("Stored catalog snapshot is unreadable.", ex);
        }
    }

    public record Snapshot(String fingerprint, JsonNode catalog) {}
}
