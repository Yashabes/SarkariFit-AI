package com.sarkarifit.document.repository;

import com.sarkarifit.document.dto.DocumentPage;
import com.sarkarifit.document.dto.DocumentStatus;
import com.sarkarifit.document.dto.DocumentView;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class DocumentRepository {

    private static final int MAX_ATTEMPTS = 3;

    private final JdbcClient jdbc;

    public DocumentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean consumeUpload(UUID uploader, int limit) {
        return jdbc.sql("""
                INSERT INTO document_upload_rates (uploader_id, minute_bucket, uploads)
                VALUES (:uploader, floor(extract(epoch FROM CURRENT_TIMESTAMP) / 60)::bigint, 1)
                ON CONFLICT (uploader_id) DO UPDATE
                SET minute_bucket = excluded.minute_bucket,
                    uploads = CASE WHEN document_upload_rates.minute_bucket = excluded.minute_bucket
                                   THEN document_upload_rates.uploads + 1 ELSE 1 END
                WHERE document_upload_rates.minute_bucket <> excluded.minute_bucket
                      OR document_upload_rates.uploads < :limit
                """).param("uploader", uploader).param("limit", limit).update() == 1;
    }

    public boolean lockUploader(UUID uploader) {
        return jdbc.sql("SELECT id FROM users WHERE id = :uploader FOR NO KEY UPDATE")
                .param("uploader", uploader).query(UUID.class).optional().isPresent();
    }

    public long uploadCount(UUID uploader) {
        return jdbc.sql("SELECT count(*) FROM documents WHERE uploader_id = :uploader")
                .param("uploader", uploader).query(Long.class).single();
    }

    public boolean lockRecruitment(UUID recruitment) {
        return jdbc.sql("SELECT id FROM recruitments WHERE id = :id FOR NO KEY UPDATE")
                .param("id", recruitment).query(UUID.class).optional().isPresent();
    }

    public boolean hasPendingAmendment(UUID recruitment) {
        return jdbc.sql("""
                SELECT EXISTS(SELECT 1 FROM recruitment_amendments WHERE recruitment_id=:id AND activated_at IS NULL)
                """).param("id", recruitment).query(Boolean.class).single();
    }

    public boolean insert(UUID id, UUID uploader, UUID recruitment, String url, LocalDate published,
            String name, long length, String checksum) {
        return jdbc.sql("""
                INSERT INTO documents
                    (id, uploader_id, scope, recruitment_id, official_url, publication_date, file_name, size_bytes, sha256, created_at)
                VALUES (:id, :uploader, :scope, :recruitment, :url, :published, :name, :length, :checksum, clock_timestamp())
                ON CONFLICT DO NOTHING
                """).param("id", id).param("uploader", uploader)
                .param("scope", recruitment == null ? "PRIVATE" : "OFFICIAL")
                .param("recruitment", recruitment).param("url", url).param("published", published)
                .param("name", name).param("length", length).param("checksum", checksum).update() == 1;
    }

    public void enqueue(UUID id) {
        jdbc.sql("INSERT INTO ingestion_jobs (document_id) VALUES (:id)").param("id", id).update();
    }

    public Optional<DocumentView> details(UUID id, UUID owner) {
        return visible("""
                SELECT d.id, d.scope, d.file_name, d.size_bytes, d.created_at, d.recruitment_id,
                       d.official_url, d.publication_date
                FROM documents d
                WHERE d.id = :id
                """, id, owner).query((row, index) -> new DocumentView(
                    row.getObject("id", UUID.class), row.getString("scope"), row.getString("file_name"),
                    row.getLong("size_bytes"), row.getObject("created_at", OffsetDateTime.class).toInstant(),
                    row.getObject("recruitment_id", UUID.class), row.getString("official_url"),
                    row.getObject("publication_date", LocalDate.class))).optional();
    }

    public Optional<DocumentStatus> status(UUID id, UUID owner) {
        return visible("""
                SELECT j.document_id, j.state, j.attempts, j.page_count, j.error_code, j.updated_at
                FROM documents d JOIN ingestion_jobs j ON j.document_id = d.id
                WHERE d.id = :id
                """, id, owner).query((row, index) -> new DocumentStatus(
                    row.getObject("document_id", UUID.class), row.getString("state"), row.getInt("attempts"),
                    row.getObject("page_count", Integer.class), row.getString("error_code"),
                    row.getObject("updated_at", OffsetDateTime.class).toInstant())).optional();
    }

    public Optional<DocumentPage> page(UUID id, UUID owner, int pageNumber) {
        return visible("""
                SELECT p.page_number, p.extracted_text, p.ocr_required
                FROM documents d JOIN document_pages p ON p.document_id = d.id
                WHERE d.id = :id AND p.page_number = :page
                """, id, owner).param("page", pageNumber)
                .query((row, index) -> new DocumentPage(
                        row.getInt("page_number"), row.getString("extracted_text"), row.getBoolean("ocr_required")))
                .optional();
    }

    private JdbcClient.StatementSpec visible(String sql, UUID id, UUID owner) {
        if (owner == null) {
            return jdbc.sql(sql + " AND d.scope = 'OFFICIAL'").param("id", id);
        }
        return jdbc.sql(sql + " AND d.scope = 'PRIVATE' AND d.uploader_id = :owner")
                .param("id", id).param("owner", owner);
    }

    @Transactional
    public Optional<Claim> claim() {
        jdbc.sql("""
                UPDATE ingestion_jobs
                SET state = 'FAILED', error_code = 'PROCESSING_TIMEOUT', claim_token = NULL, lease_until = NULL,
                    updated_at = CURRENT_TIMESTAMP
                WHERE document_id IN (
                    SELECT document_id FROM ingestion_jobs
                    WHERE state = 'PROCESSING' AND attempts >= :maxAttempts AND lease_until <= CURRENT_TIMESTAMP
                    ORDER BY lease_until LIMIT 25 FOR UPDATE SKIP LOCKED
                )
                """).param("maxAttempts", MAX_ATTEMPTS).update();

        UUID token = UUID.randomUUID();
        return jdbc.sql("""
                UPDATE ingestion_jobs j
                SET state = 'PROCESSING', claim_token = :token, lease_until = CURRENT_TIMESTAMP + interval '5 minutes',
                    attempts = j.attempts + 1, error_code = NULL, updated_at = CURRENT_TIMESTAMP
                WHERE j.document_id = (
                    SELECT document_id FROM ingestion_jobs
                    WHERE attempts < :maxAttempts
                      AND ((state = 'PENDING' AND available_at <= CURRENT_TIMESTAMP)
                           OR (state = 'PROCESSING' AND lease_until <= CURRENT_TIMESTAMP))
                    ORDER BY available_at, document_id LIMIT 1 FOR UPDATE SKIP LOCKED
                )
                RETURNING j.document_id, j.attempts
                """).param("token", token).param("maxAttempts", MAX_ATTEMPTS)
                .query((row, index) -> new Claim(row.getObject("document_id", UUID.class), token, row.getInt("attempts")))
                .optional();
    }

    @Transactional
    public void complete(Claim claim, List<DocumentPage> pages) {
        boolean needsReview = pages.stream().anyMatch(DocumentPage::ocrRequired);
        if (!transition(claim, needsReview ? "NEEDS_REVIEW" : "SUCCEEDED",
                needsReview ? "OCR_REQUIRED" : null, pages.size())) {
            return;
        }
        for (DocumentPage page : pages) {
            jdbc.sql("""
                    INSERT INTO document_pages (document_id, page_number, extracted_text, ocr_required)
                    VALUES (:id, :number, :text, :ocr)
                    """).param("id", claim.documentId()).param("number", page.pageNumber())
                    .param("text", page.text()).param("ocr", page.ocrRequired()).update();
        }
    }

    public void fail(Claim claim, String error, boolean retryable) {
        transition(claim, retryable && claim.attempts() < MAX_ATTEMPTS ? "PENDING" : "FAILED", error, null);
    }

    private boolean transition(Claim claim, String state, String error, Integer pageCount) {
        return jdbc.sql("""
                UPDATE ingestion_jobs
                SET state = :state, error_code = :error, page_count = :pageCount,
                    available_at = CURRENT_TIMESTAMP + attempts * interval '30 seconds',
                    lease_until = NULL, claim_token = NULL, updated_at = CURRENT_TIMESTAMP
                WHERE document_id = :id AND claim_token = :token
                """).param("state", state).param("error", error).param("pageCount", pageCount)
                .param("id", claim.documentId()).param("token", claim.token()).update() == 1;
    }

    public record Claim(UUID documentId, UUID token, int attempts) {}
}
