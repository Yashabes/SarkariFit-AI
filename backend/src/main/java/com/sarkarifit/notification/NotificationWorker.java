package com.sarkarifit.notification;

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
    private final JdbcClient jdbc;
    private final AlertEligibility evaluator;
    private final TransactionTemplate transactions;

    public NotificationWorker(JdbcClient jdbc, AlertEligibility evaluator, TransactionTemplate transactions) {
        this.jdbc = jdbc;
        this.evaluator = evaluator;
        this.transactions = transactions;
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
        var content = evaluator.resolve(work.user(), work.post(), work.edition(), work.kind(), work.priorMatch(), false);
        if (content == null) return;
        jdbc.sql("""
                INSERT INTO notifications(user_id,post_id,edition,kind,title,official_url)
                VALUES (:user,:post,:edition,:kind,:title,:url) ON CONFLICT DO NOTHING
                """).param("user",work.user()).param("post",work.post()).param("edition",work.edition())
                .param("kind",content.kind()).param("title",content.title()).param("url",content.url()).update();
    }

    private record Work(long id, UUID user, UUID post, String edition, String kind, boolean priorMatch, int attempts) {}
    private static final class DeliveryFailure extends RuntimeException {
        private final Work work;
        DeliveryFailure(Work work, RuntimeException cause) { super(cause); this.work=work; }
    }
}
