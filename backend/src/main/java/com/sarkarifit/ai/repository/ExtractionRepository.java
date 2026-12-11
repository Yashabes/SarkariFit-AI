package com.sarkarifit.ai.repository;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.ai.dto.ExtractionRun;
import com.sarkarifit.ai.dto.NoticeFacts;
import com.sarkarifit.ai.provider.ExtractionProvider.SourcePage;
import com.sarkarifit.recruitment.repository.CatalogReviewRepository.Snapshot;
import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ExtractionRepository {

    private static final String RUNS = """
            SELECT r.*, d.recruitment_id, d.official_url
            FROM extraction_runs r JOIN documents d ON d.id = r.document_id
            """;

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    public ExtractionRepository(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public Optional<Source> source(UUID id) {
        return jdbc.sql("""
                SELECT d.recruitment_id, j.state
                FROM documents d JOIN ingestion_jobs j ON j.document_id = d.id
                WHERE d.id = :id AND d.scope = 'OFFICIAL'
                """).param("id", id).query((row, index) -> new Source(
                        row.getObject("recruitment_id", UUID.class), row.getString("state"))).optional();
    }

    public List<SourcePage> pages(UUID documentId) {
        return jdbc.sql("""
                SELECT p.page_number, p.extracted_text FROM document_pages p
                JOIN documents d ON d.id = p.document_id
                WHERE p.document_id = :id AND d.scope = 'OFFICIAL'
                ORDER BY p.page_number
                """).param("id", documentId)
                .query((row, index) -> new SourcePage(row.getInt(1), row.getString(2))).list();
    }

    public long textLength(UUID documentId) {
        return jdbc.sql("""
                SELECT COALESCE(sum(char_length(extracted_text)), 0)
                FROM document_pages WHERE document_id = :id
                """).param("id", documentId).query(Long.class).single();
    }

    public boolean lockRequester(UUID admin) {
        return jdbc.sql("SELECT id FROM users WHERE id = :id FOR NO KEY UPDATE")
                .param("id", admin).query(UUID.class).optional().isPresent();
    }

    public long recentRequests(UUID admin) {
        return jdbc.sql("""
                SELECT count(*) FROM extraction_runs
                WHERE requested_by = :admin AND created_at >= clock_timestamp() - interval '1 minute'
                """).param("admin", admin).query(Long.class).single();
    }

    public boolean enqueue(UUID id, UUID document, UUID admin, String provider, String model) {
        return jdbc.sql("""
                INSERT INTO extraction_runs(id, document_id, requested_by, provider, model, state)
                VALUES (:id, :document, :admin, :provider, :model, 'PENDING')
                ON CONFLICT DO NOTHING
                """).param("id", id).param("document", document).param("admin", admin)
                .param("provider", provider).param("model", model).update() == 1;
    }

    @Transactional
    public Optional<Claim> claim() {
        jdbc.sql("""
                UPDATE extraction_runs SET state = 'FAILED', error_code = 'PROVIDER_TIMEOUT',
                    updated_at = clock_timestamp()
                WHERE id IN (SELECT id FROM extraction_runs
                    WHERE state = 'PROCESSING' AND started_at <= clock_timestamp() - interval '2 minutes'
                    ORDER BY started_at LIMIT 25 FOR UPDATE SKIP LOCKED)
                """).update();
        return jdbc.sql("""
                UPDATE extraction_runs
                SET state = 'PROCESSING', started_at = clock_timestamp(), updated_at = clock_timestamp()
                WHERE id = (SELECT id FROM extraction_runs WHERE state = 'PENDING'
                    ORDER BY created_at, id LIMIT 1 FOR UPDATE SKIP LOCKED)
                RETURNING id, document_id, model
                """).query((row, index) -> new Claim(row.getObject("id", UUID.class),
                        row.getObject("document_id", UUID.class), row.getString("model"))).optional();
    }

    public void finish(Claim claim, String raw, NoticeFacts proposed, String error) {
        jdbc.sql("""
                UPDATE extraction_runs SET state = :state, raw_response = :raw,
                    proposed_facts = CAST(:proposed AS jsonb), error_code = :error, updated_at = clock_timestamp()
                WHERE id = :id AND state = 'PROCESSING'
                """).param("id", claim.id()).param("state", error == null ? "NEEDS_REVIEW" : "FAILED")
                .param("raw", raw).param("proposed", json(proposed)).param("error", error).update();
    }

    public Optional<ExtractionRun> find(UUID id) {
        return jdbc.sql(RUNS + " WHERE r.id = :id").param("id", id).query(this::map).optional();
    }

    public List<ExtractionRun> list(UUID documentId, int limit, long offset) {
        return jdbc.sql(RUNS + " WHERE r.document_id = :id ORDER BY r.created_at DESC, r.id DESC LIMIT :limit OFFSET :offset")
                .param("id", documentId).param("limit", limit).param("offset", offset).query(this::map).list();
    }

    public long count(UUID documentId) {
        return jdbc.sql("SELECT count(*) FROM extraction_runs WHERE document_id = :id")
                .param("id", documentId).query(Long.class).single();
    }

    public Optional<UUID> latestRun(UUID documentId) {
        return jdbc.sql("SELECT id FROM extraction_runs WHERE document_id = :id ORDER BY created_at DESC, id DESC LIMIT 1")
                .param("id", documentId).query(UUID.class).optional();
    }

    public boolean review(UUID id, UUID reviewer, String reason, NoticeFacts facts, Snapshot snapshot) {
        return jdbc.sql("""
                UPDATE extraction_runs
                SET state = :state, reviewed_by = :reviewer, reviewed_at = clock_timestamp(),
                    review_reason = :reason, reviewed_facts = CAST(:facts AS jsonb),
                    catalog_fingerprint = :fingerprint, review_snapshot = CAST(:catalog AS jsonb),
                    updated_at = clock_timestamp()
                WHERE id = :id AND state = 'NEEDS_REVIEW'
                """).param("id", id).param("state", facts == null ? "REJECTED" : "APPROVED")
                .param("reviewer", reviewer).param("reason", reason).param("facts", json(facts))
                .param("fingerprint", snapshot == null ? null : snapshot.fingerprint())
                .param("catalog", snapshot == null ? null : json(snapshot.catalog())).update() == 1;
    }

    private ExtractionRun map(ResultSet row, int index) throws SQLException {
        return new ExtractionRun(row.getObject("id", UUID.class), row.getObject("document_id", UUID.class),
                row.getObject("recruitment_id", UUID.class), row.getString("official_url"), row.getString("state"),
                row.getString("provider"), row.getString("model"), row.getObject("requested_by", UUID.class),
                instant(row, "created_at"), instant(row, "updated_at"), row.getString("error_code"),
                read(row.getString("proposed_facts"), NoticeFacts.class),
                read(row.getString("reviewed_facts"), NoticeFacts.class), row.getObject("reviewed_by", UUID.class),
                instant(row, "reviewed_at"), row.getString("review_reason"), row.getString("catalog_fingerprint"),
                read(row.getString("review_snapshot"), JsonNode.class));
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        OffsetDateTime value = row.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private String json(Object value) {
        try {
            return value == null ? null : mapper.writeValueAsString(value);
        } catch (IOException ex) {
            throw new IllegalStateException("Could not write extraction data.", ex);
        }
    }

    private <T> T read(String value, Class<T> type) {
        try {
            return value == null ? null : mapper.readValue(value, type);
        } catch (IOException ex) {
            throw new IllegalStateException("Could not read extraction data.", ex);
        }
    }

    public record Source(UUID recruitmentId, String state) {}

    public record Claim(UUID id, UUID documentId, String model) {}
}
