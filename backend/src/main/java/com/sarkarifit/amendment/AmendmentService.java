package com.sarkarifit.amendment;

import com.sarkarifit.notification.NotificationOutbox;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.discovery.model.Discovery.Kind;
import com.sarkarifit.discovery.model.Discovery.NoticeState;
import com.sarkarifit.discovery.repository.DiscoveryNotices;
import com.sarkarifit.discovery.service.DiscoveryIntake;
import com.sarkarifit.recruitment.repository.CatalogReviewRepository;
import com.sarkarifit.recruitment.service.RecruitmentCatalog;
import java.io.IOException;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AmendmentService {
    private final JdbcClient jdbc;
    private final NotificationOutbox outbox;
    private final DiscoveryNotices notices;
    private final DiscoveryIntake intake;
    private final CatalogReviewRepository review;
    private final RecruitmentCatalog catalog;
    private final ObjectMapper json;

    public AmendmentService(JdbcClient jdbc, DiscoveryNotices notices, DiscoveryIntake intake,
            CatalogReviewRepository review, RecruitmentCatalog catalog, ObjectMapper json, NotificationOutbox outbox) {
        this.outbox = outbox;
        this.jdbc = jdbc;
        this.notices = notices;
        this.intake = intake;
        this.review = review;
        this.catalog = catalog;
        this.json = json;
    }

    @Transactional(rollbackFor = IOException.class)
    public JsonNode link(UUID noticeId, UUID recruitment, UUID admin, String reason) throws IOException {
        var staged = notices.lock(noticeId);
        var notice = staged.notice();
        review.lockRecruitment(recruitment);
        if (notice.state() == NoticeState.IMPORTED && recruitment.equals(notice.recruitmentId())) {
            return details(noticeId);
        }
        if (notice.state() != NoticeState.NEEDS_REVIEW || notice.kind() == Kind.NOTICE) {
            throw new ConflictException("Select a reviewed amendment candidate from the inbox.");
        }
        boolean published = jdbc.sql("SELECT published_at IS NOT NULL FROM recruitments WHERE id=:id")
                .param("id", recruitment).query(Boolean.class).single();
        if (!published) {
            throw new ConflictException("Select the currently published original recruitment.");
        }
        review.requireApprovedIfDocumentLinked(recruitment);
        var prior = review.latestOfficialDocument(recruitment);
        var before = review.snapshot(recruitment);
        catalog.unpublish(recruitment);
        var revised = intake.attachDocument(staged, admin, recruitment);
        jdbc.sql("""
                INSERT INTO recruitment_amendments(notice_id,recruitment_id,version_no,prior_document,revised_document,
                    before_catalog,link_reason,linked_by)
                SELECT :notice,:r,coalesce(max(version_no),1)+1,:prior,:doc,cast(:before AS jsonb),:reason,:admin
                FROM recruitment_amendments WHERE recruitment_id=:r
                """).param("notice", noticeId).param("r", recruitment).param("prior", prior.orElse(null), java.sql.Types.OTHER)
                .param("doc", revised.documentId()).param("before", before.catalog().toString())
                .param("reason", reason.strip()).param("admin", admin).update();
        return details(noticeId);
    }

    @Transactional
    public JsonNode activate(UUID id, UUID admin, String reason, String fingerprint) {
        var notice = notices.lock(id).notice();
        UUID recruitment = notice.recruitmentId();
        if (recruitment == null) throw missing();
        review.lockRecruitment(recruitment);
        var version = details(id);
        if (version.hasNonNull("activated_at")) return version;
        var after = review.snapshot(recruitment);
        if (!fingerprint.equals(after.fingerprint()) ||
                review.latestOfficialDocument(recruitment).filter(notice.documentId()::equals).isEmpty()) {
            throw new ConflictException("The evidence or catalog changed. Review the current version.");
        }
        boolean cancelled = notice.kind() == Kind.CANCELLATION;
        if (cancelled) {
            boolean readable = jdbc.sql("SELECT state='SUCCEEDED' FROM ingestion_jobs WHERE document_id=:doc")
                    .param("doc", notice.documentId()).query(Boolean.class).single();
            if (!readable) throw new ConflictException("Verify readable cancellation evidence before activation.");
        }
        jdbc.sql("""
                UPDATE recruitment_amendments SET activated_by=:admin, activated_at=clock_timestamp(),
                    activation_reason=:reason, after_catalog=cast(:after AS jsonb), cancelled=:cancel WHERE notice_id=:id
                """).param("admin", admin).param("reason", reason.strip()).param("after", after.catalog().toString())
                .param("cancel", cancelled).param("id", id).update();
        if (!cancelled) {
            catalog.publishVersion(recruitment, true);
            jdbc.sql("""
                    INSERT INTO amendment_indexes(amendment_id,post_id)
                    SELECT :id,id FROM job_posts WHERE recruitment_id=:r
                    """).param("id", id).param("r", recruitment).update();
            jdbc.sql("""
                    INSERT INTO amendment_evaluations(amendment_id,user_id,post_id)
                    SELECT :id, seen.user_id, p.id FROM job_posts p JOIN
                      (SELECT user_id,post_id FROM eligibility_results UNION SELECT user_id,post_id FROM job_matches) seen
                      ON seen.post_id=p.id WHERE p.recruitment_id=:r ON CONFLICT DO NOTHING
                    """).param("id", id).param("r", recruitment).update();
        }
        if (cancelled) {
            outbox.cancelled(recruitment, id);
            jdbc.sql("DELETE FROM amendment_evaluations q USING job_posts p WHERE q.post_id=p.id AND p.recruitment_id=:r")
                    .param("r", recruitment).update();
        }
        jdbc.sql("DELETE FROM job_matches m USING job_posts p WHERE m.post_id=p.id AND p.recruitment_id=:r")
                .param("r", recruitment).update();
        jdbc.sql("DELETE FROM eligibility_results e USING job_posts p WHERE e.post_id=p.id AND p.recruitment_id=:r")
                .param("r", recruitment).update();
        return details(id);
    }

    public JsonNode details(UUID id) {
        String data = jdbc.sql("""
                SELECT (to_jsonb(a) || jsonb_build_object('pendingEvaluations',
                    (SELECT count(*) FROM amendment_evaluations WHERE amendment_id=a.notice_id)))::text
                FROM recruitment_amendments a WHERE a.notice_id=:id
                """).param("id", id).query(String.class).optional().orElseThrow(AmendmentService::missing);
        try {
            var result = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(data);
            if (!result.hasNonNull("activated_at")) {
                var current = review.snapshot(UUID.fromString(result.required("recruitment_id").asText()));
                result.put("catalogFingerprint", current.fingerprint());
                result.set("draftCatalog", current.catalog());
            }
            var currentCatalog = result.hasNonNull("after_catalog") ? result.get("after_catalog") : result.get("draftCatalog");
            result.set("postChanges", postChanges(result.required("before_catalog"), currentCatalog));
            return result;
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to read amendment record.", ex);
        }
    }

    private JsonNode postChanges(JsonNode before, JsonNode after) {
        var changes = json.createArrayNode();
        var originals = new java.util.LinkedHashMap<String, JsonNode>();
        before.required("posts").forEach(post -> originals.put(post.required("id").asText(), post));
        for (var post : after.required("posts")) {
            String id = post.required("id").asText();
            var original = originals.remove(id);
            if (post.equals(original)) continue;
            var change = changes.addObject().put("postId", id).put("change", original == null ? "ADDED" : "UPDATED");
            var fields = change.putArray("fields");
            post.fieldNames().forEachRemaining(field -> {
                if (original == null || !post.path(field).equals(original.path(field))) fields.add(field);
            });
            if (original != null) original.fieldNames().forEachRemaining(field -> {
                if (!post.has(field)) fields.add(field);
            });
        }
        originals.keySet().forEach(id -> changes.addObject().put("postId", id).put("change", "REMOVED"));
        return changes;
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("Linked amendment was not found.");
    }
}
