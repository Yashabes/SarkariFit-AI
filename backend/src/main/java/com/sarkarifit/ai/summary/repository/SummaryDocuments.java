package com.sarkarifit.ai.summary.repository;

import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.document.dto.DocumentPage;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SummaryDocuments {

    private final JdbcClient jdbc;

    public SummaryDocuments(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Source accessible(UUID id, UUID caller, boolean adminRoute, boolean earlier) {
        Source source = find(id);
        boolean allowed = adminRoute ? source.official()
                : source.official() ? source.published() && (earlier ? source.historicallyApproved() : source.active())
                : caller.equals(source.uploader());
        if (!allowed) {
            throw missing();
        }
        return source;
    }

    public Source find(UUID id) {
        return jdbc.sql("""
                SELECT d.id, d.uploader_id, d.recruitment_id, d.file_name, d.official_url, d.sha256, d.created_at,
                       coalesce(j.state, 'PENDING') AS state,
                       r.published_at IS NOT NULL AS published,
                       EXISTS (SELECT 1 FROM extraction_runs x WHERE x.document_id = d.id
                               AND x.state = 'APPROVED' AND x.reviewed_at <= r.published_at) AS historically_approved,
                       (r.published_at IS NOT NULL AND d.id = (
                           SELECT id FROM documents latest WHERE latest.recruitment_id = r.id AND latest.scope = 'OFFICIAL'
                           ORDER BY latest.created_at DESC, latest.id DESC LIMIT 1
                       ) AND coalesce((
                           SELECT x.state = 'APPROVED' AND x.reviewed_at <= r.published_at
                           FROM extraction_runs x WHERE x.document_id = d.id
                           ORDER BY x.created_at DESC, x.id DESC LIMIT 1
                       ), false)) AS active
                FROM documents d LEFT JOIN ingestion_jobs j ON j.document_id = d.id
                LEFT JOIN recruitments r ON r.id = d.recruitment_id
                WHERE d.id = :id
                """).param("id", id).query((row, index) ->
                new Source(row.getObject("id", UUID.class), row.getObject("uploader_id", UUID.class),
                        row.getObject("recruitment_id", UUID.class), row.getString("file_name"),
                        row.getString("official_url"), row.getString("sha256"), row.getString("state"),
                        row.getObject("created_at", OffsetDateTime.class), row.getBoolean("published"),
                        row.getBoolean("historically_approved"), row.getBoolean("active")))
                .optional().orElseThrow(SummaryDocuments::missing);
    }

    public List<DocumentPage> pages(UUID id) {
        return jdbc.sql("""
                SELECT page_number, extracted_text, ocr_required
                FROM document_pages WHERE document_id = :id ORDER BY page_number
                """).param("id", id).query((row, index) -> new DocumentPage(row.getInt("page_number"),
                row.getString("extracted_text"), row.getBoolean("ocr_required"))).list();
    }

    public long readableLength(UUID id) {
        return jdbc.sql("""
                SELECT coalesce(sum(char_length(extracted_text)), 0) FROM document_pages
                WHERE document_id = :id AND NOT ocr_required
                """).param("id", id).query(Long.class).single();
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("Summary document was not found.");
    }

    public record Source(UUID id, UUID uploader, UUID recruitment, String title, String url, String checksum, String state,
            OffsetDateTime createdAt, boolean published, boolean historicallyApproved, boolean active) {
        public boolean official() {
            return recruitment != null;
        }

        public boolean processed() {
            return "SUCCEEDED".equals(state) || "NEEDS_REVIEW".equals(state);
        }
    }
}
