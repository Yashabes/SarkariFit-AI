package com.sarkarifit.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sarkarifit.ai.provider.ExtractionProvider;
import com.sarkarifit.ai.service.ExtractionWorker;
import com.sarkarifit.auth.security.JwtService;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
@TestPropertySource(properties = "app.extraction.poll-delay=600000")
class ExtractionIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final String ROOT = "/api/v1/admin/extractions";
    private static final String PAGE_ONE = "Example Board issued EX/09 for Clerk. Vacancies: 12.";
    private static final String PAGE_TWO = """
            Applications open 10 December 2026 and close 31 December 2026.
            Bachelor's degree or equivalent. Age 18 to 30 as of 1 January 2027.
            Apply at https://example.test/apply. No fee for eligible reserved categories.
            Contact operator@example.test or +91 98765 43210.
            """;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private UserRepository users;
    @Autowired
    private JwtService jwt;
    @Autowired
    private ExtractionWorker worker;
    @MockitoBean
    private ExtractionProvider provider;

    @AfterEach
    void cleanDocumentFixtures() {
        jdbc.sql("DELETE FROM documents WHERE file_name = 'structured-extraction-test.pdf'").update();
    }

    @Test
    void approvalPreservesOriginalProposalAndUnlocksOnlyTheReviewedDraft() throws Exception {
        String admin = bearer(Role.ADMIN);
        Fixture fixture = fixture("OFFICIAL", "SUCCEEDED");
        stub(validFacts());
        publish(fixture, admin, 409);
        mvc.perform(get("/api/v1/jobs/" + fixture.post())).andExpect(status().isNotFound());

        UUID run = request(fixture.document(), admin);
        mvc.perform(get(ROOT + "/" + run).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(jsonPath("$.state").value("PENDING"));
        mvc.perform(post(ROOT).header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                        .content(json.createObjectNode().put("documentId", fixture.document().toString()).toString()))
                .andExpect(status().isConflict());
        worker.processNext();
        verify(provider).extract(eq("fixture-model"), argThat(pages -> pages.get(1).text().contains("[REDACTED EMAIL]")
                && pages.get(1).text().contains("[REDACTED PHONE]")
                && !pages.get(1).text().contains("operator@example.test")
                && !pages.get(1).text().contains("98765 43210")));
        mvc.perform(get(ROOT + "/" + run).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("NEEDS_REVIEW"))
                .andExpect(jsonPath("$.proposedFacts.posts[0].closesOn.value").value("2026-12-31"))
                .andExpect(jsonPath("$.proposedFacts.posts[0].qualifications.evidence.page").value(2))
                .andExpect(jsonPath("$.rawResponse").doesNotExist());
        mvc.perform(get(ROOT).header(HttpHeaders.AUTHORIZATION, admin).param("documentId", fixture.document().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        publish(fixture, admin, 409);

        String before = fingerprint(run, admin);
        jdbc.sql("UPDATE job_posts SET vacancy_count = 13 WHERE id = :id").param("id", fixture.post()).update();
        review(run, admin, "APPROVE", before, null, 409);
        review(run, admin, "APPROVE", fingerprint(run, admin), null, 422);
        jdbc.sql("UPDATE job_posts SET vacancy_count = 12 WHERE id = :id").param("id", fixture.post()).update();

        ObjectNode missingEvidence = validFacts();
        ((ObjectNode) missingEvidence.path("posts").get(0)).remove("vacancyCount");
        review(run, admin, "APPROVE", fingerprint(run, admin), missingEvidence, 422);

        ObjectNode corrected = validFacts();
        ((ObjectNode) corrected.path("posts").get(0)).set("fees",
                fact("No fee for eligible reserved categories", 2, "No fee for eligible reserved categories."));
        JsonNode approved = review(run, admin, "APPROVE", fingerprint(run, admin), corrected, 200);
        assertThat(approved.path("state").asText()).isEqualTo("APPROVED");
        assertThat(approved.path("reviewedFacts").path("posts").get(0).path("fees").path("value").asText())
                .isEqualTo("No fee for eligible reserved categories");
        assertThat(approved.path("reviewedBy").asText()).isNotBlank();
        assertThat(approved.path("approvedCatalog").path("posts").size()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT raw_response FROM extraction_runs WHERE id = :id")
                .param("id", run).query(String.class).single()).isEqualTo(validFacts().toString());
        publish(fixture, admin, 200);
        mvc.perform(get("/api/v1/jobs/" + fixture.post())).andExpect(status().isOk());
    }

    @Test
    void aNewOfficialDocumentAndDraftChangesRequireFreshApproval() throws Exception {
        String admin = bearer(Role.ADMIN);
        Fixture fixture = fixture("OFFICIAL", "SUCCEEDED");
        stub(validFacts());
        UUID run = request(fixture.document(), admin);
        worker.processNext();
        review(run, admin, "APPROVE", fingerprint(run, admin), null, 200);
        jdbc.sql("UPDATE job_posts SET location = 'New location' WHERE id = :id").param("id", fixture.post()).update();
        publish(fixture, admin, 409);
        jdbc.sql("UPDATE job_posts SET location = NULL WHERE id = :id").param("id", fixture.post()).update();
        newDocument(fixture.recruitment(), "OFFICIAL", "PENDING");
        publish(fixture, admin, 409);
    }

    @Test
    void rejectsUnsupportedEvidenceAndInconsistentDates() throws Exception {
        String admin = bearer(Role.ADMIN);
        Fixture fixture = fixture("OFFICIAL", "SUCCEEDED");
        ObjectNode unsupported = validFacts();
        ((ObjectNode) unsupported.path("posts").get(0)).set("vacancyCount", fact(120, 1, PAGE_ONE));
        stub(unsupported);
        UUID failed = request(fixture.document(), admin);
        worker.processNext();
        mvc.perform(get(ROOT + "/" + failed).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(jsonPath("$.state").value("FAILED"))
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_EVIDENCE"));

        ObjectNode inverted = validFacts();
        var post = (ObjectNode) inverted.path("posts").get(0);
        JsonNode opening = post.get("opensOn");
        post.set("opensOn", post.get("closesOn"));
        post.set("closesOn", opening);
        stub(inverted);
        UUID failedDates = request(fixture.document(), admin);
        worker.processNext();
        mvc.perform(get(ROOT + "/" + failedDates).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(jsonPath("$.errorCode").value("CONFLICTING_FACTS"));
        publish(fixture, admin, 409);
    }

    @Test
    void protectsScopesAndSupportsRejectedReviews() throws Exception {
        String admin = bearer(Role.ADMIN);
        String user = bearer(Role.USER);
        Fixture privatePdf = fixture("PRIVATE", "SUCCEEDED");
        Fixture unreadable = fixture("OFFICIAL", "NEEDS_REVIEW");
        submit(privatePdf.document(), admin, 404);
        submit(unreadable.document(), admin, 409);
        submit(unreadable.document(), user, 403);
        verifyNoInteractions(provider);

        Fixture ready = fixture("OFFICIAL", "SUCCEEDED");
        ObjectNode conflict = validFacts();
        var issue = conflict.putArray("conflicts").addObject().put("description", "Source wording needs review");
        issue.set("first", evidence(1, PAGE_ONE));
        issue.set("second", evidence(2, "Age 18 to 30 as of 1 January 2027."));
        stub(conflict);
        UUID run = request(ready.document(), admin);
        worker.processNext();
        review(run, admin, "APPROVE", fingerprint(run, admin), null, 422);
        assertThat(review(run, admin, "REJECT", null, null, 200).path("state").asText()).isEqualTo("REJECTED");
        review(run, admin, "REJECT", null, null, 409);
        publish(ready, admin, 409);
    }

    private String fingerprint(UUID run, String token) throws Exception {
        var result = mvc.perform(get(ROOT + "/" + run + "/catalog").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).required("fingerprint").asText();
    }

    private JsonNode review(UUID run, String token, String decision, String fingerprint, JsonNode corrected, int expected)
            throws Exception {
        ObjectNode request = json.createObjectNode().put("decision", decision).put("reason", "Reviewed source fixture");
        if (fingerprint != null) {
            request.put("catalogFingerprint", fingerprint);
        }
        if (corrected != null) {
            request.set("facts", corrected);
        }
        var result = mvc.perform(post(ROOT + "/" + run + "/review").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(request.toString()))
                .andExpect(status().is(expected)).andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    private void publish(Fixture fixture, String token, int expected) throws Exception {
        mvc.perform(post("/api/v1/admin/recruitments/" + fixture.recruitment() + "/publish")
                        .header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().is(expected));
    }

    private UUID request(UUID document, String token) throws Exception {
        return UUID.fromString(submit(document, token, 202).required("id").asText());
    }

    private JsonNode submit(UUID document, String token, int expected) throws Exception {
        var response = mvc.perform(post(ROOT).header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON)
                        .content(json.createObjectNode().put("documentId", document.toString()).toString()))
                .andExpect(status().is(expected)).andReturn();
        return json.readTree(response.getResponse().getContentAsString());
    }

    private void stub(ObjectNode facts) {
        when(provider.name()).thenReturn("fixture");
        when(provider.model()).thenReturn("fixture-model");
        when(provider.extract(eq("fixture-model"), anyList())).thenReturn(facts.toString());
    }

    private ObjectNode validFacts() {
        ObjectNode root = json.createObjectNode();
        root.set("noticeNumber", fact("EX/09", 1, PAGE_ONE));
        root.set("organization", fact("Example Board", 1, PAGE_ONE));
        ObjectNode post = root.putArray("posts").addObject();
        post.set("name", fact("Clerk", 1, PAGE_ONE));
        post.set("vacancyCount", fact(12, 1, PAGE_ONE));
        post.set("qualifications", fact("Bachelor's degree or equivalent", 2, "Bachelor's degree or equivalent."));
        post.set("opensOn", fact("2026-12-10", 2, "Applications open 10 December 2026 and close 31 December 2026."));
        post.set("closesOn", fact("2026-12-31", 2, "Applications open 10 December 2026 and close 31 December 2026."));
        post.set("applicationUrl", fact("https://example.test/apply", 2, "Apply at https://example.test/apply."));
        return root;
    }

    private ObjectNode fact(Object value, int page, String quote) {
        ObjectNode fact = json.createObjectNode();
        fact.set("value", json.valueToTree(value));
        fact.set("evidence", evidence(page, quote));
        return fact;
    }

    private ObjectNode evidence(int page, String quote) {
        return json.createObjectNode().put("page", page).put("quote", quote);
    }

    private Fixture fixture(String scope, String state) {
        UUID organization = UUID.randomUUID();
        UUID recruitment = UUID.randomUUID();
        UUID post = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO organizations(id, code, name, website_url)
                VALUES (:id, :code, 'Example Board', 'https://example.test')
                """).param("id", organization).param("code", organization.toString()).update();
        jdbc.sql("""
                INSERT INTO recruitments(id, organization_id, notice_number, title, official_notice_url)
                VALUES (:id, :organization, 'EX/09', 'Example recruitment', 'https://example.test/notice')
                """).param("id", recruitment).param("organization", organization).update();
        jdbc.sql("""
                INSERT INTO job_posts(id, recruitment_id, code, title, category, vacancy_count, official_application_url)
                VALUES (:id, :recruitment, 'CLERK', 'Clerk', 'Clerical', 12, 'https://example.test/apply')
                """).param("id", post).param("recruitment", recruitment).update();
        return new Fixture(recruitment, post, newDocument(recruitment, scope, state));
    }

    private UUID newDocument(UUID recruitment, String scope, String state) {
        UUID document = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO documents(id, uploader_id, scope, recruitment_id, official_url, file_name, size_bytes, sha256)
                VALUES (:id, :uploader, :scope, :recruitment, :url, 'structured-extraction-test.pdf', 100,
                        encode(digest(CAST(:id AS text), 'sha256'), 'hex'))
                """).param("id", document).param("uploader", account(Role.ADMIN).getId()).param("scope", scope)
                .param("recruitment", scope.equals("OFFICIAL") ? recruitment : null)
                .param("url", scope.equals("OFFICIAL") ? "https://example.test/notice" : null).update();
        jdbc.sql("INSERT INTO ingestion_jobs(document_id, state, page_count) VALUES (:id, :state, 2)")
                .param("id", document).param("state", state).update();
        jdbc.sql("""
                INSERT INTO document_pages(document_id, page_number, extracted_text, ocr_required)
                VALUES (:id, 1, :first, false), (:id, 2, :second, false)
                """).param("id", document).param("first", PAGE_ONE).param("second", PAGE_TWO).update();
        return document;
    }

    private String bearer(Role role) {
        return "Bearer " + jwt.issueAccessToken(account(role));
    }

    private UserEntity account(Role role) {
        return users.save(UserEntity.create(UUID.randomUUID() + "@example.test",
                "unused-fixture-hash", "Structured Extraction Fixture", role, true, Instant.now()));
    }

    private record Fixture(UUID recruitment, UUID post, UUID document) {}
}
