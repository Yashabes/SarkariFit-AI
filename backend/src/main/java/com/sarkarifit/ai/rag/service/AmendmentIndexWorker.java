package com.sarkarifit.ai.rag.service;

import com.sarkarifit.ai.rag.provider.RagProvider;
import com.sarkarifit.ai.rag.repository.RagSourceRepository;
import java.util.List;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AmendmentIndexWorker {
    private final JdbcClient jdbc;
    private final RagSourceRepository sources;
    private final RagIndexer indexer;
    private final TransactionTemplate indexTransaction;
    private final ObjectProvider<RagProvider> providers;

    public AmendmentIndexWorker(JdbcClient jdbc, RagSourceRepository sources, RagIndexer indexer,
            ObjectProvider<RagProvider> providers, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.sources = sources;
        this.indexer = indexer;
        this.providers = providers;
        indexTransaction = new TransactionTemplate(manager);
        indexTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Scheduled(fixedDelayString="${app.amendments.index-delay:5000}")
    @Transactional
    public void processNext() {
        var provider = providers.getIfAvailable();
        if (provider == null) return;
        jdbc.sql("""
                SELECT q.amendment_id,q.post_id,a.revised_document FROM amendment_indexes q
                JOIN recruitment_amendments a ON a.notice_id=q.amendment_id WHERE q.available_at<=now()
                ORDER BY q.available_at,q.post_id LIMIT 1 FOR UPDATE OF q SKIP LOCKED
                """).query((rs,i) -> new Work(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class))).optional().ifPresent(work -> {
            var source = sources.findOfficialSources(List.of(work.post())).get(work.post());
            if (source != null && source.documentId().equals(work.document())) {
                try {
                    indexTransaction.executeWithoutResult(tx -> indexer.ensureIndexed(null, source, provider));
                } catch (com.sarkarifit.common.exception.SarkariFitException ex) {
                    jdbc.sql("""
                            UPDATE amendment_indexes SET available_at=now()+interval '5 minutes'
                            WHERE amendment_id=:id AND post_id=:post
                            """).param("id", work.amendment()).param("post", work.post()).update();
                    return;
                }
            }
            jdbc.sql("DELETE FROM amendment_indexes WHERE amendment_id=:id AND post_id=:post")
                    .param("id", work.amendment()).param("post", work.post()).update();
        });
    }

    private record Work(UUID amendment, UUID post, UUID document) {}
}
