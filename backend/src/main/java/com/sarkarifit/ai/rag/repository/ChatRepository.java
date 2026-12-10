package com.sarkarifit.ai.rag.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.ai.rag.model.Chat.Answer;
import com.sarkarifit.ai.rag.model.Chat.Session;
import com.sarkarifit.ai.rag.model.Chat.Turn;
import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ChatRepository {

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    public ChatRepository(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public Session create(UUID owner, UUID document, UUID post) {
        return jdbc.sql("""
                INSERT INTO chat_sessions (id, owner_id, document_id, post_id)
                VALUES (:id, :owner, :document, :post) RETURNING *
                """).param("id", UUID.randomUUID()).param("owner", owner).param("document", document, Types.OTHER)
                .param("post", post, Types.OTHER).query(this::session).single();
    }

    public Session get(UUID owner, UUID id) {
        return jdbc.sql("SELECT * FROM chat_sessions WHERE owner_id = :owner AND id = :id")
                .param("owner", owner).param("id", id).query(this::session).optional()
                .orElseThrow(() -> new ResourceNotFoundException("Chat session was not found."));
    }

    public List<Turn> history(UUID id, String version) {
        return jdbc.sql("""
                SELECT turn, question, response::text, created_at FROM chat_messages
                WHERE session_id = :id AND evidence_version IS NOT DISTINCT FROM :version ORDER BY turn
                """).param("id", id).param("version", version, Types.VARCHAR)
                .query((row, index) -> new Turn(row.getInt("turn"), row.getString("question"),
                        read(row.getString("response")), row.getObject("created_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    public List<String> earlierQuestions(UUID id, String version) {
        return jdbc.sql("""
                SELECT question FROM (
                    SELECT turn, question FROM chat_messages WHERE session_id = :id
                    AND evidence_version IS NOT DISTINCT FROM :version ORDER BY turn DESC LIMIT 2
                ) recent ORDER BY turn
                """).param("id", id).param("version", version, Types.VARCHAR).query(String.class).list();
    }

    public void append(UUID owner, Session session, String version, String question, Answer answer) {
        int updated = jdbc.sql("""
                UPDATE chat_sessions SET turns = turns + 1
                WHERE id = :id AND owner_id = :owner AND turns = :turn
                """).param("id", session.id()).param("owner", owner).param("turn", session.turns()).update();
        if (updated != 1) {
            throw new ConflictException("Another message was saved first. Reload the session and retry.");
        }
        jdbc.sql("""
                INSERT INTO chat_messages(session_id, turn, evidence_version, question, response)
                VALUES (:id, :turn, :version, :question, CAST(:answer AS jsonb))
                """).param("id", session.id()).param("turn", session.turns() + 1)
                .param("version", version, Types.VARCHAR).param("question", question).param("answer", write(answer)).update();
    }

    public boolean acquire(UUID owner, int limit) {
        return jdbc.sql("""
                INSERT INTO chat_rates (owner_id, minute_bucket, requests)
                VALUES (:owner, floor(extract(epoch FROM CURRENT_TIMESTAMP) / 60)::bigint, 1)
                ON CONFLICT (owner_id) DO UPDATE SET minute_bucket = EXCLUDED.minute_bucket,
                    requests = CASE WHEN chat_rates.minute_bucket = EXCLUDED.minute_bucket
                                    THEN chat_rates.requests + 1 ELSE 1 END
                WHERE chat_rates.minute_bucket <> EXCLUDED.minute_bucket OR chat_rates.requests < :limit
                """).param("owner", owner).param("limit", limit).update() == 1;
    }

    private Session session(ResultSet row, int index) throws SQLException {
        return new Session(row.getObject("id", UUID.class), row.getObject("document_id", UUID.class),
                row.getObject("post_id", UUID.class), row.getObject("created_at", OffsetDateTime.class).toInstant(),
                row.getInt("turns"));
    }

    private Answer read(String json) {
        try {
            return mapper.readValue(json, Answer.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored chat answer could not be read.");
        }
    }

    private String write(Answer answer) {
        try {
            return mapper.writeValueAsString(answer);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Chat answer could not be serialized.");
        }
    }
}
