package com.sarkarifit.ai.service;

import com.sarkarifit.ai.rag.RagSettings;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AiRequestBudget {

    private final JdbcClient jdbc;
    private final RagSettings settings;

    public AiRequestBudget(JdbcClient jdbc, RagSettings settings) {
        this.jdbc = jdbc;
        this.settings = settings;
    }

    public boolean acquire(UUID owner) {
        return jdbc.sql("""
                INSERT INTO chat_rates (owner_id, minute_bucket, requests)
                VALUES (:owner, floor(extract(epoch FROM CURRENT_TIMESTAMP) / 60)::bigint, 1)
                ON CONFLICT (owner_id) DO UPDATE SET minute_bucket = EXCLUDED.minute_bucket,
                    requests = CASE WHEN chat_rates.minute_bucket = EXCLUDED.minute_bucket
                                    THEN chat_rates.requests + 1 ELSE 1 END
                WHERE chat_rates.minute_bucket <> EXCLUDED.minute_bucket OR chat_rates.requests < :limit
                """).param("owner", owner).param("limit", settings.requestsPerMinute()).update() == 1;
    }
}
