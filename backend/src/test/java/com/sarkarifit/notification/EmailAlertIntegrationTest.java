package com.sarkarifit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.config.AppProperties;
import com.sarkarifit.support.AbstractPostgresIntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.GenericContainer;

@AutoConfigureMockMvc
@Transactional
class EmailAlertIntegrationTest extends AbstractPostgresIntegrationTest {
    @Autowired JdbcClient jdbc;
    @Autowired NotificationOutbox outbox;
    @Autowired AlertEligibility eligibility;
    @Autowired EmailAlertWorker emailWorker;
    @Autowired AppProperties properties;
    @Autowired ObjectMapper json;
    @Autowired Clock clock;
    @Autowired MockMvc mvc;

    @Test
    void sendsDigestAndReminderThroughMailpitAndUnsubscribesWithoutLogin() throws Exception {
        try (var mailpit = new GenericContainer<>("axllent/mailpit:v1.24").withExposedPorts(1025,8025)) {
            mailpit.start();
            var smtp = new JavaMailSenderImpl();
            smtp.setHost(mailpit.getHost());
            smtp.setPort(mailpit.getMappedPort(1025));
            var worker = new EmailAlertWorker(jdbc,eligibility,new AlertMailer(smtp,properties),clock);
            var fixture = fixture("DAILY_DIGEST");
            outbox.published(fixture.recruitment(),false);
            outbox.published(fixture.recruitment(),false);
            assertThat(count(fixture.user(),"PENDING")).isEqualTo(2);
            makeDue(fixture.user());
            worker.processNext();
            assertThat(count(fixture.user(),"SENT")).isZero();
            jdbc.sql("UPDATE email_alert_outbox SET created_at=now()-interval '2 days' WHERE user_id=:u")
                    .param("u",fixture.user()).update();
            makeDue(fixture.user());
            worker.processNext();
            assertThat(count(fixture.user(),"SENT")).isEqualTo(2);
            String api = "http://"+mailpit.getHost()+":"+mailpit.getMappedPort(8025)+"/api/v1/";
            var messages = fetch(api+"messages");
            assertThat(messages.path("total").asInt()).isOne();
            var message = fetch(api+"message/"+messages.path("messages").get(0).path("ID").asText());
            assertThat(message.path("Subject").asText()).contains("daily job digest");
            assertThat(message.path("To").get(0).path("Address").asText()).isEqualTo(fixture.address());
            assertThat(message.path("Text").asText()).contains("Post A","Post B","https://example.test/notice","Unsubscribe");
            assertThat(message.path("HTML").asText()).contains("Post A","Post B","<a href=");

            outbox.scheduleReminders();
            outbox.scheduleReminders();
            makeDue(fixture.user());
            worker.processNext();
            assertThat(count(fixture.user(),"SENT")).isEqualTo(3);
            assertThat(fetch(api+"messages").path("total").asInt()).isEqualTo(2);
            String token=jdbc.sql("SELECT subscription_id FROM notification_preferences WHERE user_id=:u")
                    .param("u",fixture.user()).query(UUID.class).single().toString();
            mvc.perform(get("/api/v1/email-alerts/unsubscribe").param("token",token)).andExpect(status().isOk());
            assertThat(consent(fixture.user())).isTrue();
            mvc.perform(post("/api/v1/email-alerts/unsubscribe").param("token",token)).andExpect(status().isOk());
            assertThat(consent(fixture.user())).isFalse();
            makeDue(fixture.user());
            worker.processNext();
            assertThat(count(fixture.user(),"SKIPPED")).isOne();
            assertThat(fetch(api+"messages").path("total").asInt()).isEqualTo(2);
        }
    }

    @Test
    void suppressesUnverifiedAndStaleWorkAndRecordsBoundedSmtpRetries() {
        var fixture=fixture("IMMEDIATE");
        var smtp=new JavaMailSenderImpl();
        smtp.setHost("127.0.0.1");
        smtp.setPort(1);
        var worker=new EmailAlertWorker(jdbc,eligibility,new AlertMailer(smtp,properties),clock);
        jdbc.sql("UPDATE users SET email_verified=false WHERE id=:u").param("u",fixture.user()).update();
        outbox.published(fixture.recruitment(),false);
        assertThat(count(fixture.user(),"PENDING")).isZero();
        jdbc.sql("UPDATE users SET email_verified=true WHERE id=:u").param("u",fixture.user()).update();
        outbox.published(fixture.recruitment(),false);
        for (int i=0;i<10;i++) {
            makeDue(fixture.user());
            worker.processNext();
        }
        assertThat(count(fixture.user(),"FAILED")).isEqualTo(2);
        assertThat(jdbc.sql("""
                SELECT count(*) FROM email_delivery_attempts a JOIN email_alert_outbox e ON e.id=a.alert_id
                WHERE e.user_id=:u AND a.outcome='SMTP_ERROR'
                """).param("u",fixture.user()).query(Integer.class).single()).isEqualTo(10);
        outbox.scheduleReminders();
        jdbc.sql("UPDATE recruitments SET published_at=NULL WHERE id=:r").param("r",fixture.recruitment()).update();
        makeDue(fixture.user());
        worker.processNext();
        assertThat(count(fixture.user(),"SKIPPED")).isEqualTo(2);
        assertThat(EmailAlertWorker.digestBoundary(Instant.parse("2026-12-11T12:00:00Z"),"WEEKLY_DIGEST"))
                .isEqualTo(Instant.parse("2026-12-13T18:30:00Z"));
    }

    @Test
    void checksDeadlineOffsetsAndConsentAgainAtDelivery() {
        var fixture = fixture("WEEKLY_DIGEST");
        for (int days : java.util.List.of(7, 4, 3, 1, 0)) {
            jdbc.sql("""
                    UPDATE job_posts SET closes_on=(now() AT TIME ZONE 'Asia/Kolkata')::date+:days WHERE recruitment_id=:r
                    """).param("days",days).param("r",fixture.recruitment()).update();
            outbox.scheduleReminders();
        }
        assertThat(jdbc.sql("SELECT DISTINCT kind FROM email_alert_outbox WHERE user_id=:u")
                .param("u",fixture.user()).query(String.class).list())
                .containsExactlyInAnyOrder("DEADLINE_7","DEADLINE_3","DEADLINE_1");
        assertThat(count(fixture.user(),"PENDING")).isEqualTo(6);
        jdbc.sql("UPDATE users SET email_verified=false WHERE id=:u").param("u",fixture.user()).update();
        makeDue(fixture.user());
        emailWorker.processNext();
        assertThat(count(fixture.user(),"SKIPPED")).isEqualTo(6);
    }

    private JsonNode fetch(String url) throws Exception {
        var response=HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(url)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private void makeDue(UUID user) {
        jdbc.sql("UPDATE email_alert_outbox SET available_at=now()-interval '10 days' WHERE user_id=:u AND state='PENDING'")
                .param("u",user).update();
    }

    private boolean consent(UUID user) {
        return jdbc.sql("SELECT email_alerts_enabled FROM notification_preferences WHERE user_id=:u")
                .param("u",user).query(Boolean.class).single();
    }

    private int count(UUID user,String state) {
        return jdbc.sql("SELECT count(*) FROM email_alert_outbox WHERE user_id=:u AND state=:s")
                .param("u",user).param("s",state).query(Integer.class).single();
    }

    private Fixture fixture(String frequency) {
        UUID user=UUID.randomUUID(), org=UUID.randomUUID(), recruitment=UUID.randomUUID();
        String address=user+"@example.test";
        jdbc.sql("""
                INSERT INTO users(id,email,email_normalized,password_hash,full_name,role,email_verified)
                VALUES (:u,:email,:email,'unused','Alert Fixture','USER',true)
                """).param("u",user).param("email",address).update();
        jdbc.sql("INSERT INTO candidate_profiles(user_id,nationality) VALUES (:u,'Indian')").param("u",user).update();
        jdbc.sql("""
                INSERT INTO notification_preferences(user_id,in_app_enabled,email_alerts_enabled,alert_frequency)
                VALUES (:u,false,true,:frequency)
                """).param("u",user).param("frequency",frequency).update();
        jdbc.sql("INSERT INTO organizations VALUES (:id,:code,'Board','https://example.test')")
                .param("id",org).param("code",org.toString()).update();
        jdbc.sql("""
                INSERT INTO recruitments(id,organization_id,notice_number,title,official_notice_url,published_at)
                VALUES (:r,:org,'1','Notice','https://example.test/notice',now())
                """).param("r",recruitment).param("org",org).update();
        for (String code : java.util.List.of("A","B")) {
            UUID post=UUID.randomUUID();
            jdbc.sql("""
                    INSERT INTO job_posts(id,recruitment_id,code,title,category,closes_on)
                    VALUES (:p,:r,:code,:title,'Technical',(now() AT TIME ZONE 'Asia/Kolkata')::date+7)
                    """).param("p",post).param("r",recruitment).param("code",code).param("title","Post "+code).update();
            jdbc.sql("""
                    INSERT INTO post_eligibility_policies(post_id,policy) VALUES (:p,
                    '{"mandatory":{"type":"ATTRIBUTE","attribute":"NATIONALITY","accepted":["Indian"],"evidence":{"section":"Eligibility"}}}')
                    """).param("p",post).update();
        }
        return new Fixture(user,recruitment,address);
    }
    private record Fixture(UUID user,UUID recruitment,String address) {}
}
