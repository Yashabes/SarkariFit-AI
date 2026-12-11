package com.sarkarifit.notification;

import com.sarkarifit.profile.event.CandidateProfileChangedEvent;
import java.sql.Types;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class NotificationOutbox {
    private final JdbcClient jdbc;

    public NotificationOutbox(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void published(UUID recruitment, boolean amendment) {
        enqueue(recruitment, null, null, amendment ? "AMENDMENT" : "MATCH", null);
    }

    public void cancelled(UUID recruitment, UUID notice) {
        enqueue(recruitment, null, null, "CANCELLATION", notice.toString());
    }

    @EventListener
    public void profileChanged(CandidateProfileChangedEvent event) {
        enqueue(null, event.userId(), event.profileVersion(), "MATCH", null);
    }

    private void enqueue(UUID recruitment, UUID user, Long profileVersion, String kind, String cancellation) {
        jdbc.sql("""
                WITH audience AS (
                    SELECT u.id AS recipient,p.id AS post,
                        coalesce(:cancel,extract(epoch FROM r.published_at)::text) AS edition,
                        coalesce(:profileVersion,cp.profile_version,0) AS version,
                        (:kind <> 'MATCH' AND (
                            EXISTS (SELECT 1 FROM notifications n WHERE n.user_id=u.id AND n.post_id=p.id)
                            OR EXISTS (SELECT 1 FROM eligibility_results e WHERE e.user_id=u.id AND e.post_id=p.id
                                AND e.status IN ('ELIGIBLE','CONDITIONALLY_ELIGIBLE'))
                            OR EXISTS (SELECT 1 FROM job_matches m WHERE m.user_id=u.id AND m.post_id=p.id
                                AND m.decision->>'status' IN ('ELIGIBLE','CONDITIONALLY_ELIGIBLE'))
                        )) AS prior_match
                    FROM job_posts p JOIN recruitments r ON r.id=p.recruitment_id CROSS JOIN users u
                    LEFT JOIN candidate_profiles cp ON cp.user_id=u.id
                    LEFT JOIN notification_preferences pref ON pref.user_id=u.id
                    WHERE coalesce(pref.in_app_enabled,true) AND u.enabled AND u.role='USER' AND (cast(:user AS uuid) IS NULL OR u.id=:user)
                      AND (cast(:recruitment AS uuid) IS NULL OR r.id=:recruitment)
                      AND (:cancel IS NOT NULL OR r.published_at IS NOT NULL)
                )
                INSERT INTO notification_outbox(user_id,post_id,edition,profile_version,kind,prior_match)
                SELECT recipient,post,edition,version,:kind,prior_match FROM audience
                WHERE (:cancel IS NULL OR prior_match)
                  AND (cast(:user AS uuid) IS NULL OR NOT EXISTS (
                      SELECT 1 FROM notification_outbox earlier WHERE earlier.user_id=recipient
                        AND earlier.post_id=post AND earlier.edition=audience.edition AND earlier.prior_match))
                ON CONFLICT DO NOTHING
                """).param("cancel", cancellation, Types.VARCHAR).param("kind", kind)
                .param("profileVersion", profileVersion, Types.BIGINT)
                .param("user", user, Types.OTHER).param("recruitment", recruitment, Types.OTHER).update();
    }
}
