package com.sarkarifit.amendment;

import com.sarkarifit.eligibility.service.EligibilityService;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AmendmentEvaluationWorker {
    private final JdbcClient jdbc;
    private final EligibilityService eligibility;

    public AmendmentEvaluationWorker(JdbcClient jdbc, EligibilityService eligibility) {
        this.jdbc = jdbc;
        this.eligibility = eligibility;
    }

    @Scheduled(fixedDelayString="${app.amendments.evaluation-delay:1000}")
    @Transactional
    public void processNext() {
        jdbc.sql("""
                SELECT q.amendment_id,q.user_id,q.post_id FROM amendment_evaluations q
                JOIN job_posts p ON p.id=q.post_id JOIN recruitments r ON r.id=p.recruitment_id
                WHERE r.published_at IS NOT NULL
                ORDER BY q.amendment_id,q.user_id,q.post_id LIMIT 1 FOR UPDATE OF q SKIP LOCKED
                """).query((row,i) -> new Work(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                        row.getObject(3, UUID.class))).optional().ifPresent(work -> {
            eligibility.evaluate(work.post(), work.user());
            jdbc.sql("DELETE FROM amendment_evaluations WHERE amendment_id=:id AND user_id=:user AND post_id=:post")
                    .param("id", work.amendment()).param("user", work.user()).param("post", work.post()).update();
        });
    }

    private record Work(UUID amendment, UUID user, UUID post) {}
}
