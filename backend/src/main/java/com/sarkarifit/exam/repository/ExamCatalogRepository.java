package com.sarkarifit.exam.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ExamCatalogRepository {

    private final JdbcClient jdbc;

    public ExamCatalogRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Map<UUID, PublishedPost> findPublished(List<UUID> ids) {
        return jdbc.sql("""
                SELECT p.id, p.title, o.name AS organization, r.title AS notice_title, r.notice_number, r.official_notice_url,
                       p.opens_on, p.closes_on, e.qualification_level, e.qualification_details,
                       e.minimum_age, e.maximum_age, e.age_cutoff_date, e.official_reference,
                       EXISTS (SELECT 1 FROM documents d WHERE d.recruitment_id = r.id AND d.scope = 'OFFICIAL') AS pdf
                FROM job_posts p JOIN recruitments r ON r.id = p.recruitment_id
                JOIN organizations o ON o.id = r.organization_id
                LEFT JOIN eligibility_rules e ON e.post_id = p.id
                WHERE r.published_at IS NOT NULL AND p.id IN (:ids)
                """).param("ids", ids).query((row, index) -> new PublishedPost(row.getObject("id", UUID.class),
                row.getString("title"), row.getString("organization"), row.getString("notice_title"),
                row.getString("notice_number"), row.getString("official_notice_url"), row.getBoolean("pdf"),
                row.getString("qualification_level"), row.getString("qualification_details"),
                row.getObject("minimum_age", Integer.class), row.getObject("maximum_age", Integer.class),
                row.getObject("age_cutoff_date", LocalDate.class), row.getString("official_reference"),
                row.getObject("opens_on", LocalDate.class), row.getObject("closes_on", LocalDate.class))).list().stream()
                .collect(Collectors.toMap(PublishedPost::id, Function.identity()));
    }

    public record PublishedPost(UUID id, String title, String organization, String noticeTitle,
            String noticeNumber, String noticeUrl, boolean hasOfficialPdf, String qualificationLevel,
            String qualificationDetails, Integer minimumAge, Integer maximumAge, LocalDate ageCutoff,
            String officialReference, LocalDate opensOn, LocalDate closesOn) {}
}
