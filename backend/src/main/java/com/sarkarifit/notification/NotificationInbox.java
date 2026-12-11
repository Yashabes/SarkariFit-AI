package com.sarkarifit.notification;

import com.sarkarifit.common.api.PageResponse;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class NotificationInbox {
    public record Item(UUID id, UUID postId, String kind, String title, String officialUrl, Instant createdAt, Instant readAt) {}
    private final JdbcClient jdbc;

    public NotificationInbox(JdbcClient jdbc) { this.jdbc=jdbc; }

    public PageResponse<Item> list(UUID user, PageRequest page) {
        var items = jdbc.sql("""
                SELECT * FROM notifications WHERE user_id=:user ORDER BY created_at DESC,id DESC LIMIT :size OFFSET :offset
                """).param("user",user).param("size",page.getPageSize()).param("offset",page.getOffset())
                .query(this::item).list();
        long total = jdbc.sql("SELECT count(*) FROM notifications WHERE user_id=:user")
                .param("user",user).query(Long.class).single();
        return PageResponse.from(new PageImpl<>(items,page,total));
    }

    public long unread(UUID user) {
        return jdbc.sql("SELECT count(*) FROM notifications WHERE user_id=:user AND read_at IS NULL")
                .param("user",user).query(Long.class).single();
    }

    public Item mark(UUID user, UUID id, boolean read) {
        return jdbc.sql("""
                UPDATE notifications SET read_at=CASE WHEN :read THEN coalesce(read_at,clock_timestamp()) END
                WHERE user_id=:user AND id=:id RETURNING *
                """).param("user",user).param("id",id).param("read",read).query(this::item).optional()
                .orElseThrow(() -> new ResourceNotFoundException("Notification was not found."));
    }

    public int readAll(UUID user) {
        return jdbc.sql("UPDATE notifications SET read_at=clock_timestamp() WHERE user_id=:user AND read_at IS NULL")
                .param("user",user).update();
    }

    private Item item(ResultSet row, int number) throws SQLException {
        var read = row.getObject("read_at",OffsetDateTime.class);
        return new Item(row.getObject("id",UUID.class),row.getObject("post_id",UUID.class),row.getString("kind"),
                row.getString("title"),row.getString("official_url"),row.getObject("created_at",OffsetDateTime.class).toInstant(),
                read==null ? null : read.toInstant());
    }
}
