package com.sarkarifit.recruitment;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sarkarifit.auth.security.JwtService;
import com.sarkarifit.support.AbstractPostgresIntegrationTest;
import com.sarkarifit.user.entity.Role;
import com.sarkarifit.user.entity.UserEntity;
import com.sarkarifit.user.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
class RecruitmentCatalogIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final String ADMIN = "/api/v1/admin";
    private static final String JOBS = "/api/v1/jobs";
    private static final String EXAMPLE_URL = "https://recruitment.example.test";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private UserRepository users;
    @Autowired
    private JwtService jwt;

    private String adminToken;

    @BeforeEach
    void createAdmin() {
        adminToken = token(Role.ADMIN);
    }

    @Test
    void publishesDistinctPostsAndHidesDraftsFromPublicSearchAndDetail() throws Exception {
        String orgCode = code();
        String org = createOrganization(orgCode);
        String source = create("/sources", json.createObjectNode()
                .put("organizationId", org).put("name", "Example notice board")
                .put("sourceUrl", EXAMPLE_URL + "/notices")).get("id").asText();
        String recruitment = createRecruitment(org, source);
        ObjectNode technician = job(recruitment, "TECH", "Rail Technician", "Technical", "Delhi")
                .put("opensOn", "2000-01-01").put("closesOn", "2999-01-01");
        technician.putObject("eligibilityRules").put("minimumAge", 18).put("maximumAge", 30)
                .put("ageCutoffDate", "2020-01-01").put("qualificationLevel", "DIPLOMA")
                .put("minimumExperienceMonths", 12).put("officialReference", "Notice page 2");
        String first = create("/posts", technician).get("id").asText();
        String second = create("/posts", job(recruitment, "CLERK", "Rail Clerk", "Clerical", "Lucknow")
                .put("opensOn", "2999-01-01")).get("id").asText();

        mvc.perform(get(JOBS).param("organization", orgCode))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(JOBS + "/" + first))
                .andExpect(status().isNotFound());
        mvc.perform(get(ADMIN + "/posts").param("recruitmentId", recruitment).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));

        action(recruitment, "publish", "PUBLISHED");
        mvc.perform(get(JOBS).param("q", "Example Rail").param("organization", orgCode.toLowerCase()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[*].id", containsInAnyOrder(first, second)));
        mvc.perform(get(JOBS).param("organization", orgCode).param("size", "1"))
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.hasNext").value(true));
        mvc.perform(get(JOBS).param("q", "techn").param("organization", orgCode)
                        .param("status", "OPEN").param("category", "technical").param("location", "delhi"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first));
        mvc.perform(get(JOBS).param("q", "%").param("organization", orgCode))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(JOBS).param("organization", orgCode).param("status", "UPCOMING"))
                .andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.items[0].id").value(second));
        mvc.perform(get(JOBS + "/" + first)).andExpect(status().isOk())
                .andExpect(jsonPath("$.eligibilityRules.qualificationLevel").value("DIPLOMA"))
                .andExpect(jsonPath("$.eligibilityRules.minimumExperienceMonths").value(12))
                .andExpect(jsonPath("$.officialNoticeUrl").value(EXAMPLE_URL + "/notice.pdf"))
                .andExpect(jsonPath("$.officialApplicationUrl").value(EXAMPLE_URL + "/apply"));

        mvc.perform(put(ADMIN + "/posts/" + first).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(technician.toString()))
                .andExpect(status().isConflict());

        action(recruitment, "unpublish", "DRAFT");
        mvc.perform(get(JOBS + "/" + first)).andExpect(status().isNotFound());
        mvc.perform(get(JOBS).param("organization", orgCode))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));

        technician.remove("eligibilityRules");
        mvc.perform(put(ADMIN + "/posts/" + first).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(technician.toString()))
                .andExpect(status().isOk());
        action(recruitment, "publish", "PUBLISHED");
        mvc.perform(get(JOBS + "/" + first)).andExpect(status().isOk())
                .andExpect(jsonPath("$.eligibilityRules").doesNotExist());
    }

    @Test
    void enforcesRoleAndCsrfAndRejectsIncompleteOrInvalidCatalogData() throws Exception {
        mvc.perform(get(ADMIN + "/organizations")).andExpect(status().isUnauthorized());
        mvc.perform(get(ADMIN + "/posts").header(HttpHeaders.AUTHORIZATION, "Bearer " + token(Role.USER)))
                .andExpect(status().isForbidden());
        mvc.perform(post(ADMIN + "/organizations").cookie(new Cookie("sf_access_token", adminToken))
                        .contentType(MediaType.APPLICATION_JSON).content(organization(code(), EXAMPLE_URL).toString()))
                .andExpect(status().isForbidden());
        mvc.perform(post(ADMIN + "/organizations").header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(organization(code(), "javascript:alert(1)").toString()))
                .andExpect(status().isUnprocessableEntity());

        String org = createOrganization(code());
        String recruitment = createRecruitment(org, null);
        mvc.perform(post(ADMIN + "/recruitments/" + recruitment + "/publish")
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isUnprocessableEntity());

        ObjectNode request = job(recruitment, "TECH", "Technician", "Technical", "Delhi")
                .put("opensOn", "2030-01-01").put("closesOn", "2020-01-01");
        mvc.perform(post(ADMIN + "/posts").header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(request.toString()))
                .andExpect(status().isUnprocessableEntity());
        request.remove("closesOn");
        request.putObject("eligibilityRules").put("maximumAge", 30);
        mvc.perform(post(ADMIN + "/posts").header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(request.toString()))
                .andExpect(status().isUnprocessableEntity());
        request.remove("eligibilityRules");
        String id = create("/posts", request).get("id").asText();
        mvc.perform(post(ADMIN + "/posts").header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(request.toString()))
                .andExpect(status().isConflict());
        mvc.perform(delete(ADMIN + "/posts/" + id).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isNoContent());
        mvc.perform(get(ADMIN + "/posts/" + id).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void scopesSourceAndNoticeKeysToTheirOrganization() throws Exception {
        String firstOrg = createOrganization(code());
        String otherOrg = createOrganization(code());
        String source = create("/sources", json.createObjectNode()
                .put("organizationId", firstOrg).put("name", "Example Board")
                .put("sourceUrl", EXAMPLE_URL)).get("id").asText();
        String recruitment = createRecruitment(firstOrg, source);

        ObjectNode notice = notice(otherOrg, source);
        mvc.perform(post(ADMIN + "/recruitments").header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(notice.toString()))
                .andExpect(status().isUnprocessableEntity());
        createRecruitment(otherOrg, null);
        mvc.perform(post(ADMIN + "/recruitments").header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(notice(firstOrg, source).toString()))
                .andExpect(status().isConflict());
        mvc.perform(delete(ADMIN + "/sources/" + source).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isConflict());

        mvc.perform(delete(ADMIN + "/recruitments/" + recruitment).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isNoContent());
        mvc.perform(delete(ADMIN + "/sources/" + source).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isNoContent());
        mvc.perform(delete(ADMIN + "/organizations/" + firstOrg).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isNoContent());
    }

    private JsonNode create(String path, ObjectNode body) throws Exception {
        var result = mvc.perform(post(ADMIN + path).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    private String createOrganization(String code) throws Exception {
        return create("/organizations", organization(code, EXAMPLE_URL)).get("id").asText();
    }

    private ObjectNode organization(String code, String url) {
        return json.createObjectNode().put("code", code).put("name", "Example Recruiting Board").put("websiteUrl", url);
    }

    private String createRecruitment(String organizationId, String sourceId) throws Exception {
        return create("/recruitments", notice(organizationId, sourceId)).get("id").asText();
    }

    private ObjectNode notice(String organizationId, String sourceId) {
        return json.createObjectNode().put("organizationId", organizationId).put("sourceId", sourceId)
                .put("noticeNumber", "EX/01").put("title", "Example Rail Recruitment")
                .put("officialNoticeUrl", EXAMPLE_URL + "/notice.pdf");
    }

    private ObjectNode job(String recruitmentId, String code, String title, String category, String location) {
        return json.createObjectNode().put("recruitmentId", recruitmentId).put("code", code)
                .put("title", title).put("category", category).put("location", location)
                .put("officialApplicationUrl", EXAMPLE_URL + "/apply");
    }

    private void action(String recruitment, String action, String state) throws Exception {
        mvc.perform(post(ADMIN + "/recruitments/" + recruitment + "/" + action)
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value(state));
    }

    private String token(Role role) {
        UserEntity user = users.save(UserEntity.create(UUID.randomUUID() + "@example.test",
                "unused-test-password-hash", "Catalog Test User", role, true, Instant.now()));
        return jwt.issueAccessToken(user);
    }

    private String bearer() {
        return "Bearer " + adminToken;
    }

    private static String code() {
        return UUID.randomUUID().toString();
    }
}
