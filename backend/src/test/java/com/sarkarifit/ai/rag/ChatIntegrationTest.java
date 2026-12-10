package com.sarkarifit.ai.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.ai.rag.model.Chat.Outcome;
import com.sarkarifit.ai.rag.provider.RagProvider;
import com.sarkarifit.auth.security.JwtService;
import com.sarkarifit.support.AbstractPostgresIntegrationTest;
import com.sarkarifit.user.entity.Role;
import com.sarkarifit.user.entity.UserEntity;
import com.sarkarifit.user.repository.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@AutoConfigureMockMvc
class ChatIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final String CHAT = "/api/v1/chat/sessions";
    private static final String FIRST = "Applications use the amber form.";
    private static final String SECOND = "Applications use the silver form.";
    private static final String SIBLING = "Sibling post requires the purple permit.";

    @Autowired private JdbcClient jdbc;
    @Autowired private JwtService jwt;
    @Autowired private UserRepository users;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @MockitoBean private RagProvider provider;

    private final List<UUID> documents = new ArrayList<>();
    private final List<UUID> organizations = new ArrayList<>();
    private final List<UUID> recruitments = new ArrayList<>();

    @AfterEach
    void removeFixtures() {
        deleteFixtures("documents", documents);
        deleteFixtures("recruitments", recruitments);
        deleteFixtures("organizations", organizations);
    }

    private void deleteFixtures(String table, List<UUID> ids) {
        if (!ids.isEmpty()) {
            jdbc.sql("DELETE FROM " + table + " WHERE id IN (:ids)").param("ids", ids).update();
        }
    }

    @BeforeEach
    void simulateProvider() {
        when(provider.embed(any())).thenAnswer(call -> call.<List<String>>getArgument(0).stream()
                .map(value -> vector(value.contains("unrelated question") ? 1 : 0)).toList());
        when(provider.answer(any())).thenAnswer(call -> response(call.getArgument(0)));
    }

    @Test
    void privateChatRequiresConsentAndOwnershipAndReusesItsIndex() throws Exception {
        var owner = user();
        var stranger = user();
        UUID document = document(owner, null, FIRST + " Contact example.person@example.test.", 0);
        UUID other = document(stranger, null, SIBLING, 0);
        mvc.perform(get(CHAT + "/" + UUID.randomUUID())).andExpect(status().isUnauthorized());
        create(owner, Map.of("documentId", document)).andExpect(status().isUnprocessableEntity());
        create(owner, Map.of("documentId", other, "allowPrivateDocumentProcessing", true)).andExpect(status().isNotFound());
        verifyNoInteractions(provider);

        UUID session = session(owner, Map.of("documentId", document, "allowPrivateDocumentProcessing", true));
        mvc.perform(get(CHAT + "/" + session).header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .andExpect(status().isNotFound());
        ask(stranger, session, "What form?", "EN").andExpect(status().isNotFound());
        verifyNoInteractions(provider);

        doAnswer(call -> {
            RagProvider.Input input = call.getArgument(0);
            assertThat(input.evidence()).singleElement().satisfies(e -> {
                assertThat(e.excerpt()).contains(FIRST, "[REDACTED EMAIL]").doesNotContain(SIBLING, "example.person");
            });
            assertThat(input.question()).doesNotContain("private.sender");
            return new RagProvider.Output(Outcome.ANSWERED, "The source identifies the form.",
                    List.of(new RagProvider.Reference(input.evidence().getFirst().id(), FIRST)));
        }).when(provider).answer(any());
        ask(owner, session, "Which form? private.sender@example.test", "EN").andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.citations[0].documentId").value(document.toString()))
                .andExpect(jsonPath("$.citations[0].page").value(1))
                .andExpect(jsonPath("$.citations[0].officialUrl").isEmpty());

        clearInvocations(provider);
        ask(owner, session, "What form?", "EN").andExpect(status().isOk());
        verify(provider).embed(any());
        mvc.perform(get(CHAT + "/" + session).header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.messages[0].question").value("Which form? [REDACTED EMAIL]"));
    }

    @Test
    void officialChatUsesTheSelectedPostAndOnlyTheLatestApprovedVersion() throws Exception {
        var owner = user();
        var notice = notice();
        UUID old = document(owner, notice.recruitment(), FIRST, 0);
        approve(owner, old, FIRST, "APPROVED");
        publish(notice);
        UUID session = session(owner, Map.of("postId", notice.post()));
        doAnswer(call -> {
            RagProvider.Input input = call.getArgument(0);
            assertThat(input.evidence()).allSatisfy(e -> assertThat(e.excerpt()).doesNotContain(SIBLING));
            return response(input);
        }).when(provider).answer(any());
        ask(owner, session, "Which form?", "EN").andExpect(status().isOk())
                .andExpect(jsonPath("$.citations[0].documentId").value(old.toString()))
                .andExpect(jsonPath("$.citations[0].officialUrl").value("https://example.test/official.pdf"));
        UUID newer = document(owner, notice.recruitment(), SECOND, 2);
        approve(owner, newer, SECOND, "PENDING");
        clearInvocations(provider);
        ask(owner, session, "Which form?", "HI").andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("INSUFFICIENT_EVIDENCE"));
        verifyNoInteractions(provider);
        approve(owner, newer, SECOND, "APPROVED");
        ask(owner, session, "Which form?", "EN").andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("INSUFFICIENT_EVIDENCE"));
        verifyNoInteractions(provider);
        publish(notice);
        doAnswer(call -> {
            RagProvider.Input input = call.getArgument(0);
            assertThat(input.earlierQuestions()).isEmpty();
            assertThat(input.evidence()).allSatisfy(e -> assertThat(e.excerpt()).doesNotContain(FIRST, SIBLING));
            assertThat(input.eligibility().status().name()).isEqualTo("NEEDS_VERIFICATION");
            return response(input);
        }).when(provider).answer(any());
        ask(owner, session, "Which form?", "EN", true).andExpect(status().isOk())
                .andExpect(jsonPath("$.citations[0].documentId").value(newer.toString()))
                .andExpect(jsonPath("$.citations[0].reviewId").isNotEmpty())
                .andExpect(jsonPath("$.eligibility.status").value("NEEDS_VERIFICATION"));
        mvc.perform(get(CHAT + "/" + session).header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.messages.length()").value(1))
                .andExpect(jsonPath("$.messages[0].turn").value(4));
    }

    @Test
    void abstainsForLowSimilarityAndFabricatedCitations() throws Exception {
        var owner = user();
        var id = document(owner, null, FIRST, 0);
        UUID session = session(owner, Map.of("documentId", id, "allowPrivateDocumentProcessing", true));
        ask(owner, session, "unrelated question", "HI").andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("INSUFFICIENT_EVIDENCE"))
                .andExpect(jsonPath("$.text").value("उत्तर देने के लिए पर्याप्त स्रोत प्रमाण नहीं मिला।"));
        verify(provider, never()).answer(any());
        // New session avoids carrying the preceding low-similarity question into this query.
        UUID second = session(owner, Map.of("documentId", id, "allowPrivateDocumentProcessing", true));
        doReturn(new RagProvider.Output(Outcome.ANSWERED, "Unsupported answer",
                List.of(new RagProvider.Reference(1, "Fabricated quote")))).when(provider).answer(any());
        ask(owner, second, "What form?", "EN").andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("INSUFFICIENT_EVIDENCE"))
                .andExpect(jsonPath("$.citations").isEmpty());
        verify(provider).answer(any());
    }

    @Test
    void reportsConflictsWithBothCitationsAndRejectsAnUnsupportedNumber() throws Exception {
        var owner = user();
        UUID document = document(owner, null, "FIRST SECTION\n" + FIRST + "\nSECOND SECTION\n" + SECOND, 0);
        UUID session = session(owner, Map.of("documentId", document, "allowPrivateDocumentProcessing", true));
        doAnswer(call -> {
            RagProvider.Input input = call.getArgument(0);
            return new RagProvider.Output(Outcome.CONFLICTING_EVIDENCE, null, input.evidence().stream()
                    .map(hit -> new RagProvider.Reference(hit.id(), hit.excerpt())).toList());
        }).when(provider).answer(any());
        ask(owner, session, "What form?", "EN").andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("CONFLICTING_EVIDENCE"))
                .andExpect(jsonPath("$.citations.length()").value(2));
        doAnswer(call -> {
            RagProvider.Input input = call.getArgument(0);
            var hit = input.evidence().getFirst();
            return new RagProvider.Output(Outcome.ANSWERED, "The form costs 999 rupees.",
                    List.of(new RagProvider.Reference(hit.id(), hit.excerpt())));
        }).when(provider).answer(any());
        ask(owner, session, "What fee?", "EN").andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("INSUFFICIENT_EVIDENCE"));
    }

    @Test
    void withdrawalDuringGenerationDiscardsTheAnswerAndKeepsTheSessionUnchanged() throws Exception {
        var owner = user();
        var notice = notice();
        approve(owner, document(owner, notice.recruitment(), FIRST, 0), FIRST, "APPROVED");
        publish(notice);
        UUID session = session(owner, Map.of("postId", notice.post()));
        doAnswer(call -> {
            jdbc.sql("UPDATE recruitments SET published_at = NULL WHERE id = :id").param("id", notice.recruitment()).update();
            return response(call.getArgument(0));
        }).when(provider).answer(any());
        ask(owner, session, "What form?", "EN").andExpect(status().isNotFound());
        assertThat(jdbc.sql("SELECT turns FROM chat_sessions WHERE id = :id").param("id", session).query(Integer.class).single())
                .isZero();
    }

    private static float[] vector(int axis) {
        float[] vector = new float[RagSettings.DIMENSIONS];
        vector[axis] = 1;
        return vector;
    }

    private static RagProvider.Output response(RagProvider.Input input) {
        var hit = input.evidence().getFirst();
        return new RagProvider.Output(Outcome.ANSWERED, "The source identifies the form.",
                List.of(new RagProvider.Reference(hit.id(), hit.excerpt())));
    }

    private ResultActions create(UserEntity owner, Map<String, ?> body) throws Exception {
        return mvc.perform(post(CHAT).header(HttpHeaders.AUTHORIZATION, bearer(owner))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private UUID session(UserEntity owner, Map<String, ?> body) throws Exception {
        JsonNode result = json.readTree(create(owner, body).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString());
        return UUID.fromString(result.path("id").asText());
    }

    private ResultActions ask(UserEntity owner, UUID session, String question, String language) throws Exception {
        return ask(owner, session, question, language, false);
    }

    private ResultActions ask(UserEntity owner, UUID session, String question, String language, boolean eligibility) throws Exception {
        return mvc.perform(post(CHAT + "/" + session + "/messages")
                .header(HttpHeaders.AUTHORIZATION, bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("question", question, "language", language, "includeEligibility", eligibility))));
    }

    private UserEntity user() {
        return users.save(UserEntity.create(UUID.randomUUID() + "@example.test", "unused-fixture-hash",
                "Chat Fixture", Role.USER, true, Instant.now()));
    }

    private String bearer(UserEntity owner) {
        return "Bearer " + jwt.issueAccessToken(owner);
    }

    private UUID document(UserEntity owner, UUID recruitment, String excerpt, int offset) {
        UUID id = UUID.randomUUID();
        documents.add(id);
        jdbc.sql("""
                INSERT INTO documents(id, uploader_id, scope, recruitment_id, official_url, file_name, size_bytes, sha256, created_at)
                VALUES (:id, :owner, :scope, CAST(:recruitment AS uuid), :url, 'fixture.pdf', 500, :checksum,
                    clock_timestamp() + make_interval(secs => :offset))
                """).param("id", id).param("owner", owner.getId()).param("scope", recruitment == null ? "PRIVATE" : "OFFICIAL")
                .param("recruitment", recruitment == null ? null : recruitment.toString())
                .param("url", recruitment == null ? null : "https://example.test/official.pdf")
                .param("checksum", id.toString()).param("offset", offset).update();
        jdbc.sql("INSERT INTO ingestion_jobs(document_id, state, page_count) VALUES (:id, 'SUCCEEDED', 1)")
                .param("id", id).update();
        jdbc.sql("INSERT INTO document_pages VALUES (:id, 1, :text, false)").param("id", id).param("text", excerpt).update();
        return id;
    }

    private Notice notice() {
        UUID organization = UUID.randomUUID();
        UUID recruitment = UUID.randomUUID();
        organizations.add(organization);
        recruitments.add(recruitment);
        UUID selected = UUID.randomUUID();
        UUID sibling = UUID.randomUUID();
        jdbc.sql("INSERT INTO organizations VALUES (:id, :code, 'Fixture board', 'https://example.test')")
                .param("id", organization).param("code", organization.toString()).update();
        jdbc.sql("""
                INSERT INTO recruitments (id, organization_id, notice_number, title, official_notice_url, published_at)
                VALUES (:id, :org, 'RAG-FIXTURE', 'Synthetic official notice', 'https://example.test/notice', clock_timestamp())
                """).param("id", recruitment).param("org", organization).update();
        jdbc.sql("""
                INSERT INTO job_posts (id, recruitment_id, code, title, category)
                VALUES (:selected, :notice, 'first', 'Analyst', 'Technical'),
                       (:sibling, :notice, 'second', 'Operator', 'Technical')
                """).param("selected", selected).param("sibling", sibling).param("notice", recruitment).update();
        return new Notice(recruitment, selected);
    }

    private void publish(Notice notice) {
        jdbc.sql("UPDATE recruitments SET published_at = clock_timestamp() WHERE id = :id")
                .param("id", notice.recruitment()).update();
    }

    private void approve(UserEntity owner, UUID document, String quote, String state) throws Exception {
        String facts = json.writeValueAsString(Map.of("posts", List.of(
                Map.of("name", Map.of("value", "Analyst"), "additionalConditions", fact(quote)),
                Map.of("name", Map.of("value", "Operator"), "additionalConditions", fact(SIBLING)))));
        jdbc.sql("""
                INSERT INTO extraction_runs (id, document_id, requested_by, provider, model, state,
                    reviewed_facts, review_snapshot, catalog_fingerprint, reviewed_by, reviewed_at, review_reason)
                VALUES (:id, :doc, :owner, 'fixture', 'fixture', :state, CAST(:facts AS jsonb), '{}'::jsonb,
                    'fixture', :owner, clock_timestamp(), 'Synthetic fixture')
                """).param("id", UUID.randomUUID()).param("doc", document).param("owner", owner.getId())
                .param("state", state).param("facts", facts).update();
    }

    private static Map<String, ?> fact(String quote) {
        return Map.of("value", quote, "evidence", Map.of("page", 1, "quote", quote));
    }

    private record Notice(UUID recruitment, UUID post) {}
}
