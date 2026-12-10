package com.sarkarifit.ai.summary.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.ai.summary.model.Summary.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class SummaryRepository {

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    public SummaryRepository(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public Optional<Job> cached(String key) {
        return jdbc.sql("SELECT * FROM document_summaries WHERE cache_key = :key")
                .param("key", key).query(this::job).optional();
    }

    public Optional<Job> read(UUID doc, UUID id, UUID caller, boolean admin) {
        return jdbc.sql("""
                SELECT * FROM document_summaries WHERE id = :id AND document_id = :doc
                  AND (owner_id IS NULL OR (NOT :admin AND owner_id = :caller))
                """).param("id", id).param("doc", doc).param("caller", caller).param("admin", admin)
                .query(this::job).optional();
    }

    public boolean canEnqueue(UUID requester) {
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE state IN ('PENDING', 'PROCESSING')) < 3
                   AND count(*) FILTER (WHERE created_at > clock_timestamp() - interval '1 day') < 20
                FROM document_summaries WHERE requested_by = :requester
                """).param("requester", requester).query(Boolean.class).single();
    }

    public void insert(Plan plan, UUID requester) {
        jdbc.sql("""
                INSERT INTO document_summaries (id, document_id, earlier_document_id, post_id, owner_id, requested_by,
                    mode, language, cache_key, model, chunk_tokens, profile_version, rule_version, review_id, assessed_on)
                VALUES (:id, :doc, :earlier, :post, :owner, :requester, :mode, :language, :key, :model, :tokens,
                    :profile, :rule, :review, :day)
                ON CONFLICT (cache_key) DO NOTHING
                """).param("id", UUID.randomUUID()).param("doc", plan.document()).param("earlier", plan.earlier(), Types.OTHER)
                .param("post", plan.post(), Types.OTHER).param("owner", plan.owner(), Types.OTHER)
                .param("requester", requester).param("mode", plan.mode().name()).param("language", plan.language().name())
                .param("key", plan.key()).param("model", plan.model()).param("tokens", plan.chunkTokens()).param("profile", plan.profile(), Types.BIGINT)
                .param("rule", plan.rule(), Types.VARCHAR).param("review", plan.review(), Types.OTHER)
                .param("day", plan.day(), Types.DATE).update();
    }

    @Transactional
    public Optional<Claim> claim() {
        jdbc.sql("""
                WITH expired AS (
                    SELECT id FROM document_summaries WHERE state = 'PROCESSING' AND lease_until < clock_timestamp()
                    ORDER BY lease_until LIMIT 25 FOR UPDATE SKIP LOCKED
                )
                UPDATE document_summaries s
                SET state = CASE WHEN attempts < 3 THEN 'PENDING' ELSE 'FAILED' END,
                    phase = CASE WHEN attempts < 3 THEN 'QUEUED' ELSE 'FAILED' END,
                    error_code = 'LEASE_EXPIRED', claim_token = NULL, lease_until = NULL,
                    available_at = clock_timestamp(), updated_at = clock_timestamp()
                FROM expired WHERE s.id = expired.id
                """).update();
        UUID token = UUID.randomUUID();
        return jdbc.sql("""
                WITH next AS (
                    SELECT id FROM document_summaries
                    WHERE state = 'PENDING' AND available_at <= clock_timestamp()
                    ORDER BY available_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
                )
                UPDATE document_summaries s
                SET state = 'PROCESSING', phase = 'MAPPING', attempts = attempts + 1, error_code = NULL,
                    mapped_chunks = 0, total_chunks = 0, claim_token = :token,
                    lease_until = clock_timestamp() + interval '2 minutes', updated_at = clock_timestamp()
                FROM next WHERE s.id = next.id RETURNING s.*
                """).param("token", token).query((row, index) -> new Claim(job(row, index), token)).optional();
    }

    public boolean progress(Claim claim, Phase phase, int done, int total) {
        return active("""
                UPDATE document_summaries SET phase = :phase, mapped_chunks = :done, total_chunks = :total,
                    updated_at = clock_timestamp(), lease_until = clock_timestamp() + interval '2 minutes'
                """, claim).param("phase", phase.name()).param("done", done).param("total", total).update() == 1;
    }

    public void succeed(Claim claim, Result result) {
        active("""
                UPDATE document_summaries SET state = 'SUCCEEDED', phase = 'COMPLETE', claim_token = NULL,
                    lease_until = NULL, updated_at = clock_timestamp(), result = CAST(:result AS jsonb)
                """, claim).param("result", serialize(result)).update();
    }

    public void fail(Claim claim, String code, boolean retryable) {
        active("""
                UPDATE document_summaries SET
                    state = CASE WHEN :retry AND attempts < 3 THEN 'PENDING' ELSE 'FAILED' END,
                    phase = CASE WHEN :retry AND attempts < 3 THEN 'QUEUED' ELSE 'FAILED' END,
                    available_at = clock_timestamp() + attempts * interval '30 seconds', error_code = :error,
                    lease_until = NULL, claim_token = NULL, updated_at = clock_timestamp()
                """, claim).param("retry", retryable).param("error", code).update();
    }

    private JdbcClient.StatementSpec active(String sql, Claim claim) {
        return jdbc.sql(sql + """
                WHERE id = :id AND state = 'PROCESSING' AND claim_token = :token AND lease_until > clock_timestamp()
                """).param("id", claim.job().view().id()).param("token", claim.token());
    }

    private Job job(ResultSet row, int index) throws SQLException {
        var view = new View(row.getObject("id", UUID.class), row.getObject("document_id", UUID.class),
                row.getObject("earlier_document_id", UUID.class), row.getObject("post_id", UUID.class),
                Mode.valueOf(row.getString("mode")), Language.valueOf(row.getString("language")),
                State.valueOf(row.getString("state")), Phase.valueOf(row.getString("phase")),
                row.getInt("mapped_chunks"), row.getInt("total_chunks"), row.getInt("attempts"), row.getString("error_code"),
                row.getObject("created_at", OffsetDateTime.class).toInstant(),
                row.getObject("updated_at", OffsetDateTime.class).toInstant(), deserialize(row.getString("result")));
        return new Job(view, row.getObject("owner_id", UUID.class), row.getString("model"), row.getInt("chunk_tokens"),
                row.getObject("profile_version", Long.class), row.getString("rule_version"),
                row.getObject("review_id", UUID.class), row.getObject("assessed_on", LocalDate.class), row.getString("cache_key"));
    }

    private Result deserialize(String json) {
        if (json == null) {
            return null;
        }
        try {
            return mapper.readValue(json, Result.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored summary result could not be read.");
        }
    }

    private String serialize(Result result) {
        try {
            return mapper.writeValueAsString(result);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Summary result could not be serialized.");
        }
    }

    public record Plan(UUID document, UUID earlier, UUID post, UUID owner, Mode mode, Language language,
            String key, String model, int chunkTokens, Long profile, String rule, UUID review, LocalDate day) {}
    public record Job(View view, UUID owner, String model, int chunkTokens, Long profile, String rule, UUID review, LocalDate day, String key) {}
    public record Claim(Job job, UUID token) {}
}
