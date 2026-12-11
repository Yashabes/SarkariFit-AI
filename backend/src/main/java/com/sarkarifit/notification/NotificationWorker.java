package com.sarkarifit.notification;

import com.sarkarifit.eligibility.model.EligibilityDecision.Status;
import com.sarkarifit.eligibility.repository.EligibilityRepository;
import com.sarkarifit.eligibility.service.EligibilityService;
import java.time.Clock;
import java.time.ZoneId;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class NotificationWorker {
    private static final Logger log = LoggerFactory.getLogger(NotificationWorker.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private final JdbcClient jdbc;
    private final EligibilityRepository rules;
    private final EligibilityService eligibility;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public NotificationWorker(JdbcClient jdbc, EligibilityRepository rules, EligibilityService eligibility,
            TransactionTemplate transactions, Clock clock) {
        this.jdbc = jdbc;
        this.rules = rules;
        this.eligibility = eligibility;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString="${app.notifications.poll-delay:3000}", initialDelayString="${app.notifications.poll-delay:3000}")
    public void drain() {
        for (int i=0; i<32; i++) {
            if (!processNext()) break;
        }
    }

    public boolean processNext() {
        try {
            return Boolean.TRUE.equals(transactions.execute(tx -> {
                var next = jdbc.sql("""
                        SELECT id,user_id,post_id,edition,kind,prior_match,attempts FROM notification_outbox
                        WHERE state='PENDING' AND available_at<=clock_timestamp()
                        ORDER BY available_at,id LIMIT 1 FOR UPDATE SKIP LOCKED
                        """).query((r,i) -> new Work(r.getLong(1), r.getObject(2,UUID.class), r.getObject(3,UUID.class),
                                r.getString(4),r.getString(5),r.getBoolean(6),r.getInt(7))).optional();
                if (next.isEmpty()) return false;
                var work = next.get();
                try {
                    deliver(work);
                    jdbc.sql("UPDATE notification_outbox SET state='DONE' WHERE id=:id").param("id",work.id()).update();
                } catch (RuntimeException failure) {
                    throw new DeliveryFailure(work,failure);
                }
                return true;
            }));
        } catch (DeliveryFailure failure) {
            var work = failure.work;
            jdbc.sql("""
                    UPDATE notification_outbox SET attempts=attempts+1,
                        state=CASE WHEN attempts>=4 THEN 'FAILED' ELSE 'PENDING' END,
                        available_at=clock_timestamp()+interval '5 seconds' * power(2,attempts)
                    WHERE id=:id AND attempts=:attempts AND state='PENDING'
                    """).param("id",work.id()).param("attempts",work.attempts()).update();
            log.warn("In-app notification work {} failed on attempt {} ({})", work.id(), work.attempts()+1,
                    failure.getCause().getClass().getSimpleName());
            return true;
        }
    }

    private void deliver(Work work) {
        // Preference and profile writes take the same account lock.
        if (jdbc.sql("SELECT id FROM users WHERE id=:id AND enabled AND role='USER' FOR NO KEY UPDATE")
                .param("id",work.user()).query(UUID.class).optional().isEmpty()) return;
        var target = jdbc.sql("""
                SELECT p.title,coalesce(d.official_url,r.official_notice_url),coalesce(pref.in_app_enabled,true),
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
                WHERE p.id=:post AND ((:kind='CANCELLATION' AND a.cancelled AND r.published_at IS NULL AND a.notice_id::text=:edition)
                    OR (:kind<>'CANCELLATION' AND extract(epoch FROM r.published_at)::text=:edition))
                FOR SHARE OF r
                """).param("user",work.user()).param("post",work.post()).param("kind",work.kind())
                .param("edition",work.edition()).query((r,i) -> new Target(r.getString(1),r.getString(2),r.getBoolean(3),
                        r.getBoolean(4),r.getBoolean(5),r.getBoolean(6))).optional();
        if (target.isEmpty() || !target.get().enabled()) return;
        var t = target.get();
        String kind = work.kind();
        if (work.priorMatch()) {
            if (!t.amendments()) return;
        } else {
            if (!t.locationOk()) return;
            var snapshot = rules.find(work.post(),true).orElseThrow();
            var now = clock.instant();
            var today = now.atZone(ZONE).toLocalDate();
            if (snapshot.closesOn()!=null && snapshot.closesOn().isBefore(today)) return;
            var decision = eligibility.assess(work.post(),snapshot,eligibility.candidateFacts(work.user()),today,now);
            if (decision.status()==Status.CONDITIONALLY_ELIGIBLE && t.conditional()) kind="CONDITIONAL_MATCH";
            else if (decision.status()==Status.ELIGIBLE) kind="MATCH";
            else return;
        }
        jdbc.sql("""
                INSERT INTO notifications(user_id,post_id,edition,kind,title,official_url)
                VALUES (:user,:post,:edition,:kind,:title,:url) ON CONFLICT DO NOTHING
                """).param("user",work.user()).param("post",work.post()).param("edition",work.edition())
                .param("kind",kind).param("title",t.title()).param("url",t.url()).update();
    }

    private record Work(long id, UUID user, UUID post, String edition, String kind, boolean priorMatch, int attempts) {}
    private record Target(String title, String url, boolean enabled, boolean conditional, boolean amendments, boolean locationOk) {}
    private static final class DeliveryFailure extends RuntimeException {
        private final Work work;
        DeliveryFailure(Work work, RuntimeException cause) { super(cause); this.work=work; }
    }
}
