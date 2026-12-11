package com.sarkarifit.ai.rag.repository;

import com.sarkarifit.common.exception.ResourceNotFoundException;
import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class RagSourceRepository {

    private final JdbcClient jdbc;

    public RagSourceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean ownsPrivateDocument(UUID owner, UUID id) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM documents WHERE id = :id AND uploader_id = :owner AND scope = 'PRIVATE')
                """).param("owner", owner).param("id", id).query(Boolean.class).single();
    }

    public boolean publishedPost(UUID id, boolean lock) {
        return jdbc.sql("""
                SELECT p.id FROM job_posts p JOIN recruitments r ON r.id = p.recruitment_id
                WHERE p.id = :post AND r.published_at IS NOT NULL
                """ + (lock ? " FOR SHARE OF r" : "")).param("post", id).query(UUID.class).optional().isPresent();
    }

    public Optional<Source> source(UUID owner, UUID document, UUID post) {
        if (document != null) {
            if (!ownsPrivateDocument(owner, document)) {
                throw unavailable();
            }
            return jdbc.sql("""
                    SELECT d.id, d.file_name FROM documents d JOIN ingestion_jobs j ON j.document_id = d.id
                    WHERE d.id = :id AND d.uploader_id = :owner AND d.scope = 'PRIVATE'
                      AND j.state IN ('SUCCEEDED', 'NEEDS_REVIEW')
                    """).param("id", document).param("owner", owner).query((row, index) ->
                    new Source(row.getObject("id", UUID.class), null, null, row.getString("file_name"), null, null))
                    .optional();
        }
        if (!publishedPost(post, false)) {
            throw unavailable();
        }
        return Optional.ofNullable(findOfficialSources(List.of(post)).get(post));
    }

    public Map<UUID, Source> findOfficialSources(List<UUID> posts) {
        if (posts.isEmpty()) {
            return Map.of();
        }
        return jdbc.sql("""
                SELECT d.id, x.id AS review_id, p.id AS post_id, r.title AS document_title,
                       d.official_url, p.title AS post_title, x.reviewed_facts::text
                FROM job_posts p JOIN recruitments r ON r.id = p.recruitment_id
                CROSS JOIN LATERAL (
                    SELECT id, official_url FROM documents
                    WHERE recruitment_id = r.id AND scope = 'OFFICIAL'
                    ORDER BY created_at DESC, id DESC LIMIT 1
                ) d
                CROSS JOIN LATERAL (
                    SELECT id, state, reviewed_facts, reviewed_at FROM extraction_runs
                    WHERE document_id = d.id ORDER BY created_at DESC, id DESC LIMIT 1
                ) x
                JOIN ingestion_jobs j ON j.document_id = d.id AND j.state = 'SUCCEEDED'
                WHERE p.id IN (:posts) AND r.published_at IS NOT NULL AND x.state = 'APPROVED'
                  AND x.reviewed_at <= r.published_at
                """).param("posts", posts).query((row, index) -> new Source(row.getObject("id", UUID.class),
                row.getObject("review_id", UUID.class), row.getObject("post_id", UUID.class),
                row.getString("document_title"), row.getString("official_url"),
                new Review(row.getString("post_title"), row.getString("reviewed_facts")))).list().stream()
                .collect(Collectors.toMap(Source::postId, Function.identity()));
    }

    public List<Passage> privatePages(UUID owner, UUID document) {
        return jdbc.sql("""
                WITH readable AS (
                    SELECT p.page_number, p.extracted_text,
                           sum(char_length(p.extracted_text)) OVER (ORDER BY p.page_number) AS size_so_far
                    FROM document_pages p JOIN documents d ON d.id = p.document_id
                    WHERE d.id = :id AND d.uploader_id = :owner AND d.scope = 'PRIVATE' AND NOT p.ocr_required
                )
                SELECT page_number, left(extracted_text, 60001) AS excerpt FROM readable
                WHERE size_so_far - char_length(extracted_text) < 60001 ORDER BY page_number
                """).param("id", document).param("owner", owner).query((row, index) ->
                new Passage(row.getInt("page_number"), "Page " + row.getInt("page_number"), row.getString("excerpt"))).list();
    }

    public Optional<UUID> findIndex(Source source, String key) {
        return indexParameters("""
                SELECT id FROM rag_indexes WHERE document_id = :document
                  AND review_id IS NOT DISTINCT FROM :review AND post_id IS NOT DISTINCT FROM :post AND index_key = :key
                """, source, key).query(UUID.class).optional();
    }

    public boolean tryIndexLock(Source source, String key) {
        return jdbc.sql("SELECT pg_try_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "rag:" + source.version() + ":" + source.postId() + ":" + key).query(Boolean.class).single();
    }

    public UUID insertIndex(Source source, String key) {
        UUID id = UUID.randomUUID();
        indexParameters("""
                INSERT INTO rag_indexes (id, document_id, review_id, post_id, index_key)
                VALUES (:id, :document, :review, :post, :key)
                """, source, key).param("id", id).update();
        return id;
    }

    public Map<String,String> reusableOfficialVectors(UUID post, String key, List<String> inputs) {
        if (inputs.isEmpty()) return Map.of();
        return jdbc.sql("""
                SELECT DISTINCT ON (c.section,c.excerpt) c.section || chr(10) || c.excerpt AS input,c.embedding::text
                FROM rag_indexes i JOIN rag_chunks c ON c.index_id=i.id WHERE i.post_id=:post AND i.index_key=:key
                    AND c.section || chr(10) || c.excerpt IN (:inputs)
                """).param("post", post).param("key", key).param("inputs", inputs)
                .query((row,i) -> Map.entry(row.getString(1),row.getString(2))).list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey,Map.Entry::getValue,(first,second) -> first));
    }

    public void insertChunks(UUID id, String json) {
        jdbc.sql("""
                INSERT INTO rag_chunks (index_id, ordinal, page_number, section, excerpt, embedding)
                SELECT :id, n.ordinal, n.page, n.section, n.excerpt, CAST(n.vector AS vector)
                FROM jsonb_to_recordset(CAST(:json AS jsonb))
                    AS n(ordinal integer, page integer, section text, excerpt text, vector text)
                """).param("id", id).param("json", json).update();
    }

    public List<Hit> search(Source source, String key, String vector, double minimumSimilarity) {
        return indexParameters("""
                SELECT c.ordinal, c.page_number, c.section, c.excerpt
                FROM rag_indexes i JOIN rag_chunks c ON c.index_id = i.id
                WHERE i.document_id = :document AND i.review_id IS NOT DISTINCT FROM :review
                  AND i.post_id IS NOT DISTINCT FROM :post AND i.index_key = :key
                  AND c.embedding <=> CAST(:vector AS vector) <= :maxDistance
                ORDER BY c.embedding <=> CAST(:vector AS vector), c.ordinal LIMIT 6
                """, source, key).param("vector", vector).param("maxDistance", 1 - minimumSimilarity)
                .query((row, index) -> new Hit(row.getInt("ordinal"), row.getInt("page_number"),
                        row.getString("section"), row.getString("excerpt"))).list();
    }

    private JdbcClient.StatementSpec indexParameters(String sql, Source source, String key) {
        return jdbc.sql(sql).param("document", source.documentId()).param("review", source.reviewId(), Types.OTHER)
                .param("post", source.postId(), Types.OTHER).param("key", key);
    }

    private static ResourceNotFoundException unavailable() {
        return new ResourceNotFoundException("Chat source was not found.");
    }

    public record Source(UUID documentId, UUID reviewId, UUID postId, String title, String officialUrl, Review review) {
        public String version() {
            return documentId + (reviewId == null ? "" : ":" + reviewId);
        }
    }

    public record Review(String postTitle, String factsJson) {}
    public record Passage(int page, String section, String excerpt) {}
    public record Hit(int ordinal, int page, String section, String excerpt) {}
}
