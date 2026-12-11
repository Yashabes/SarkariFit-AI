package com.sarkarifit.notification;

import com.sarkarifit.eligibility.model.EligibilityDecision.Status;
import com.sarkarifit.eligibility.repository.EligibilityRepository;
import com.sarkarifit.eligibility.service.EligibilityService;
import java.time.Clock;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class AlertEligibility {
    public record Content(String kind, String title, String url) {}
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private final JdbcClient jdbc;
    private final EligibilityRepository rules;
    private final EligibilityService eligibility;
    private final Clock clock;

    public AlertEligibility(JdbcClient jdbc, EligibilityRepository rules, EligibilityService eligibility, Clock clock) {
        this.jdbc=jdbc;
        this.rules=rules;
        this.eligibility=eligibility;
        this.clock=clock;
    }

    public Content resolve(UUID user, UUID post, String edition, String eventKind, boolean priorMatch, boolean email) {
        // Preference and profile writes take the same account lock.
        if (jdbc.sql("SELECT id FROM users WHERE id=:id AND enabled AND role='USER' FOR NO KEY UPDATE")
                .param("id",user).query(UUID.class).optional().isEmpty()) return null;
        var target = jdbc.sql("""
                SELECT p.title,coalesce(d.official_url,r.official_notice_url),CASE WHEN :email THEN coalesce(pref.email_alerts_enabled,false) ELSE coalesce(pref.in_app_enabled,true) END,
                    coalesce(pref.conditional_matches_enabled,false),coalesce(pref.amendment_alerts_enabled,true),
                    (coalesce(j.willing_to_relocate,true) OR NOT EXISTS (SELECT 1 FROM job_preference_locations loc
                      WHERE loc.job_preference_id=j.id) OR EXISTS (SELECT 1 FROM job_preference_locations loc
                      WHERE loc.job_preference_id=j.id AND lower(loc.location_name)=lower(p.location))) AS location_ok
                FROM job_posts p JOIN recruitments r ON r.id=p.recruitment_id
                LEFT JOIN notification_preferences pref ON pref.user_id=:user
                LEFT JOIN job_preferences j ON j.user_id=:user
                LEFT JOIN LATERAL (SELECT a.notice_id,a.cancelled,a.revised_document FROM recruitment_amendments a
                    WHERE a.recruitment_id=r.id AND a.activated_at IS NOT NULL ORDER BY version_no DESC LIMIT 1) a ON true
                LEFT JOIN documents d ON d.id=a.revised_document
                WHERE p.id=:post AND (:kind NOT LIKE 'DEADLINE_%' OR (coalesce(pref.deadline_reminders_enabled,true)
                    AND :kind='DEADLINE_'||(p.closes_on-(now() AT TIME ZONE 'Asia/Kolkata')::date))) AND ((:kind='CANCELLATION' AND a.cancelled AND r.published_at IS NULL AND a.notice_id::text=:edition)
                    OR (:kind<>'CANCELLATION' AND extract(epoch FROM r.published_at)::text=split_part(:edition,'/',1)))
                FOR SHARE OF r
                """).param("email",email).param("user",user).param("post",post).param("kind",eventKind)
                .param("edition",edition).query((r,i) -> new Target(r.getString(1),r.getString(2),r.getBoolean(3),
                        r.getBoolean(4),r.getBoolean(5),r.getBoolean(6))).optional();
        if (target.isEmpty() || !target.get().enabled()) return null;
        var t = target.get();
        String kind = eventKind;
        if (priorMatch) {
            if (!t.amendments()) return null;
        } else {
            if (!t.locationOk()) return null;
            var snapshot = rules.find(post,true).orElseThrow();
            var now = clock.instant();
            var today = now.atZone(ZONE).toLocalDate();
            if (snapshot.closesOn()!=null && snapshot.closesOn().isBefore(today)) return null;
            var decision = eligibility.assess(post,snapshot,eligibility.candidateFacts(user),today,now);
            if (decision.status()==Status.CONDITIONALLY_ELIGIBLE && t.conditional()) kind="CONDITIONAL_MATCH";
            else if (decision.status()==Status.ELIGIBLE) kind="MATCH";
            else return null;
        }
        if (eventKind.startsWith("DEADLINE_")) kind = eventKind;
        return new Content(kind, t.title(), t.url());
    }
    private record Target(String title, String url, boolean enabled, boolean conditional, boolean amendments, boolean locationOk) {}
}
