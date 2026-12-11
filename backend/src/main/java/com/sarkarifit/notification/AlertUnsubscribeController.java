package com.sarkarifit.notification;

import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/email-alerts/unsubscribe")
public class AlertUnsubscribeController {
    private final JdbcClient jdbc;

    public AlertUnsubscribeController(JdbcClient jdbc) { this.jdbc=jdbc; }

    @GetMapping(produces=MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> confirm(@RequestParam UUID token) {
        String page = """
                <!doctype html><html lang="en"><title>SarkariFit AI email preferences</title>
                <h1>Unsubscribe from SarkariFit AI job alerts</h1>
                <form method="post" action="/api/v1/email-alerts/unsubscribe">
                <input type="hidden" name="token" value="%s"><button>Unsubscribe</button></form></html>
                """.formatted(token);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("Referrer-Policy","no-referrer").body(page);
    }

    @PostMapping(produces=MediaType.TEXT_PLAIN_VALUE)
    @Transactional
    public ResponseEntity<String> unsubscribe(@RequestParam UUID token) {
        jdbc.sql("""
                SELECT u.id FROM users u JOIN notification_preferences p ON p.user_id=u.id
                WHERE p.subscription_id=:token FOR NO KEY UPDATE OF u
                """).param("token",token).query(UUID.class).optional().ifPresent(user ->
                jdbc.sql("""
                        UPDATE notification_preferences SET email_alerts_enabled=false,version=version+1,
                            updated_at=clock_timestamp() WHERE user_id=:user AND subscription_id=:token AND email_alerts_enabled
                        """).param("user",user).param("token",token).update());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body("This subscription is unsubscribed from job alert emails.");
    }
}
