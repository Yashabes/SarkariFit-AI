package com.sarkarifit.eligibility;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.auth.security.JwtService;
import com.sarkarifit.recruitment.repository.CatalogReviewRepository;
import com.sarkarifit.support.AbstractPostgresIntegrationTest;
import com.sarkarifit.user.entity.Role;
import com.sarkarifit.user.entity.UserEntity;
import com.sarkarifit.user.repository.UserRepository;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
class EligibilityIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired private JdbcClient jdbc;
    @Autowired private org.springframework.transaction.support.TransactionTemplate transaction;
    @Autowired private com.sarkarifit.recruitment.service.RecruitmentCatalog recruitmentCatalog;
    @Autowired private com.sarkarifit.notification.NotificationWorker notifications;
    @Autowired private UserRepository users;
    @Autowired private JwtService jwt;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private CatalogReviewRepository catalog;

    @AfterEach
    void removeOfficialFixture() {
        jdbc.sql("""
                DELETE FROM post_eligibility_policies WHERE source_document_id IN
                    (SELECT id FROM documents WHERE file_name = 'eligibility-fixture.pdf')
                """).update();
        jdbc.sql("DELETE FROM documents WHERE file_name = 'eligibility-fixture.pdf'").update();
    }

    @Test
    void evaluatesTheSignedInCandidateStoresVersionsAndKeepsApplicationStatusSeparate() throws Exception {
        var fixture = postFixture();
        var admin = account(Role.ADMIN);
        var first = account(Role.USER);
        var second = account(Role.USER);
        String route = "/api/v1/jobs/" + fixture.post() + "/eligibility";
        String policy = """
                {"mandatory":{"type":"GROUP","operator":"ALL","rules":[
                  {"type":"AGE","cutoff":"2026-01-01","minimum":18,"maximum":30,"evidence":{"section":"Age"}},
                  {"type":"EDUCATION","levels":["UG"],"branches":["Civil"],"finalYearProofBy":"2099-12-31",
                   "evidence":{"section":"Education"}}
                ]},"optional":[{"type":"MANUAL","requirement":"Verify the optional certificate",
                    "evidence":{"section":"Optional certificate"}}]}
                """;
        mvc.perform(put(policyRoute(fixture.post())).header(HttpHeaders.AUTHORIZATION, bearer(first))
                        .contentType(MediaType.APPLICATION_JSON).content(policy)).andExpect(status().isForbidden());
        mvc.perform(put(policyRoute(fixture.post())).header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(policy))
                .andExpect(status().isOk()).andExpect(jsonPath("$.policy.mandatory.type").value("GROUP"));

        mvc.perform(get(route)).andExpect(status().isUnauthorized());
        mvc.perform(get(route).header(HttpHeaders.AUTHORIZATION, bearer(first))).andExpect(status().isNotFound());

        publish(fixture, admin, 200);
        mvc.perform(put(policyRoute(fixture.post())).header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(policy)).andExpect(status().isConflict());
        mvc.perform(patch("/api/v1/profile").header(HttpHeaders.AUTHORIZATION, bearer(first))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"dateOfBirth\":\"2000-01-01\"}"))
                .andExpect(status().isOk());
        var education = mvc.perform(post("/api/v1/profile/qualifications").header(HttpHeaders.AUTHORIZATION, bearer(first))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                        {"level":"UG","degreeName":"B.Tech","branchOrStream":"Civil","status":"PURSUING",
                         "expectedCompletionDate":"2099-06-30","finalYear":true}
                        """)).andExpect(status().isCreated()).andExpect(jsonPath("$.finalYear").value(true)).andReturn();
        String qualificationId = mapper.readTree(education.getResponse().getContentAsString()).required("id").asText();

        var eligibility = mvc.perform(get(route).header(HttpHeaders.AUTHORIZATION, bearer(first)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONDITIONALLY_ELIGIBLE"))
                .andExpect(jsonPath("$.applicationStatus").value("CLOSED"))
                .andExpect(jsonPath("$.optional[0].outcome").value("UNKNOWN"))
                .andExpect(jsonPath("$.mandatory.children[0].evidence[0].officialUrl").value("https://example.test/notice"))
                .andReturn();
        var result = mapper.readTree(eligibility.getResponse().getContentAsString());
        String version = result.required("ruleVersion").asText();
        long initialProfile = result.required("profileVersion").asLong();
        assertThat(version).hasSize(64);

        mvc.perform(get(route).header(HttpHeaders.AUTHORIZATION, bearer(second)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NEEDS_VERIFICATION"))
                .andExpect(jsonPath("$.ruleVersion").value(version));
        assertThat(jdbc.sql("SELECT count(*) FROM eligibility_results WHERE post_id = :post")
                .param("post", fixture.post()).query(Long.class).single()).isEqualTo(2);

        mvc.perform(put("/api/v1/profile/qualifications/" + qualificationId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(first)).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"level":"UG","degreeName":"B.Tech","branchOrStream":"Civil","status":"COMPLETED",
                         "completionDate":"2026-10-01"}
                        """)).andExpect(status().isOk());
        mvc.perform(get(route).header(HttpHeaders.AUTHORIZATION, bearer(first)))
                .andExpect(jsonPath("$.status").value("ELIGIBLE"))
                .andExpect(jsonPath("$.profileVersion").value(initialProfile + 1))
                .andExpect(jsonPath("$.ruleVersion").value(version));
        assertThat(jdbc.sql("SELECT status FROM eligibility_results WHERE post_id = :post AND user_id = :owner")
                .param("post", fixture.post()).param("owner", first.getId()).query(String.class).single())
                .isEqualTo("ELIGIBLE");
    }

    @Test
    void validatesDocumentCitationsAndIncludesPolicyInTheExistingPublicationReview() throws Exception {
        var fixture = postFixture();
        var admin = account(Role.ADMIN);
        UUID document = UUID.randomUUID();
        String official = "https://example.test/official.pdf";
        jdbc.sql("""
                INSERT INTO documents(id, uploader_id, scope, recruitment_id, official_url, file_name, size_bytes, sha256)
                VALUES (:id, :admin, 'OFFICIAL', :notice, :url, 'eligibility-fixture.pdf', 100, repeat('1', 64))
                """).param("id", document).param("admin", admin.getId()).param("notice", fixture.recruitment())
                .param("url", official).update();
        jdbc.sql("""
                INSERT INTO document_pages(document_id, page_number, extracted_text, ocr_required)
                VALUES (:id, 2, 'Applicants must be Indian nationals.', false)
                """).param("id", document).update();
        String previousFingerprint = catalog.snapshot(fixture.recruitment()).fingerprint();
        String policy = """
                {"mandatory":{"type":"ATTRIBUTE","attribute":"NATIONALITY","accepted":["Indian"],
                   "evidence":{"section":"Nationality","page":2,"quote":"Applicants must be Indian nationals."}}}
                """;
        mvc.perform(put(policyRoute(fixture.post())).header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(policy.replace("Indian nationals.", "citizens of Mars.")))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(put(policyRoute(fixture.post())).header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(policy))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sourceDocumentId").value(document.toString()));
        var snapshot = catalog.snapshot(fixture.recruitment());
        assertThat(snapshot.fingerprint()).isNotEqualTo(previousFingerprint);
        assertThat(snapshot.catalog().path("posts").get(0).path("eligibility_policy").path("mandatory").path("type").asText())
                .isEqualTo("ATTRIBUTE");
        publish(fixture, admin, 409);
        jdbc.sql("""
                INSERT INTO extraction_runs(id, document_id, requested_by, provider, model, state,
                    reviewed_facts, review_snapshot, catalog_fingerprint, reviewed_by, reviewed_at, review_reason)
                VALUES (:id, :document, :admin, 'fixture', 'fixture', 'APPROVED',
                    '{}'::jsonb, CAST(:snapshot AS jsonb), :fingerprint, :admin, CURRENT_TIMESTAMP, 'Synthetic review fixture')
                """).param("id", UUID.randomUUID()).param("document", document).param("admin", admin.getId())
                .param("snapshot", snapshot.catalog().toString()).param("fingerprint", snapshot.fingerprint()).update();
        publish(fixture, admin, 200);
        var candidate = account(Role.USER);
        mvc.perform(get("/api/v1/jobs/" + fixture.post() + "/eligibility").header(HttpHeaders.AUTHORIZATION, bearer(candidate)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NEEDS_VERIFICATION"))
                .andExpect(jsonPath("$.mandatory.evidence[0].documentId").value(document.toString()))
                .andExpect(jsonPath("$.mandatory.evidence[0].officialUrl").value(official))
                .andExpect(jsonPath("$.mandatory.evidence[0].page").value(2));
    }

    @Test
    void publishesPersonalizedInboxOnceAndScopesReadActionsToOwner() throws Exception {
        var fixture = postFixture();
        var admin = account(Role.ADMIN);
        var owner = account(Role.USER);
        var other = account(Role.USER);
        jdbc.sql("UPDATE job_posts SET closes_on=NULL WHERE id=:p").param("p",fixture.post()).update();
        mvc.perform(patch("/api/v1/profile").header(HttpHeaders.AUTHORIZATION,bearer(owner))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"nationality":"Indian"}
                        """)).andExpect(status().isOk());
        mvc.perform(put(policyRoute(fixture.post())).header(HttpHeaders.AUTHORIZATION,bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"mandatory":{"type":"ATTRIBUTE","attribute":"NATIONALITY","accepted":["Indian"],
                        "evidence":{"section":"Nationality"}}}
                        """)).andExpect(status().isOk());
        mvc.perform(patch("/api/v1/profile").header(HttpHeaders.AUTHORIZATION,bearer(other))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"nationality":"Indian"}
                        """)).andExpect(status().isOk());
        publish(fixture,admin,200);
        publish(fixture,admin,200);
        mvc.perform(put("/api/v1/preferences/notifications").header(HttpHeaders.AUTHORIZATION,bearer(other))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"inAppEnabled":false,"alertFrequency":"IMMEDIATE"}
                        """)).andExpect(status().isOk());
        // Process this publication ahead of unrelated shared-database fixtures.
        jdbc.sql("UPDATE notification_outbox SET available_at=now()-interval '1 day' WHERE post_id=:p")
                .param("p",fixture.post()).update();
        while (jdbc.sql("SELECT count(*) FROM notification_outbox WHERE post_id=:p AND state='PENDING' AND available_at<=now()")
                .param("p",fixture.post()).query(Integer.class).single()>0) notifications.processNext();
        String root="/api/v1/notifications";
        mvc.perform(get(root)).andExpect(status().isUnauthorized());
        var list=mvc.perform(get(root).header(HttpHeaders.AUTHORIZATION,bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].kind").value("MATCH")).andReturn();
        var id=mapper.readTree(list.getResponse().getContentAsString()).path("items").get(0).path("id").asText();
        jdbc.sql("UPDATE notification_outbox SET state='PENDING',available_at=now()-interval '2 days' WHERE post_id=:p AND user_id=:u")
                .param("p",fixture.post()).param("u",owner.getId()).update();
        notifications.processNext();
        mvc.perform(get(root+"/unread-count").header(HttpHeaders.AUTHORIZATION,bearer(owner)))
                .andExpect(jsonPath("$.unreadCount").value(1));
        mvc.perform(get(root+"/unread-count").header(HttpHeaders.AUTHORIZATION,bearer(other)))
                .andExpect(jsonPath("$.unreadCount").value(0));
        String mark=root+"/"+id+"/read";
        String read=mapper.createObjectNode().put("read",true).toString();
        mvc.perform(patch(mark).header(HttpHeaders.AUTHORIZATION,bearer(other)).contentType(MediaType.APPLICATION_JSON)
                .content(read)).andExpect(status().isNotFound());
        mvc.perform(patch(mark).header(HttpHeaders.AUTHORIZATION,bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(read)).andExpect(jsonPath("$.readAt").isString());
        mvc.perform(patch(mark).header(HttpHeaders.AUTHORIZATION,bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.createObjectNode().put("read",false).toString())).andExpect(status().isOk());
        mvc.perform(post(root+"/read-all").header(HttpHeaders.AUTHORIZATION,bearer(owner)))
                .andExpect(jsonPath("$.updated").value(1));
        mvc.perform(get(root+"/unread-count").header(HttpHeaders.AUTHORIZATION,bearer(owner)))
                .andExpect(jsonPath("$.unreadCount").value(0));
    }

    @Test
    void rollsBackPublicationWorkAndDiscardsWithdrawnEditions() throws Exception {
        var fixture = postFixture();
        var owner = account(Role.USER);
        var admin = account(Role.ADMIN);
        transaction.executeWithoutResult(tx -> {
            recruitmentCatalog.publish(fixture.recruitment());
            assertThat(workCount(fixture.post(),owner.getId())).isOne();
            tx.setRollbackOnly();
        });
        assertThat(workCount(fixture.post(),owner.getId())).isZero();
        publish(fixture,admin,200);
        recruitmentCatalog.unpublish(fixture.recruitment());
        jdbc.sql("UPDATE notification_outbox SET available_at=now()-interval '4 days' WHERE post_id=:post AND user_id=:owner")
                .param("post",fixture.post()).param("owner",owner.getId()).update();
        notifications.processNext();
        assertThat(jdbc.sql("SELECT state FROM notification_outbox WHERE post_id=:post AND user_id=:owner")
                .param("post",fixture.post()).param("owner",owner.getId()).query(String.class).single()).isEqualTo("DONE");
        assertThat(jdbc.sql("SELECT count(*) FROM notifications WHERE post_id=:post")
                .param("post",fixture.post()).query(Integer.class).single()).isZero();
    }

    @Test
    void conditionalMatchRequiresExplicitOptIn() throws Exception {
        var fixture = postFixture();
        var admin = account(Role.ADMIN);
        var optedIn = account(Role.USER);
        var defaultPrefs = account(Role.USER);
        jdbc.sql("UPDATE job_posts SET opens_on=NULL,closes_on=NULL WHERE id=:id").param("id",fixture.post()).update();
        mvc.perform(put(policyRoute(fixture.post())).header(HttpHeaders.AUTHORIZATION,bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"mandatory":{"type":"EDUCATION","levels":["UG"],"finalYearProofBy":"2099-12-31",
                        "evidence":{"section":"Education"}}}
                        """)).andExpect(status().isOk());
        for (var candidate : java.util.List.of(optedIn,defaultPrefs)) {
            mvc.perform(post("/api/v1/profile/qualifications").header(HttpHeaders.AUTHORIZATION,bearer(candidate))
                    .contentType(MediaType.APPLICATION_JSON).content("""
                            {"level":"UG","degreeName":"B.Tech","status":"PURSUING",
                            "expectedCompletionDate":"2099-06-30","finalYear":true}
                            """)).andExpect(status().isCreated());
        }
        mvc.perform(put("/api/v1/preferences/notifications").header(HttpHeaders.AUTHORIZATION,bearer(optedIn))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"inAppEnabled":true,"conditionalMatchesEnabled":true,"alertFrequency":"IMMEDIATE"}
                        """)).andExpect(status().isOk()).andExpect(jsonPath("$.conditionalMatchesEnabled").value(true));
        publish(fixture,admin,200);
        jdbc.sql("""
                UPDATE notification_outbox SET available_at=now()-interval '5 days'
                WHERE post_id=:post AND user_id IN (:users)
                """).param("post",fixture.post()).param("users",java.util.List.of(optedIn.getId(),defaultPrefs.getId())).update();
        notifications.processNext();
        notifications.processNext();
        assertThat(jdbc.sql("SELECT user_id FROM notifications WHERE kind='CONDITIONAL_MATCH' AND post_id=:p")
                .param("p",fixture.post()).query(UUID.class).list()).containsExactly(optedIn.getId());
    }

    private int workCount(UUID post, UUID owner) {
        return jdbc.sql("SELECT count(*) FROM notification_outbox WHERE post_id=:post AND user_id=:owner")
                .param("post",post).param("owner",owner).query(Integer.class).single();
    }

    private void publish(Fixture fixture, UserEntity admin, int statusCode) throws Exception {
        mvc.perform(post("/api/v1/admin/recruitments/" + fixture.recruitment() + "/publish")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))).andExpect(status().is(statusCode));
    }

    private String policyRoute(UUID postId) {
        return "/api/v1/admin/posts/" + postId + "/eligibility-policy";
    }

    private Fixture postFixture() {
        UUID org = UUID.randomUUID();
        UUID recruitment = UUID.randomUUID();
        UUID post = UUID.randomUUID();
        jdbc.sql("INSERT INTO organizations(id, code, name, website_url) VALUES (:id, :code, 'Example board', 'https://example.test')")
                .param("id", org).param("code", org.toString()).update();
        jdbc.sql("""
                INSERT INTO recruitments(id, organization_id, notice_number, title, official_notice_url)
                VALUES (:id, :org, 'FIXTURE-07', 'Synthetic job notice', 'https://example.test/notice')
                """).param("id", recruitment).param("org", org).update();
        jdbc.sql("""
                INSERT INTO job_posts(id, recruitment_id, code, title, category, opens_on, closes_on)
                VALUES (:id, :recruitment, 'TECH', 'Technician', 'Technical', DATE '2020-01-01', DATE '2020-03-01')
                """).param("id", post).param("recruitment", recruitment).update();
        return new Fixture(recruitment, post);
    }

    private UserEntity account(Role role) {
        return users.save(UserEntity.create(UUID.randomUUID() + "@example.test",
                "unused-fixture-hash", "Eligibility Fixture", role, true, Instant.now()));
    }

    private String bearer(UserEntity user) {
        return "Bearer " + jwt.issueAccessToken(user);
    }

    private record Fixture(UUID recruitment, UUID post) {}
}
