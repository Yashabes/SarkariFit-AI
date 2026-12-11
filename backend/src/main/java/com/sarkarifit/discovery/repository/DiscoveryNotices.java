package com.sarkarifit.discovery.repository;

import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.discovery.model.Discovery.*;
import com.sarkarifit.discovery.net.DiscoveryFailure;
import com.sarkarifit.discovery.repository.DiscoveryRuns.Claim;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class DiscoveryNotices {

    private static final long STAGING_LIMIT = 32L * 1024 * 1024;
    private static final String COLUMNS = """
            id, source_code, canonical_url, official_identifier, title, notice_date, kind, sha256, size_bytes,
            state, page_count, readable_pages, error_code, recruitment_id, document_id, extraction_run_id,
            extraction_state, discovered_at, remarks, summary_id, summary_error
            """;

    private final JdbcClient jdbc;

    public DiscoveryNotices(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public boolean stage(Claim claim, Candidate candidate, String url, String checksum, byte[] pdf) {
        boolean current = jdbc.sql("""
                SELECT code FROM discovery_sources WHERE code = :code AND claim_token = :token
                    AND lease_until > clock_timestamp() FOR UPDATE
                """).param("code", claim.source()).param("token", claim.token()).query(String.class).optional().isPresent();
        if (!current) {
            throw new DiscoveryFailure("LEASE_EXPIRED");
        }
        return stagePdf(claim.source(), candidate, url, checksum, pdf) != null;
    }

    @Transactional
    public Notice stageManual(String source, UUID admin, String remarks, Candidate candidate, String checksum, byte[] pdf) {
        jdbc.sql("SELECT code FROM discovery_sources WHERE code = :code FOR UPDATE").param("code", source)
                .query(String.class).single();
        UUID id = stagePdf(source, candidate, candidate.url().toASCIIString(), checksum, pdf);
        if (id == null) {
            id = findByChecksum(source, checksum).orElseThrow();
        } else {
            jdbc.sql("UPDATE discovery_notices SET submitted_by = :admin, remarks = :remarks WHERE id = :id")
                    .param("id", id).param("admin", admin).param("remarks", remarks, Types.VARCHAR).update();
        }
        return get(id);
    }

    private UUID stagePdf(String source, Candidate candidate, String url, String checksum, byte[] pdf) {
        // Regional boards can mirror a central notice. Serialize checksum checks across both intake paths.
        if (source.startsWith("RRB_")) {
            jdbc.sql("SELECT code FROM discovery_sources WHERE code='RRB_REGIONAL' FOR UPDATE").query(String.class).single();
        }
        if (findByChecksum(source, checksum).isPresent()) {
            return null;
        }
        long stagedBytes = jdbc.sql("""
                SELECT coalesce(sum(size_bytes), 0) FROM discovery_notices
                WHERE source_code = :code AND pdf IS NOT NULL
                """).param("code", source).query(Long.class).single();
        if (stagedBytes + pdf.length > STAGING_LIMIT) {
            throw new DiscoveryFailure("INBOX_CAPACITY");
        }
        return jdbc.sql("""
                INSERT INTO discovery_notices(id, source_code, canonical_url, official_identifier, title,
                    notice_date, kind, sha256, size_bytes, pdf)
                SELECT :id, :code, :url, :identifier, :title, :date,
                    CASE WHEN :kind = 'NOTICE' AND EXISTS (SELECT 1 FROM discovery_notices WHERE source_code = :code
                        AND (canonical_url = :url OR (kind = 'NOTICE' AND official_identifier = :identifier)))
                         THEN 'AMENDMENT' ELSE :kind END, :sha, :size, :pdf
                ON CONFLICT (source_code, sha256) DO NOTHING RETURNING id
                """).param("id", UUID.randomUUID()).param("code", source).param("url", url)
                .param("identifier", candidate.identifier(), Types.VARCHAR).param("title", candidate.title())
                .param("date", candidate.date(), Types.DATE).param("kind", candidate.kind().name())
                .param("sha", checksum).param("size", pdf.length).param("pdf", pdf).query(UUID.class).optional().orElse(null);
    }

    private Optional<UUID> findByChecksum(String source, String checksum) {
        return jdbc.sql("""
                SELECT id FROM discovery_notices WHERE sha256 = :sha AND (source_code = :code OR
                    (:code IN ('RRB_CHANDIGARH','RRB_REGIONAL') AND source_code IN ('RRB_CHANDIGARH','RRB_REGIONAL')))
                """)
                .param("code", source).param("sha", checksum).query(UUID.class).optional();
    }

    @Transactional
    public Optional<TextClaim> claimText() {
        jdbc.sql("""
                WITH expired AS (
                    SELECT id FROM discovery_notices WHERE state = 'PROCESSING' AND lease_until <= clock_timestamp()
                    ORDER BY lease_until LIMIT 25 FOR UPDATE SKIP LOCKED
                )
                UPDATE discovery_notices n SET state = CASE WHEN attempts < 3 THEN 'QUEUED' ELSE 'FAILED' END,
                    claim_token = NULL, lease_until = NULL, error_code = 'LEASE_EXPIRED'
                FROM expired WHERE n.id = expired.id
                """).update();
        UUID token = UUID.randomUUID();
        return jdbc.sql("""
                WITH next AS (
                    SELECT id FROM discovery_notices WHERE state = 'QUEUED' AND available_at <= clock_timestamp()
                    ORDER BY available_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
                )
                UPDATE discovery_notices n SET state = 'PROCESSING', attempts = attempts + 1, claim_token = :token,
                    lease_until = clock_timestamp() + interval '2 minutes', error_code = NULL
                FROM next WHERE n.id = next.id RETURNING n.id, n.pdf, n.sha256
                """).param("token", token).query((rs, row) ->
                new TextClaim(rs.getObject("id", UUID.class), token, rs.getBytes("pdf"), rs.getString("sha256"))).optional();
    }

    public void completeText(TextClaim claim, Integer pages, Integer readable, String error, boolean retry) {
        jdbc.sql("""
                UPDATE discovery_notices SET
                    state = CASE WHEN :pages IS NOT NULL THEN 'NEEDS_REVIEW'
                                 WHEN :retry AND attempts < 3 THEN 'QUEUED' ELSE 'FAILED' END,
                    page_count = :pages, readable_pages = :readable, error_code = :error, claim_token = NULL, lease_until = NULL,
                    available_at = clock_timestamp() + attempts * interval '30 seconds'
                WHERE id = :id AND state = 'PROCESSING' AND claim_token = :token AND lease_until > clock_timestamp()
                """).param("id", claim.id()).param("token", claim.token()).param("pages", pages, Types.INTEGER)
                .param("readable", readable, Types.INTEGER).param("error", error, Types.VARCHAR).param("retry", retry).update();
    }

    public PageImpl<Notice> recent(Pageable page) {
        var rows = jdbc.sql("SELECT " + COLUMNS + """
                 FROM discovery_notices ORDER BY discovered_at DESC, id DESC LIMIT :size OFFSET :offset
                """).param("size", page.getPageSize()).param("offset", page.getOffset()).query(this::notice).list();
        return new PageImpl<>(rows, page, jdbc.sql("SELECT count(*) FROM discovery_notices").query(Long.class).single());
    }

    public Notice get(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM discovery_notices WHERE id = :id")
                .param("id", id).query(this::notice).optional().orElseThrow(DiscoveryNotices::missing);
    }

    public Intake lock(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + ", pdf FROM discovery_notices WHERE id = :id FOR UPDATE")
                .param("id", id).query((rs, row) -> new Intake(notice(rs, row), rs.getBytes("pdf")))
                .optional().orElseThrow(DiscoveryNotices::missing);
    }

    public void imported(UUID id, UUID reviewer, UUID recruitment, UUID doc) {
        jdbc.sql("""
                UPDATE discovery_notices SET state = 'IMPORTED', pdf = NULL, handled_by = :reviewer, recruitment_id = :recruitment,
                    document_id = :doc, summary_next_at = CASE WHEN submitted_by IS NOT NULL THEN now() END, extraction_state = 'WAITING_FOR_TEXT', extraction_next_at = clock_timestamp(), error_code = NULL
                WHERE id = :id
                """).param("id", id).param("reviewer", reviewer).param("recruitment", recruitment).param("doc", doc).update();
    }

    @Transactional
    public Notice retry(UUID id) {
        var notice = lock(id).notice();
        if (notice.state() == NoticeState.IMPORTED) {
            int updated = jdbc.sql("""
                    UPDATE ingestion_jobs SET state='PENDING', attempts=0, available_at=now(), updated_at=now(),
                        error_code=NULL WHERE document_id=:document AND state='FAILED'
                    """).param("document", notice.documentId()).update();
            if (updated == 0) {
                throw new ConflictException("Only a failed document job can be retried.");
            }
            jdbc.sql("""
                    UPDATE discovery_notices SET extraction_state='WAITING_FOR_TEXT', extraction_next_at=now(),
                        error_code=NULL WHERE id=:id
                    """).param("id", id).update();
            return get(id);
        }
        if (notice.state() != NoticeState.FAILED) {
            throw new ConflictException("Only failed staged PDFs can be retried.");
        }
        jdbc.sql("UPDATE discovery_notices SET state='QUEUED', attempts=0, available_at=now(), error_code=NULL WHERE id=:id")
                .param("id", id).update();
        return get(id);
    }

    public void dismiss(UUID id, UUID reviewer) {
        jdbc.sql("""
                UPDATE discovery_notices SET state = 'DISMISSED', pdf = NULL, handled_by = :reviewer
                WHERE id = :id
                """).param("id", id).param("reviewer", reviewer).update();
    }

    public record SummaryInput(UUID id, UUID document, UUID reviewer) {}

    public Optional<SummaryInput> lockSummary() {
        return jdbc.sql("""
                SELECT n.id, n.document_id, n.handled_by FROM discovery_notices n
                JOIN ingestion_jobs j ON j.document_id=n.document_id
                JOIN users u ON u.id=n.handled_by AND u.enabled AND u.role='ADMIN'
                WHERE n.summary_next_at <= now() AND j.state IN ('SUCCEEDED','NEEDS_REVIEW')
                ORDER BY n.summary_next_at,n.id LIMIT 1 FOR UPDATE OF n SKIP LOCKED
                """).query((rs,row) -> new SummaryInput(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class))).optional();
    }

    public void summary(UUID id, UUID summary, String error, boolean retry) {
        jdbc.sql("""
                UPDATE discovery_notices SET summary_id=:summary, summary_error=:error,
                    summary_next_at=CASE WHEN :retry THEN now()+interval '3 minutes' END WHERE id=:id
                """).param("summary", summary, Types.OTHER).param("error", error, Types.VARCHAR)
                .param("retry", retry).param("id", id).update();
    }

    public Optional<ExtractionIntake> lockExtraction() {
        return jdbc.sql("""
                SELECT n.id, n.document_id, n.handled_by, i.state AS text_state, u.enabled AND u.role = 'ADMIN' AS admin,
                       n.recruitment_id IS NOT NULL AND r.published_at IS NULL AS draft
                FROM discovery_notices n LEFT JOIN ingestion_jobs i ON i.document_id = n.document_id
                LEFT JOIN users u ON u.id = n.handled_by LEFT JOIN recruitments r ON r.id = n.recruitment_id
                WHERE n.state = 'IMPORTED' AND n.extraction_next_at <= clock_timestamp()
                ORDER BY n.extraction_next_at, n.id LIMIT 1 FOR UPDATE OF n SKIP LOCKED
                """).query((rs, row) -> new ExtractionIntake(rs.getObject("id", UUID.class),
                        rs.getObject("document_id", UUID.class), rs.getObject("handled_by", UUID.class),
                        rs.getString("text_state"), rs.getBoolean("admin"), rs.getBoolean("draft"))).optional();
    }

    public void extraction(UUID id, String status, UUID run, Integer delay, String error) {
        jdbc.sql("""
                UPDATE discovery_notices SET extraction_state = :status, extraction_run_id = :run,
                    extraction_next_at = clock_timestamp() + :delay * interval '1 second', error_code = :error
                WHERE id = :id AND state = 'IMPORTED' AND extraction_next_at IS NOT NULL
                """).param("id", id).param("status", status).param("run", run, Types.OTHER)
                .param("delay", delay, Types.INTEGER).param("error", error, Types.VARCHAR).update();
    }

    private Notice notice(ResultSet rs, int row) throws SQLException {
        return new Notice(rs.getObject("id", UUID.class), rs.getString("source_code"), rs.getString("canonical_url"),
                rs.getString("official_identifier"), rs.getString("title"), rs.getObject("notice_date", LocalDate.class),
                Kind.valueOf(rs.getString("kind")), rs.getString("sha256"), rs.getInt("size_bytes"),
                NoticeState.valueOf(rs.getString("state")), rs.getObject("page_count", Integer.class),
                rs.getObject("readable_pages", Integer.class), rs.getString("error_code"),
                rs.getObject("recruitment_id", UUID.class), rs.getObject("document_id", UUID.class),
                rs.getObject("extraction_run_id", UUID.class), rs.getString("extraction_state"),
                DiscoveryRuns.instant(rs, "discovered_at"), rs.getString("remarks"), rs.getObject("summary_id", UUID.class),
                rs.getString("summary_error"));
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("Discovered notice was not found.");
    }

    public record TextClaim(UUID id, UUID token, byte[] pdf, String sha256) {}
    public record Intake(Notice notice, byte[] pdf) {}
    public record ExtractionIntake(UUID id, UUID document, UUID reviewer, String textState, boolean admin, boolean draft) {}
}
