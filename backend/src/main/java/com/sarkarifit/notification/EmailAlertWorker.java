package com.sarkarifit.notification;

import jakarta.mail.MessagingException;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmailAlertWorker {
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private final JdbcClient jdbc;
    private final AlertEligibility eligibility;
    private final AlertMailer mail;
    private final Clock clock;

    public EmailAlertWorker(JdbcClient jdbc, AlertEligibility eligibility, AlertMailer mail, Clock clock) {
        this.jdbc = jdbc;
        this.eligibility = eligibility;
        this.mail = mail;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString="${app.alerts.email-delay:3000}", initialDelayString="${app.alerts.initial-delay:15000}")
    @Transactional
    public void processNext() {
        // Serialize delivery with preference changes and other senders for the same recipient.
        var lockedUser = jdbc.sql("""
                SELECT u.id FROM users u
                JOIN LATERAL (SELECT available_at FROM email_alert_outbox WHERE user_id=u.id AND state='PENDING'
                    AND available_at<=now() ORDER BY available_at,id LIMIT 1) due ON true
                ORDER BY due.available_at,u.id LIMIT 1 FOR NO KEY UPDATE OF u SKIP LOCKED
                """).query(UUID.class).optional();
        if (lockedUser.isEmpty()) return;
        var user = jdbc.sql("""
                SELECT u.id,u.email,u.enabled AND u.email_verified AND u.role='USER' AND coalesce(p.email_alerts_enabled,false),
                    p.subscription_id,p.alert_frequency
                FROM users u LEFT JOIN notification_preferences p ON p.user_id=u.id WHERE u.id=:id
                """).param("id",lockedUser.get()).query((r,i) -> new Recipient(r.getObject(1,UUID.class),r.getString(2),
                        r.getBoolean(3),r.getObject(4,UUID.class),r.getString(5))).single();
        var rows = jdbc.sql("""
                SELECT id,post_id,edition,kind,prior_match,subscription_id,created_at,attempts
                FROM email_alert_outbox WHERE user_id=:user AND state='PENDING' AND available_at<=now()
                ORDER BY available_at,id LIMIT 40 FOR UPDATE
                """).param("user",user.id()).query((r,i) -> new Row(r.getLong(1),r.getObject(2,UUID.class),r.getString(3),
                        r.getString(4),r.getBoolean(5),r.getObject(6,UUID.class),r.getObject(7,OffsetDateTime.class).toInstant(),
                        r.getInt(8))).list();
        var delivery = new ArrayList<Row>();
        var contents = new ArrayList<AlertEligibility.Content>();
        var keys = new HashSet<String>();
        String batchFrequency = null;
        for (var row : rows) {
            if (!user.consent() || !row.subscription().equals(user.subscription()) || sent(user.id(),row)) {
                skip(row);
                continue;
            }
            String frequency = row.kind().startsWith("DEADLINE_") ? "IMMEDIATE" : user.frequency();
            Instant due = digestBoundary(row.created(),frequency);
            if (due.isAfter(clock.instant())) {
                jdbc.sql("UPDATE email_alert_outbox SET available_at=:due WHERE id=:id")
                        .param("due",due.atOffset(java.time.ZoneOffset.UTC)).param("id",row.id()).update();
                continue;
            }
            if (batchFrequency!=null && !batchFrequency.equals(frequency)) continue;
            var content = eligibility.resolve(user.id(),row.post(),row.edition(),row.kind(),row.priorMatch(),true);
            if (content == null) {
                skip(row);
                continue;
            }
            if (!keys.add(row.post()+":"+row.edition())) continue;
            batchFrequency = frequency;
            delivery.add(row);
            contents.add(content);
            if ("IMMEDIATE".equals(frequency)) break;
        }
        if (delivery.isEmpty()) return;
        boolean accepted;
        try {
            mail.send(user.address(),user.subscription(),batchFrequency,contents);
            accepted = true;
        } catch (MailException | MessagingException ex) {
            accepted = false;
        }
        for (var row : delivery) {
            jdbc.sql("INSERT INTO email_delivery_attempts(alert_id,attempt,outcome) VALUES (:id,:attempt,:outcome)")
                    .param("id",row.id()).param("attempt",row.attempts()+1).param("outcome",accepted?"ACCEPTED":"SMTP_ERROR").update();
            jdbc.sql("""
                    UPDATE email_alert_outbox SET attempts=attempts+1,state=CASE WHEN :accepted THEN 'SENT'
                        WHEN attempts>=4 THEN 'FAILED' ELSE 'PENDING' END,
                        available_at=clock_timestamp()+interval '30 seconds'*power(2,attempts) WHERE id=:id
                    """).param("accepted",accepted).param("id",row.id()).update();
        }
    }

    static Instant digestBoundary(Instant created, String frequency) {
        var date = created.atZone(ZONE).toLocalDate();
        return switch (frequency) {
            case "DAILY_DIGEST" -> date.plusDays(1).atStartOfDay(ZONE).toInstant();
            case "WEEKLY_DIGEST" -> date.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).atStartOfDay(ZONE).toInstant();
            default -> created;
        };
    }

    private boolean sent(UUID user, Row row) {
        return jdbc.sql("""
                SELECT EXISTS(SELECT 1 FROM email_alert_outbox WHERE user_id=:u AND post_id=:p AND edition=:e AND state='SENT')
                """).param("u",user).param("p",row.post()).param("e",row.edition()).query(Boolean.class).single();
    }

    private void skip(Row row) {
        jdbc.sql("UPDATE email_alert_outbox SET state='SKIPPED' WHERE id=:id").param("id",row.id()).update();
    }

    private record Recipient(UUID id, String address, boolean consent, UUID subscription, String frequency) {}
    private record Row(long id, UUID post, String edition, String kind, boolean priorMatch, UUID subscription,
            Instant created, int attempts) {}
}
