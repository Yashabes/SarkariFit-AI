package com.sarkarifit.discovery.repository;

import com.sarkarifit.discovery.model.Discovery.Run;
import com.sarkarifit.discovery.model.Discovery.RunState;
import com.sarkarifit.discovery.model.Discovery.SourceStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class DiscoveryRuns {

    private final JdbcClient jdbc;

    public DiscoveryRuns(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public Optional<Claim> claim(String code) {
        UUID token = UUID.randomUUID();
        var claim = jdbc.sql("""
                UPDATE discovery_sources SET claim_token = :token, lease_until = clock_timestamp() + interval '20 minutes'
                WHERE code = :code AND next_run_at <= clock_timestamp()
                  AND (lease_until IS NULL OR lease_until <= clock_timestamp())
                RETURNING etag, last_modified, consecutive_failures,
                          coalesce(last_full_fetch_at <= clock_timestamp() - interval '24 hours', true) AS force_full
                """).param("code", code).param("token", token).query((rs, row) ->
                new Claim(code, UUID.randomUUID(), token, rs.getString("etag"), rs.getString("last_modified"),
                        rs.getInt("consecutive_failures"), rs.getBoolean("force_full"))).optional();
        claim.ifPresent(value -> {
            jdbc.sql("""
                    UPDATE discovery_runs SET state = 'FAILED', completed_at = clock_timestamp(), error_code = 'LEASE_EXPIRED'
                    WHERE source_code = :code AND state = 'RUNNING'
                    """).param("code", code).update();
            jdbc.sql("INSERT INTO discovery_runs(id, source_code, state) VALUES (:id, :code, 'RUNNING')")
                    .param("id", value.id()).param("code", code).update();
        });
        return claim;
    }

    @Transactional
    public void finish(Claim claim, RunState state, int found, int downloaded, int staged, String failure, int delaySeconds,
            boolean full, String etag, String modified) {
        boolean success = state != RunState.FAILED;
        int changed = jdbc.sql("""
                UPDATE discovery_sources SET claim_token = NULL, lease_until = NULL,
                    next_run_at = clock_timestamp() + :delay * interval '1 second',
                    last_success_at = CASE WHEN :ok THEN clock_timestamp() ELSE last_success_at END,
                    last_failure_at = CASE WHEN :ok THEN last_failure_at ELSE clock_timestamp() END,
                    failure_code = CASE WHEN :ok THEN NULL ELSE :failure END,
                    consecutive_failures = CASE WHEN :ok THEN 0 ELSE least(100, consecutive_failures + 1) END,
                    last_full_fetch_at = CASE WHEN :full THEN clock_timestamp() ELSE last_full_fetch_at END,
                    etag = CASE WHEN :full THEN :etag ELSE etag END,
                    last_modified = CASE WHEN :full THEN :modified ELSE last_modified END
                WHERE code = :code AND claim_token = :token AND lease_until > clock_timestamp()
                """).param("code", claim.source()).param("token", claim.token()).param("delay", delaySeconds)
                .param("ok", success).param("failure", failure, Types.VARCHAR).param("full", success && full)
                .param("etag", etag, Types.VARCHAR).param("modified", modified, Types.VARCHAR).update();
        if (changed == 1) {
            jdbc.sql("""
                    UPDATE discovery_runs SET state = :state, completed_at = clock_timestamp(),
                        found_count = :found, downloaded_count = :downloaded, staged_count = :staged, error_code = :failure
                    WHERE id = :id AND state = 'RUNNING'
                    """).param("state", state.name()).param("found", found).param("downloaded", downloaded).param("staged", staged)
                    .param("failure", failure, Types.VARCHAR).param("id", claim.id()).update();
        }
    }

    public SourceStatus status(String code, boolean enabled, String url) {
        return jdbc.sql("SELECT * FROM discovery_sources WHERE code = :code").param("code", code)
                .query((rs, row) -> new SourceStatus(code, enabled, enabled ? "CONFIGURED" : "DISABLED", url,
                        instant(rs, "next_run_at"), instant(rs, "last_success_at"), instant(rs, "last_failure_at"),
                        rs.getString("failure_code"), rs.getInt("consecutive_failures"))).single();
    }

    public PageImpl<Run> recent(Pageable page) {
        var rows = jdbc.sql("""
                SELECT * FROM discovery_runs ORDER BY started_at DESC, id DESC LIMIT :size OFFSET :offset
                """).param("size", page.getPageSize()).param("offset", page.getOffset()).query((rs, row) ->
                new Run(rs.getObject("id", UUID.class), rs.getString("source_code"), RunState.valueOf(rs.getString("state")),
                        instant(rs, "started_at"), instant(rs, "completed_at"), rs.getInt("found_count"),
                        rs.getInt("downloaded_count"), rs.getInt("staged_count"), rs.getString("error_code"))).list();
        return new PageImpl<>(rows, page, jdbc.sql("SELECT count(*) FROM discovery_runs").query(Long.class).single());
    }

    static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime time = rs.getObject(column, OffsetDateTime.class);
        return time == null ? null : time.toInstant();
    }

    public record Claim(String source, UUID id, UUID token, String etag, String modified, int failures, boolean forceFull) {}
}
