package com.sarkarifit.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.auth.security.JwtService;
import com.sarkarifit.support.AbstractPostgresIntegrationTest;
import com.sarkarifit.user.entity.Role;
import com.sarkarifit.user.entity.UserEntity;
import com.sarkarifit.user.repository.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
class RecommendationIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final String RECOMMENDED = "/api/v1/jobs/recommended";
    private static final String SCENARIOS = "/api/v1/eligibility/scenarios";

    @Autowired private JdbcClient jdbc;
    @Autowired private UserRepository users;
    @Autowired private JwtService jwt;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;

    @Test
    void ranksEligibilityBeforePreferenceThenDeadlineAndExcludesUnpublishedOrIneligiblePosts() throws Exception {
        LocalDate today = today();
        var member = account(Role.USER);
        Fixture fixture = recruitment(true);
        profile(member, "Indian");
        mvc.perform(post("/api/v1/profile/qualifications").header(HttpHeaders.AUTHORIZATION, bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                        {"level":"UG","degreeName":"B.Tech","status":"PURSUING","expectedCompletionDate":"%s","finalYear":true}
                        """.formatted(today.plusDays(15)))).andExpect(status().isCreated());
        preferences(member, fixture.organization(), false);

        UUID earlier = addPost(fixture, "Eligible earlier", "Engineering", "Delhi", today.plusDays(10), nationality("Indian"));
        UUID later = addPost(fixture, "Eligible later", "Engineering", "Delhi", today.plusDays(20), nationality("Indian"));
        UUID conditional = addPost(fixture, "Conditional but preferred", "Technical", "Delhi", today.plusDays(3),
                """
                {"mandatory":{"type":"EDUCATION","levels":["UG"],"finalYearProofBy":"%s","evidence":{"section":"Education"}}}
                """.formatted(today.plusDays(25)));
        UUID uncertain = addPost(fixture, "Needs verification", "Engineering", "Delhi", today.plusDays(5),
                "{\"mandatory\":{\"type\":\"MANUAL\",\"requirement\":\"Inspect certificate\",\"evidence\":{\"section\":\"Certificate\"}}}");
        addPost(fixture, "Ineligible", "Technical", "Delhi", today.plusDays(4), nationality("Nepalese"));
        addPost(fixture, "Outside relocation preference", "Technical", "Chennai", today.plusDays(4), nationality("Indian"));
        UUID closed = addPost(fixture, "Closed", "Technical", "Delhi", today.minusDays(2), nationality("Indian"));
        var draft = recruitment(false);
        addPost(draft, "Draft", "Technical", "Delhi", today.plusDays(3), nationality("Indian"));

        mvc.perform(get(RECOMMENDED)).andExpect(status().isUnauthorized());
        mvc.perform(get(RECOMMENDED).param("organization", fixture.organization()).param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.jobs.totalElements").value(4))
                .andExpect(jsonPath("$.jobs.items[*].postId", contains(earlier.toString(), later.toString())))
                .andExpect(jsonPath("$.jobs.hasNext").value(true))
                .andExpect(jsonPath("$.missingProfileFields").isArray())
                .andExpect(jsonPath("$.jobs.items[0].officialApplicationUrl").value("https://example.test/apply"))
                .andExpect(jsonPath("$.jobs.items[0].eligibility.mandatory.evidence[0].officialUrl")
                        .value("https://example.test/notice"));

        mvc.perform(get(RECOMMENDED).param("organization", fixture.organization()).param("size", "2").param("page", "1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(jsonPath("$.jobs.items[*].postId", contains(conditional.toString(), uncertain.toString())))
                .andExpect(jsonPath("$.jobs.items[0].matchedPreferences",
                        contains("PREFERRED_ORGANIZATION", "PREFERRED_CATEGORY", "PREFERRED_LOCATION", "TECHNICAL_FOCUS")));
        mvc.perform(get(RECOMMENDED).param("organization", fixture.organization().toLowerCase(Locale.ROOT))
                        .param("category", "technical").param("location", "delhi")
                        .param("eligibilityStatus", "CONDITIONALLY_ELIGIBLE").header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(jsonPath("$.jobs.items[*].postId", contains(conditional.toString())));
        mvc.perform(get(RECOMMENDED).param("organization", fixture.organization()).param("applicationStatus", "CLOSED")
                        .header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(jsonPath("$.jobs.items[*].postId", contains(closed.toString())));
        mvc.perform(get(RECOMMENDED).param("organization", draft.organization())
                        .header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(jsonPath("$.jobs.totalElements").value(0));
    }

    @Test
    void profileEventsInvalidateOnlyTheChangedOwnerAndMatchingRefreshesOnNextRead() throws Exception {
        var first = account(Role.USER);
        var other = account(Role.USER);
        profile(first, "Indian");
        profile(other, "Indian");
        var fixture = recruitment(true);
        UUID id = addPost(fixture, "Profile refresh", "Technical", "Delhi", today().plusDays(20), nationality("Indian"));
        var initial = jdbcDecisionAfterRead(first, fixture, id);
        assertThat(initial).contains("ELIGIBLE");
        assertThat(jdbcDecisionAfterRead(first, fixture, id)).isEqualTo(initial);
        assertThat(jdbcDecisionAfterRead(other, fixture, id)).contains("ELIGIBLE");

        profile(first, "Nepalese");
        assertThat(cache(first, id)).isNull();
        assertThat(cache(other, id)).contains("ELIGIBLE");
        mvc.perform(get(RECOMMENDED).header(HttpHeaders.AUTHORIZATION, bearer(first))
                        .param("organization", fixture.organization()))
                .andExpect(jsonPath("$.jobs.totalElements").value(0));
        assertThat(cache(first, id)).contains("NOT_ELIGIBLE");
        assertThat(cache(other, id)).contains("ELIGIBLE");
    }

    @Test
    void publishedAndChangedPoliciesAreReevaluatedEvenOnTheSameDay() throws Exception {
        var admin = account(Role.ADMIN);
        var member = account(Role.USER);
        profile(member, "Indian");
        var fixture = recruitment(false);
        UUID id = addPost(fixture, "Published update", "Technical", "Delhi", today().plusDays(20), nationality("Nepalese"));
        assertThat(jdbcDecisionAfterRead(member, fixture, id)).isNull();
        publication(fixture, admin, "publish");
        var before = json.readTree(jdbcDecisionAfterRead(member, fixture, id));
        assertThat(before.path("status").asText()).isEqualTo("NOT_ELIGIBLE");

        publication(fixture, admin, "unpublish");
        mvc.perform(get(RECOMMENDED).header(HttpHeaders.AUTHORIZATION, bearer(member))
                        .param("organization", fixture.organization()))
                .andExpect(jsonPath("$.jobs.totalElements").value(0));
        mvc.perform(put("/api/v1/admin/posts/" + id + "/eligibility-policy").header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(nationality("Indian"))).andExpect(status().isOk());
        publication(fixture, admin, "publish");
        var after = json.readTree(jdbcDecisionAfterRead(member, fixture, id));
        assertThat(after.path("status").asText()).isEqualTo("ELIGIBLE");
        assertThat(after.path("ruleVersion")).isNotEqualTo(before.path("ruleVersion"));
    }

    @Test
    void projectsOnlyStatedFactsAndNeverPersistsScenarioChanges() throws Exception {
        LocalDate today = today();
        var member = account(Role.USER);
        var fixture = recruitment(true);
        profile(member, "Indian");
        UUID id = addPost(fixture, "Future opportunity", "Technical", "Delhi", today.plusDays(20), """
                {"mandatory":{"type":"GROUP","operator":"ALL","rules":[
                  {"type":"AGE","cutoff":"2018-01-01","minimum":18,"maximum":18,"evidence":{"section":"Age"}},
                  {"type":"EXPERIENCE","minimumDays":40,"cutoff":"%s","evidence":{"section":"Experience"}},
                  {"type":"EDUCATION","levels":["UG"],"completionCutoff":"%s","evidence":{"section":"Education"}}
                ]}}
                """.formatted(today.plusDays(90), today.plusDays(50)));
        mvc.perform(post("/api/v1/profile/experiences").header(HttpHeaders.AUTHORIZATION, bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                        {"organizationName":"Example employer","roleTitle":"Analyst","employmentSector":"PRIVATE",
                         "startDate":"%s","currentlyWorking":true}
                        """.formatted(today.minusDays(4)))).andExpect(status().isCreated());

        String body = """
                {"postId":"%s","asOf":"%s","continueCurrentEmployment":true,
                 "projectedQualifications":[{"level":"UG","degree":"B.Tech","completionDate":"%s"}]}
                """.formatted(id, today.plusDays(60), today.plusDays(30));
        mvc.perform(post(SCENARIOS).header(HttpHeaders.AUTHORIZATION, bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.current.status").value("NOT_ELIGIBLE"))
                .andExpect(jsonPath("$.projected.status").value("ELIGIBLE"))
                .andExpect(jsonPath("$.projected.applicationStatus").value("CLOSED"))
                .andExpect(jsonPath("$.projected.mandatory.children[0].outcome").value("PASS"));

        mvc.perform(post(SCENARIOS).header(HttpHeaders.AUTHORIZATION, bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content(body.replace("true", "false")))
                .andExpect(jsonPath("$.projected.status").value("NOT_ELIGIBLE"));
        mvc.perform(post(SCENARIOS).header(HttpHeaders.AUTHORIZATION, bearer(member)).contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace(today.plusDays(30).toString(), today.plusDays(61).toString())))
                .andExpect(status().isUnprocessableEntity());
        assertThat(cache(member, id)).isNull();
        assertThat(jdbc.sql("SELECT count(*) FROM candidate_qualifications WHERE user_id = :owner")
                .param("owner", member.getId()).query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM eligibility_results WHERE user_id = :owner")
                .param("owner", member.getId()).query(Long.class).single()).isZero();
    }

    @Test
    void reportsWhenSqlBoundsTheShortlist() throws Exception {
        var member = account(Role.USER);
        var fixture = recruitment(true);
        jdbc.sql("""
                INSERT INTO job_posts(id, recruitment_id, code, title, category, opens_on, closes_on)
                SELECT gen_random_uuid(), :recruitment, 'JOB-' || n, 'Synthetic post ' || n, 'Technical',
                       CAST(:opens AS date), CAST(:closes AS date)
                FROM generate_series(1, 201) AS n
                """).param("recruitment", fixture.recruitment()).param("opens", today().minusDays(5))
                .param("closes", today().plusDays(20)).update();
        mvc.perform(get(RECOMMENDED).header(HttpHeaders.AUTHORIZATION, bearer(member))
                        .param("organization", fixture.organization()).param("size", "500"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.shortlistTruncated").value(true))
                .andExpect(jsonPath("$.jobs.totalElements").value(200))
                .andExpect(jsonPath("$.jobs.size").value(50))
                .andExpect(jsonPath("$.jobs.items[0].eligibility.status").value("NEEDS_VERIFICATION"));
    }

    private String jdbcDecisionAfterRead(UserEntity user, Fixture fixture, UUID postId) throws Exception {
        mvc.perform(get(RECOMMENDED).header(HttpHeaders.AUTHORIZATION, bearer(user))
                        .param("organization", fixture.organization())).andExpect(status().isOk());
        return cache(user, postId);
    }

    private String cache(UserEntity user, UUID postId) {
        return jdbc.sql("SELECT decision::text FROM job_matches WHERE user_id = :owner AND post_id = :post")
                .param("owner", user.getId()).param("post", postId).query(String.class).optional().orElse(null);
    }

    private void profile(UserEntity user, String nationality) throws Exception {
        mvc.perform(patch("/api/v1/profile").header(HttpHeaders.AUTHORIZATION, bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dateOfBirth\":\"2000-01-01\",\"nationality\":\"" + nationality + "\"}"))
                .andExpect(status().isOk());
    }

    private void preferences(UserEntity user, String organization, boolean relocate) throws Exception {
        mvc.perform(put("/api/v1/preferences/jobs").header(HttpHeaders.AUTHORIZATION, bearer(user))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                        {"preferredOrganizations":["%s"],"preferredCategories":["Technical"],
                         "preferredLocations":["Delhi"],"technicalFocus":"TECHNICAL","preferredLanguage":"EN",
                         "willingToRelocate":%s}
                        """.formatted(organization, relocate))).andExpect(status().isOk());
    }

    private void publication(Fixture fixture, UserEntity admin, String action) throws Exception {
        mvc.perform(post("/api/v1/admin/recruitments/" + fixture.recruitment() + "/" + action)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))).andExpect(status().isOk());
    }

    private Fixture recruitment(boolean published) {
        UUID organization = UUID.randomUUID();
        UUID notice = UUID.randomUUID();
        String code = "ORG" + organization.toString().toUpperCase(Locale.ROOT);
        jdbc.sql("""
                INSERT INTO organizations(id, code, name, website_url)
                VALUES (:id, :code, 'Example board', 'https://example.test')
                """).param("id", organization).param("code", code).update();
        jdbc.sql("""
                INSERT INTO recruitments(id, organization_id, notice_number, title, official_notice_url, published_at)
                VALUES (:id, :org, 'V08-FIXTURE', 'Synthetic notice', 'https://example.test/notice',
                        CASE WHEN :published THEN CURRENT_TIMESTAMP ELSE NULL END)
                """).param("id", notice).param("org", organization).param("published", published).update();
        return new Fixture(notice, code);
    }

    private UUID addPost(Fixture fixture, String title, String category, String location, LocalDate closes, String policy) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO job_posts(id, recruitment_id, code, title, category, location,
                    opens_on, closes_on, official_application_url)
                VALUES (:id, :notice, :code, :title, :category, :location, :opens, :closes, 'https://example.test/apply')
                """).param("id", id).param("notice", fixture.recruitment()).param("code", id.toString())
                .param("title", title).param("category", category).param("location", location)
                .param("opens", today().minusDays(10)).param("closes", closes).update();
        jdbc.sql("INSERT INTO post_eligibility_policies(post_id, policy) VALUES (:post, CAST(:policy AS jsonb))")
                .param("post", id).param("policy", policy).update();
        return id;
    }

    private static String nationality(String accepted) {
        return """
               {"mandatory":{"type":"ATTRIBUTE","attribute":"NATIONALITY","accepted":["%s"],"evidence":{"section":"Nationality"}}}
               """.formatted(accepted);
    }

    private UserEntity account(Role role) {
        return users.save(UserEntity.create(UUID.randomUUID() + "@example.test",
                "unused-fixture-hash", "Recommendation Fixture", role, true, Instant.now()));
    }

    private String bearer(UserEntity account) {
        return "Bearer " + jwt.issueAccessToken(account);
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Kolkata"));
    }

    private record Fixture(UUID recruitment, String organization) {}
}
