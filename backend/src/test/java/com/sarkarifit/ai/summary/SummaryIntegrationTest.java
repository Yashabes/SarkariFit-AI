package com.sarkarifit.ai.summary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.ai.summary.model.Summary.ChangeKind;
import com.sarkarifit.ai.summary.model.Summary.Kind;
import com.sarkarifit.ai.summary.model.Summary.Phase;
import com.sarkarifit.ai.summary.model.Summary.Side;
import com.sarkarifit.ai.summary.provider.SummaryProvider;
import com.sarkarifit.ai.summary.service.SummaryWorker;
import com.sarkarifit.ai.summary.repository.SummaryRepository;
import com.sarkarifit.auth.security.JwtService;
import com.sarkarifit.document.service.DocumentWorker;
import com.sarkarifit.support.AbstractPostgresIntegrationTest;
import com.sarkarifit.user.entity.Role;
import com.sarkarifit.user.entity.UserEntity;
import com.sarkarifit.user.repository.UserRepository;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@AutoConfigureMockMvc
class SummaryIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final String DOCUMENTS = "/api/v1/documents/";
    private static final String ADMIN = "/api/v1/admin/documents/";
    private static final String LATE_FACT = "Applications close on 29 December 2026.";
    private static final String DEADLINE_EARLIER = "Applications close on 25 December 2026.";
    private static final String QUALIFICATION = "Indian nationality is required.";

    @TempDir static Path storage;

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private UserRepository users;
    @Autowired private JwtService jwt;
    @Autowired private JdbcClient jdbc;
    @Autowired private DocumentWorker ingestion;
    @Autowired private SummaryWorker worker;
    @Autowired private SummaryRepository summaries;
    @MockitoBean private SummaryProvider provider;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry properties) {
        properties.add("app.storage.local-root", () -> storage.toString());
    }

    @BeforeEach
    void providerFixture() {
        when(provider.map(anyString(), any())).thenAnswer(call -> map(call.getArgument(1)));
        when(provider.reduce(anyString(), any())).thenAnswer(call -> {
            SummaryProvider.Group group = call.getArgument(1);
            return new SummaryProvider.Reduction(group.findings().stream().limit(group.limit()).map(SummaryProvider.Item::id).toList());
        });
    }

    @AfterEach
    void removeFixtureDocuments() {
        jdbc.sql("""
                DELETE FROM post_eligibility_policies WHERE source_document_id IN (
                    SELECT d.id FROM documents d JOIN users u ON u.id=d.uploader_id WHERE u.full_name='Summary Fixture'
                )
                """).update();
        jdbc.sql("DELETE FROM documents WHERE uploader_id IN (SELECT id FROM users WHERE full_name = 'Summary Fixture')").update();
        jdbc.sql("DELETE FROM recruitments WHERE notice_number = 'SUMMARY-FIXTURE'").update();
        jdbc.sql("DELETE FROM organizations WHERE name = 'Summary Fixture Board'").update();
    }

    @Test
    void summarizesEveryReadablePageOfAnUploadedPdfAndRetainsLateEvidence() throws Exception {
        var owner = account(Role.USER);
        var stranger = account(Role.USER);
        var admin = account(Role.ADMIN);
        UUID document = upload(owner);
        start(DOCUMENTS, owner, document, body("SECTION_WISE", "EN", true)).andExpect(status().isConflict());
        ingestion.processNext();
        start(DOCUMENTS, owner, document, body("SECTION_WISE", "EN", false)).andExpect(status().isUnprocessableEntity());
        start(DOCUMENTS, stranger, document, body("SECTION_WISE", "EN", true)).andExpect(status().isNotFound());
        start(ADMIN, admin, document, body("SECTION_WISE", "EN", true)).andExpect(status().isNotFound());
        UUID id = queued(DOCUMENTS, owner, document, body("SECTION_WISE", "EN", true));
        assertThat(queued(DOCUMENTS, owner, document, body("SECTION_WISE", "EN", true))).isEqualTo(id);
        read(DOCUMENTS, stranger, document, id).andExpect(status().isNotFound());
        read(DOCUMENTS, owner, document, id).andExpect(jsonPath("$.state").value("PENDING"));
        doAnswer(call -> {
            SummaryProvider.Chunk input = call.getArgument(1);
            assertThat(input.text()).doesNotContain("private.person@example.test");
            return map(input);
        }).when(provider).map(anyString(), any());
        worker.processNext();

        read(DOCUMENTS, owner, document, id).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.state").value("SUCCEEDED"))
                .andExpect(jsonPath("$.mappedChunks").value(23)).andExpect(jsonPath("$.totalChunks").value(23))
                .andExpect(jsonPath("$.result.coverage[0].totalPages").value(24))
                .andExpect(jsonPath("$.result.coverage[0].processedPages").value(23))
                .andExpect(jsonPath("$.result.coverage[0].unreadablePages[0]").value(5))
                .andExpect(jsonPath("$.result.keyFacts[0].citation.page").value(24))
                .andExpect(jsonPath("$.result.keyFacts[0].citation.quote").value(LATE_FACT));
        assertThat(id(start(DOCUMENTS, owner, document, body("SECTION_WISE", "EN", true)).andExpect(status().isOk())))
                .isEqualTo(id);
        verify(provider, atLeast(4)).reduce(anyString(), any());
    }

    @Test
    void supportsFocusedModesAndSharesTheOfficialCacheOnlyWhileTheSourceIsAccessible() throws Exception {
        var admin = account(Role.ADMIN);
        var candidate = account(Role.USER);
        var other = account(Role.USER);
        var official = recruitment();
        UUID document = seedDocument(admin, official.notice(), QUALIFICATION, 0);
        start(DOCUMENTS, candidate, document, body("QUICK", "EN", false)).andExpect(status().isNotFound());
        start(ADMIN, candidate, document, body("QUICK", "EN", false)).andExpect(status().isForbidden());
        UUID quick = queued(ADMIN, admin, document, body("QUICK", "EN", false));
        worker.processNext();
        publish(admin, official, document);
        assertThat(id(start(DOCUMENTS, candidate, document, body("QUICK", "EN", false)).andExpect(status().isOk())))
                .isEqualTo(quick);
        read(DOCUMENTS, other, document, quick).andExpect(status().isOk());
        for (String mode : List.of("ELIGIBILITY", "SYLLABUS", "FEES_SALARY", "DATES")) {
            UUID id = queued(DOCUMENTS, candidate, document, body(mode, "HI", false));
            worker.processNext();
            read(DOCUMENTS, candidate, document, id).andExpect(jsonPath("$.mode").value(mode))
                    .andExpect(jsonPath("$.language").value("HI"))
                    .andExpect(jsonPath("$.state").value("SUCCEEDED"))
                    .andExpect(jsonPath("$.result.highlights[0].citation.officialUrl").value("https://example.test/official.pdf"));
        }
        seedDocument(admin, official.notice(), "A newer unapproved version.", 20);
        read(DOCUMENTS, other, document, quick).andExpect(status().isNotFound());
        read(ADMIN, admin, document, quick).andExpect(status().isOk());
    }

    @Test
    void comparisonRequiresBothSourcesAndReturnsBothVerifiedCitations() throws Exception {
        var owner = account(Role.USER);
        var other = account(Role.USER);
        UUID earlier = seedDocument(owner, null, DEADLINE_EARLIER, 0);
        UUID current = seedDocument(owner, null, LATE_FACT, 10);
        UUID privateOther = seedDocument(other, null, "Other user's private evidence.", 0);
        start(DOCUMENTS, owner, current, Map.of("mode", "AMENDMENT_COMPARISON", "language", "EN",
                "earlierDocumentId", privateOther, "allowPrivateDocumentProcessing", true)).andExpect(status().isNotFound());
        Map<String, ?> request = Map.of("mode", "AMENDMENT_COMPARISON", "language", "EN",
                "earlierDocumentId", earlier, "allowPrivateDocumentProcessing", true);
        UUID id = queued(DOCUMENTS, owner, current, request);
        when(provider.compare(anyString(), any())).thenAnswer(call -> {
            SummaryProvider.Group group = call.getArgument(1);
            assertThat(group.findings()).extracting(SummaryProvider.Item::side).containsExactly(Side.EARLIER, Side.CURRENT);
            return new SummaryProvider.Comparison(List.of(
                    new SummaryProvider.DraftChange(ChangeKind.CHANGED, "The deadline moved from 25 to 29 December 2026.",
                            group.findings().stream().map(SummaryProvider.Item::id).toList()),
                    new SummaryProvider.DraftChange(ChangeKind.CHANGED, "Wrong comparison.", List.of(group.findings().getFirst().id()))));
        });
        worker.processNext();
        read(DOCUMENTS, owner, current, id).andExpect(jsonPath("$.result.changes.length()").value(1))
                .andExpect(jsonPath("$.result.changes[0].citations[0].documentId").value(earlier.toString()))
                .andExpect(jsonPath("$.result.changes[0].citations[1].documentId").value(current.toString()));
    }

    @Test
    void personalizationUsesApprovedEvidenceAndKeepsProfileDetailsOutOfProviderRequests() throws Exception {
        var admin = account(Role.ADMIN);
        var candidate = account(Role.USER);
        var other = account(Role.USER);
        var official = recruitment();
        UUID document = seedDocument(admin, official.notice(), "Analyst\n" + QUALIFICATION + " Unreviewed source text.", 0);
        publish(admin, official, document);
        jdbc.sql("""
                INSERT INTO post_eligibility_policies(post_id, source_document_id, policy)
                VALUES (:post, :doc, CAST(:policy AS jsonb))
                """).param("post", official.post()).param("doc", document).param("policy", """
                {"mandatory":{"type":"ATTRIBUTE","attribute":"NATIONALITY","accepted":["Indian"],
                 "evidence":{"page":1,"quote":"Indian nationality is required.","section":"Qualifications"}}}
                """).update();
        profile(candidate, "Indian");
        var request = Map.of("mode", "PERSONALIZED", "language", "EN", "postId", official.post());
        UUID id = queued(DOCUMENTS, candidate, document, request);
        read(DOCUMENTS, other, document, id).andExpect(status().isNotFound());
        doAnswer(call -> {
            SummaryProvider.Chunk input = call.getArgument(1);
            assertThat(input.text()).isIn(QUALIFICATION, "Analyst");
            return map(input);
        }).when(provider).map(anyString(), any());
        worker.processNext();
        read(DOCUMENTS, candidate, document, id).andExpect(jsonPath("$.state").value("SUCCEEDED"))
                .andExpect(jsonPath("$.result.coverageScope").value("APPROVED_POST_EVIDENCE"))
                .andExpect(jsonPath("$.result.eligibility.status").value("ELIGIBLE"));
        profile(candidate, "Canadian");
        read(DOCUMENTS, candidate, document, id).andExpect(status().isConflict());
        UUID revised = queued(DOCUMENTS, candidate, document, request);
        assertThat(revised).isNotEqualTo(id);
        worker.processNext();
        read(DOCUMENTS, candidate, document, revised).andExpect(jsonPath("$.result.eligibility.status").value("NOT_ELIGIBLE"));
    }

    @Test
    void retriesProviderFailureAndRejectsUnsupportedQuotesAndNumbers() throws Exception {
        var owner = account(Role.USER);
        UUID document = seedDocument(owner, null, QUALIFICATION, 0);
        UUID id = queued(DOCUMENTS, owner, document, body("QUICK", "EN", true));
        doThrow(new IllegalStateException("Synthetic provider response body")).when(provider).map(anyString(), any());
        worker.processNext();
        read(DOCUMENTS, owner, document, id).andExpect(jsonPath("$.state").value("PENDING"))
                .andExpect(jsonPath("$.attempts").value(1))
                .andExpect(jsonPath("$.errorCode").value("PROVIDER_OR_PROCESSING_ERROR"));
        jdbc.sql("UPDATE document_summaries SET available_at = clock_timestamp() WHERE id = :id").param("id", id).update();
        doAnswer(call -> new SummaryProvider.Mapping(List.of(new SummaryProvider.Draft(Kind.FACT, "Fake quote", "Unverified"),
                new SummaryProvider.Draft(Kind.KEY_FACT, "The age limit is 99.", QUALIFICATION))))
                .when(provider).map(anyString(), any());
        worker.processNext();
        read(DOCUMENTS, owner, document, id).andExpect(jsonPath("$.state").value("SUCCEEDED"))
                .andExpect(jsonPath("$.attempts").value(2))
                .andExpect(jsonPath("$.result.evidenceStatus").value("NO_RELEVANT_EVIDENCE"))
                .andExpect(jsonPath("$.result.highlights").isEmpty());
    }

    @Test
    void reclaimsExpiredJobsAndRejectsWritesFromTheStaleClaim() throws Exception {
        var owner = account(Role.USER);
        UUID document = seedDocument(owner, null, QUALIFICATION, 0);
        UUID id = queued(DOCUMENTS, owner, document, body("QUICK", "EN", true));
        var first = summaries.claim().orElseThrow();
        jdbc.sql("UPDATE document_summaries SET lease_until = clock_timestamp() - interval '1 second' WHERE id = :id")
                .param("id", id).update();
        worker.processNext();
        assertThat(summaries.progress(first, Phase.MAPPING, 0, 1)).isFalse();
        read(DOCUMENTS, owner, document, id).andExpect(jsonPath("$.state").value("SUCCEEDED"))
                .andExpect(jsonPath("$.attempts").value(2));
    }

    private static SummaryProvider.Mapping map(SummaryProvider.Chunk input) {
        String quote = input.text().lines().filter(line -> !line.contains("[REDACTED")).findFirst().orElse("");
        return new SummaryProvider.Mapping(List.of(new SummaryProvider.Draft(
                quote.startsWith("Applications close") ? Kind.KEY_FACT : Kind.FACT, quote, quote)));
    }

    private UUID upload(UserEntity owner) throws Exception {
        try (var pdf = new PDDocument(); var output = new ByteArrayOutputStream()) {
            for (int number = 1; number <= 24; number++) {
                var page = new PDPage();
                pdf.addPage(page);
                if (number == 5) {
                    continue;
                }
                try (var content = new PDPageContentStream(pdf, page)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                    content.newLineAtOffset(45, 750);
                    content.showText(number == 24 ? LATE_FACT : "Synthetic policy clause " + number + ".");
                    if (number == 2) {
                        content.newLineAtOffset(0, -20);
                        content.showText("Contact private.person@example.test.");
                    }
                    content.endText();
                }
            }
            pdf.save(output);
            var file = new MockMultipartFile("file", "synthetic-long-notice.pdf", MediaType.APPLICATION_PDF_VALUE, output.toByteArray());
            return id(mvc.perform(multipart("/api/v1/documents").file(file).header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                    .andExpect(status().isAccepted()));
        }
    }

    private UUID seedDocument(UserEntity owner, UUID recruitment, String text, int offset) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO documents(id,uploader_id,scope,recruitment_id,official_url,file_name,size_bytes,sha256,created_at)
                VALUES (:id,:owner,:scope,CAST(:notice AS uuid),:url,'fixture.pdf',500,:checksum,
                        clock_timestamp() + make_interval(secs => :offset))
                """).param("id", id).param("owner", owner.getId()).param("scope", recruitment == null ? "PRIVATE" : "OFFICIAL")
                .param("notice", recruitment == null ? null : recruitment.toString())
                .param("url", recruitment == null ? null : "https://example.test/official.pdf")
                .param("checksum", id.toString()).param("offset", offset).update();
        jdbc.sql("INSERT INTO ingestion_jobs(document_id,state,page_count) VALUES (:id,'SUCCEEDED',1)").param("id", id).update();
        jdbc.sql("INSERT INTO document_pages VALUES (:id,1,:text,false)").param("id", id).param("text", text).update();
        return id;
    }

    private Official recruitment() {
        UUID organization = UUID.randomUUID();
        UUID notice = UUID.randomUUID();
        UUID post = UUID.randomUUID();
        jdbc.sql("INSERT INTO organizations VALUES (:id,:code,'Summary Fixture Board','https://example.test')")
                .param("id", organization).param("code", organization.toString()).update();
        jdbc.sql("""
                INSERT INTO recruitments(id,organization_id,notice_number,title,official_notice_url)
                VALUES (:id,:org,'SUMMARY-FIXTURE','Synthetic summary notice','https://example.test/notice')
                """).param("id", notice).param("org", organization).update();
        jdbc.sql("""
                INSERT INTO job_posts(id,recruitment_id,code,title,category)
                VALUES (:id,:notice,'AN','Analyst','Technical')
                """).param("id", post).param("notice", notice).update();
        return new Official(notice, post);
    }

    private void publish(UserEntity admin, Official official, UUID doc) {
        jdbc.sql("""
                INSERT INTO extraction_runs(id,document_id,requested_by,provider,model,state,reviewed_facts,
                    review_snapshot,catalog_fingerprint,reviewed_by,reviewed_at,review_reason)
                VALUES (:id,:doc,:admin,'fixture','fixture','APPROVED',CAST(:facts AS jsonb),'{}','fixture',:admin,
                    clock_timestamp(),'Synthetic example')
                """).param("id", UUID.randomUUID()).param("doc", doc).param("admin", admin.getId()).param("facts", """
                {"posts":[{"name":{"value":"Analyst","evidence":{"page":1,"quote":"Analyst"}},
                "nationality":{"value":"Indian","evidence":{"page":1,"quote":"Indian nationality is required."}}}]}
                """).update();
        jdbc.sql("UPDATE recruitments SET published_at=clock_timestamp() WHERE id=:id").param("id", official.notice()).update();
    }

    private void profile(UserEntity account, String nationality) throws Exception {
        mvc.perform(patch("/api/v1/profile").header(HttpHeaders.AUTHORIZATION, bearer(account))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("nationality", nationality))))
                .andExpect(status().isOk());
    }

    private UserEntity account(Role role) {
        return users.save(UserEntity.create(UUID.randomUUID() + "@example.test", "synthetic-unused-hash",
                "Summary Fixture", role, true, Instant.now()));
    }

    private String bearer(UserEntity user) {
        return "Bearer " + jwt.issueAccessToken(user);
    }

    private ResultActions start(String base, UserEntity user, UUID doc, Map<String, ?> request) throws Exception {
        return mvc.perform(post(base + doc + "/summaries").header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request)));
    }

    private ResultActions read(String base, UserEntity user, UUID doc, UUID id) throws Exception {
        return mvc.perform(get(base + doc + "/summaries/" + id).header(HttpHeaders.AUTHORIZATION, bearer(user)));
    }

    private UUID queued(String base, UserEntity user, UUID doc, Map<String, ?> request) throws Exception {
        return id(start(base, user, doc, request).andExpect(status().isAccepted()));
    }

    private UUID id(ResultActions action) throws Exception {
        JsonNode body = json.readTree(action.andReturn().getResponse().getContentAsString());
        return UUID.fromString(body.has("id") ? body.path("id").asText() : body.path("documentId").asText());
    }

    private static Map<String, ?> body(String mode, String language, boolean consent) {
        return Map.of("mode", mode, "language", language, "allowPrivateDocumentProcessing", consent);
    }

    private record Official(UUID notice, UUID post) {}
}
