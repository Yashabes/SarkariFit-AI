package com.sarkarifit.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.ai.provider.ExtractionProvider;
import com.sarkarifit.auth.security.JwtService;
import com.sarkarifit.discovery.adapter.RrbChandigarhAdapter;
import com.sarkarifit.discovery.model.Discovery.RunState;
import com.sarkarifit.discovery.net.DiscoveryFailure;
import com.sarkarifit.discovery.net.DiscoveryHttp;
import com.sarkarifit.discovery.repository.DiscoveryRuns;
import com.sarkarifit.discovery.service.DiscoveryPoller;
import com.sarkarifit.discovery.service.DiscoveryWorker;
import com.sarkarifit.document.service.DocumentWorker;
import com.sarkarifit.support.AbstractPostgresIntegrationTest;
import com.sarkarifit.user.entity.Role;
import com.sarkarifit.user.entity.UserEntity;
import com.sarkarifit.user.repository.UserRepository;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.time.Instant;
import java.time.OffsetDateTime;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.discovery.enabled=true", "app.extraction.poll-delay=600000"})
class DiscoveryIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final String SOURCE = "RRB_CHANDIGARH";
    private static final String ADMIN = "/api/v1/admin/discovery";
    private static final String MODIFIED = "Wed, 10 Jun 2026 10:00:00 GMT";

    @TempDir static Path storage;

    @Autowired private JdbcClient jdbc;
    @Autowired private UserRepository users;
    @Autowired private JwtService jwt;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private DiscoveryPoller poller;
    @Autowired private DiscoveryWorker discovery;
    @Autowired private DocumentWorker documents;
    @Autowired private DiscoveryRuns runs;
    @Autowired private com.sarkarifit.notification.NotificationWorker notifications;
    @Autowired private com.sarkarifit.ai.service.ExtractionWorker extraction;
    @Autowired private com.sarkarifit.amendment.AmendmentEvaluationWorker evaluations;
    @Autowired private com.sarkarifit.eligibility.service.EligibilityService eligibility;
    @Autowired private RrbChandigarhAdapter adapter;
    @MockitoBean private DiscoveryHttp http;
    @MockitoBean private ExtractionProvider provider;
    @MockitoBean private com.sarkarifit.ai.rag.provider.RagProvider rag;
    @Autowired private com.sarkarifit.ai.rag.service.AmendmentIndexWorker indexes;

    @MockitoBean private com.sarkarifit.ai.summary.provider.SummaryProvider summaryProvider;

    private DiscoveryHttp.Browser browser;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry properties) {
        properties.add("app.storage.local-root", () -> storage.toString());
    }

    @BeforeEach
    void setUp() {
        browser = mock(DiscoveryHttp.Browser.class);
        when(http.open(any())).thenReturn(browser);
        jdbc.sql("UPDATE discovery_sources SET next_run_at = clock_timestamp() + interval '1 day' WHERE code = 'SSC'").update();
        when(provider.model()).thenReturn("synthetic-model");
        when(provider.name()).thenReturn("synthetic-provider");
        due();
    }

    @AfterEach
    void reset() {
        jdbc.sql("DELETE FROM amendment_evaluations WHERE amendment_id IN (SELECT notice_id FROM recruitment_amendments WHERE link_reason='Verified fixture link')").update();
        jdbc.sql("DELETE FROM amendment_indexes WHERE amendment_id IN (SELECT notice_id FROM recruitment_amendments WHERE link_reason='Verified fixture link')").update();
        jdbc.sql("DELETE FROM recruitment_amendments WHERE link_reason='Verified fixture link'").update();
        jdbc.sql("DELETE FROM discovery_notices WHERE source_code IN ('RRB_CHANDIGARH','SSC','UP_POLICE','RRB_REGIONAL')").update();
        jdbc.sql("DELETE FROM discovery_runs WHERE source_code IN ('RRB_CHANDIGARH','SSC','UP_POLICE','RRB_REGIONAL')").update();
        jdbc.sql("""
                UPDATE discovery_sources SET claim_token = NULL, lease_until = NULL, etag = NULL, last_modified = NULL,
                    last_full_fetch_at = NULL, last_success_at = NULL, last_failure_at = NULL, failure_code = NULL,
                    consecutive_failures = 0 WHERE code = :code
                """).param("code", SOURCE).update();
        jdbc.sql("""
                DELETE FROM post_eligibility_policies WHERE source_document_id IN (
                    SELECT d.id FROM documents d JOIN users u ON u.id=d.uploader_id WHERE u.full_name='Discovery Fixture')
                """).update();
        jdbc.sql("DELETE FROM documents WHERE uploader_id IN (SELECT id FROM users WHERE full_name = 'Discovery Fixture')").update();
        jdbc.sql("DELETE FROM recruitments WHERE organization_id IN (SELECT id FROM organizations WHERE name = 'Synthetic RRB board')").update();
        jdbc.sql("DELETE FROM organizations WHERE name = 'Synthetic RRB board'").update();
    }

    @Test
    void discoversDeduplicatesAndReviewsBeforeImportingIntoExistingPipelines() throws Exception {
        var admin = account(Role.ADMIN);
        var user = account(Role.USER);
        UUID org = organization();
        var listing = listing();
        var main = adapter.listing().resolve("/uploads/2026/01/main%20notice.pdf");
        var correction = adapter.listing().resolve("/uploads/2026/01/draft-corrigendum.pdf");
        var mainBytes = pdf("Synthetic notice CEN 01/2026");
        when(browser.listing(isNull(), isNull())).thenReturn(listing);
        when(browser.listing("\"fixture-etag\"", MODIFIED)).thenReturn(listing);
        when(browser.pdf(eq(main), anyInt())).thenReturn(new DiscoveryHttp.Pdf(main, mainBytes));
        when(browser.pdf(eq(correction), anyInt())).thenReturn(new DiscoveryHttp.Pdf(correction, pdf("Synthetic amendment")));
        var manual = mvc.perform(multipart(ADMIN + "/notices/manual/rrb")
                        .file(new MockMultipartFile("file", "notice.pdf", "application/pdf", mainBytes))
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)).param("officialUrl", main.toString())
                        .param("title", "Synthetic new recruitment").param("noticeNumber", "CEN 01/2026").param("kind", "NOTICE"))
                .andExpect(status().isOk()).andReturn().getResponse();
        UUID manualId = UUID.fromString(json.readTree(manual.getContentAsString()).path("id").asText());
        poller.poll();
        due();
        poller.poll();

        assertThat(jdbc.sql("SELECT count(*) FROM discovery_notices").query(Long.class).single()).isEqualTo(2);
        assertThat(jdbc.sql("SELECT sum(staged_count) FROM discovery_runs").query(Long.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM recruitments WHERE organization_id = :org")
                .param("org", org).query(Long.class).single()).isZero();
        UUID notice = find("NOTICE");
        assertThat(notice).isEqualTo(manualId);
        UUID amendment = find("AMENDMENT");

        mvc.perform(get(ADMIN + "/notices").header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(status().isForbidden());
        mvc.perform(get(ADMIN + "/sources").header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[2].availability").value("AUTOMATED_ACCESS_PROHIBITED"));
        discovery.processNext();
        discovery.processNext();
        mvc.perform(get(ADMIN + "/notices/" + notice).header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("NEEDS_REVIEW"))
                .andExpect(jsonPath("$.pageCount").value(1))
                .andExpect(jsonPath("$.readablePages").value(1))
                .andExpect(jsonPath("$.pdf").doesNotExist());
        String request = json.writeValueAsString(java.util.Map.of("organizationId", org));
        importNotice(admin, amendment, request).andExpect(status().isConflict());
        var response = importNotice(admin, notice, request).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("IMPORTED")).andReturn().getResponse();
        var imported = json.readTree(response.getContentAsString());
        UUID doc = UUID.fromString(imported.path("documentId").asText());
        assertThat(jdbc.sql("SELECT published_at IS NULL FROM recruitments WHERE id = :id")
                .param("id", UUID.fromString(imported.path("recruitmentId").asText())).query(Boolean.class).single()).isTrue();
        assertThat(jdbc.sql("SELECT pdf IS NULL FROM discovery_notices WHERE id = :id")
                .param("id", notice).query(Boolean.class).single()).isTrue();
        importNotice(admin, notice, request).andExpect(status().isOk())
                .andExpect(jsonPath("$.documentId").value(doc.toString()));
        documents.processNext();
        discovery.processNext();
        assertThat(jdbc.sql("SELECT count(*) FROM extraction_runs WHERE document_id = :doc")
                .param("doc", doc).query(Long.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT summary_id FROM discovery_notices WHERE id = :id")
                .param("id", notice).query(UUID.class).single()).isNotNull();
        assertThat(jdbc.sql("SELECT extraction_state FROM discovery_notices WHERE id = :id")
                .param("id", notice).query(String.class).single()).isEqualTo("QUEUED");

        mvc.perform(post(ADMIN + "/notices/" + amendment + "/dismiss").header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("DISMISSED"));
    }

    @Test
    void tracksConditionalReadsFailuresAndBackoff() throws Exception {
        byte[] content = pdf("Synthetic PDF");
        var listing = listing();
        when(browser.listing(isNull(), isNull())).thenReturn(listing);
        when(browser.pdf(any(), anyInt())).thenAnswer(call -> new DiscoveryHttp.Pdf(call.getArgument(0), content));
        poller.poll();
        due();
        when(browser.listing("\"fixture-etag\"", MODIFIED)).thenReturn(
                new DiscoveryHttp.Listing(adapter.listing(), true, new byte[0], "\"fixture-etag\"", MODIFIED))
                .thenThrow(new DiscoveryFailure("TLS_VERIFICATION_FAILED"));
        poller.poll();
        assertThat(runs.recent(org.springframework.data.domain.PageRequest.of(0, 1)).getContent().getFirst().state())
                .isEqualTo(RunState.UNCHANGED);
        due();
        poller.poll();
        var status = runs.status(SOURCE, true, adapter.listing().toString());
        assertThat(status.lastSuccessAt()).isNotNull();
        assertThat(status.lastFailureAt()).isNotNull();
        assertThat(status.failureCode()).isEqualTo("TLS_VERIFICATION_FAILED");
        assertThat(status.nextRunAt()).isAfter(OffsetDateTime.now().toInstant().plusSeconds(200));
        poller.poll();
        verify(browser, org.mockito.Mockito.times(2)).listing("\"fixture-etag\"", MODIFIED);
    }

    @Test
    void recoversExpiredPollLeaseAndIgnoresTheStaleWorker() {
        var first = runs.claim(SOURCE).orElseThrow();
        assertThat(runs.claim(SOURCE)).isEmpty();
        jdbc.sql("UPDATE discovery_sources SET lease_until = clock_timestamp() - interval '1 second' WHERE code = :code")
                .param("code", SOURCE).update();
        var second = runs.claim(SOURCE).orElseThrow();
        runs.finish(first, RunState.SUCCEEDED, 1, 1, 1, null, 300, true, "\"stale\"", null);
        assertThat(runs.status(SOURCE, true, adapter.listing().toString()).lastSuccessAt()).isNull();
        runs.finish(second, RunState.FAILED, 0, 0, 0, "TEST_FAILURE", 300, false, null, null);
        assertThat(runs.recent(org.springframework.data.domain.PageRequest.of(0, 5)).getContent())
                .extracting(row -> row.errorCode()).containsExactlyInAnyOrder("LEASE_EXPIRED", "TEST_FAILURE");
    }

    @Test
    void stagesAndDeduplicatesAdminSuppliedUpPolicePdfWithoutFetchingIt() throws Exception {
        var admin = account(Role.ADMIN);
        var member = account(Role.USER);
        String route = ADMIN + "/notices/manual/up-police";
        var file = new MockMultipartFile("file", "fixture.pdf", "application/pdf", pdf("Synthetic UP Police notice"));
        String provenance = "https://uppbpb.gov.in/FilesUploaded/Notice/fixture.pdf";
        mvc.perform(multipart(route).file(file).header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(status().isForbidden());
        String id = null;
        for (int i = 0; i < 2; i++) {
            var result = mvc.perform(multipart(route).file(file).header(HttpHeaders.AUTHORIZATION, bearer(admin))
                            .param("officialUrl", provenance).param("noticeNumber", "FIXTURE-01")
                            .param("title", "Synthetic UP Police notice").param("kind", "NOTICE"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.canonicalUrl").value(provenance))
                    .andExpect(jsonPath("$.sourceCode").value("UP_POLICE"))
                    .andReturn().getResponse();
            String returned = json.readTree(result.getContentAsString()).path("id").asText();
            if (id != null) {
                assertThat(returned).isEqualTo(id);
            }
            id = returned;
        }
        discovery.processNext();
        mvc.perform(get(ADMIN + "/notices/" + id).header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("NEEDS_REVIEW"));
        mvc.perform(multipart(route).file(file).header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .param("officialUrl", "https://uppbpb.gov.in.evil.test/FilesUploaded/Notice/fixture.pdf")
                        .param("noticeNumber", "FIXTURE-01").param("title", "Synthetic fixture").param("kind", "NOTICE"))
                .andExpect(status().isUnprocessableEntity());
        org.mockito.Mockito.verifyNoInteractions(http);
    }

    @Test
    void manuallySuppliedRegionalCorrigendumRetainsMetadataAndRejectsTraversal() throws Exception {
        var admin = account(Role.ADMIN);
        String route = ADMIN + "/notices/manual/rrb";
        var file = new MockMultipartFile("file", "fixture.pdf", "application/pdf", pdf("Synthetic corrigendum"));
        String base = "https://www.rrbmumbai.gov.in/";
        mvc.perform(multipart(route).file(file).header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .param("officialUrl", base + "notices/change.pdf").param("title", "Correction")
                        .param("kind", "CORRIGENDUM").param("remarks", "Verify revised dates"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.remarks").value("Verify revised dates"))
                .andExpect(jsonPath("$.sourceCode").value("RRB_REGIONAL")).andExpect(jsonPath("$.kind").value("CORRIGENDUM"));
        mvc.perform(multipart(route).file(file).header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .param("officialUrl", base + "notices/../change.pdf").param("title", "Correction")
                        .param("kind", "CORRIGENDUM")).andExpect(status().isUnprocessableEntity());
        UUID id = find("CORRIGENDUM");
        jdbc.sql("UPDATE discovery_notices SET sha256=repeat('0', 64) WHERE id=:id").param("id", id).update();
        discovery.processNext();
        mvc.perform(get(ADMIN + "/notices/" + id).header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.errorCode").value("CHECKSUM_MISMATCH"));
        mvc.perform(post(ADMIN + "/notices/" + id + "/retry").header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("QUEUED"));
        org.mockito.Mockito.verifyNoInteractions(http);
    }

    @Test
    void verifiedAmendmentChangesRuleVersionAndReevaluatesPriorCandidateOnce() throws Exception {
        var admin = account(Role.ADMIN);
        var user = account(Role.USER);
        UUID org = organization(), recruitment = UUID.randomUUID(), postId = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO recruitments(id,organization_id,notice_number,title,official_notice_url,published_at)
                VALUES (:id,:org,'RR1','Clerk','https://www.rrbcdg.gov.in/original.pdf',now())
                """).param("id", recruitment).param("org", org).update();
        jdbc.sql("INSERT INTO job_posts(id,recruitment_id,code,title,category) VALUES (:id,:r,'CLK','Clerk','General')")
                .param("id", postId).param("r", recruitment).update();
        mvc.perform(patch("/api/v1/profile")
                .header(HttpHeaders.AUTHORIZATION, bearer(user)).contentType(MediaType.APPLICATION_JSON)
                .content(json.createObjectNode().put("nationality","Indian").toString())).andExpect(status().isOk());
        var old = eligibility.evaluate(postId, user.getId());
        String quote = "RR1 revised Clerk appointment. Revised vacancies 20. Indian nationals.";
        var file = new MockMultipartFile("file", "revision.pdf", "application/pdf", pdf(quote));
        var upload = mvc.perform(multipart(ADMIN + "/notices/manual/rrb").file(file)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)).param("officialUrl","https://www.rrbcdg.gov.in/revised.pdf")
                        .param("title","Revised Clerk notice").param("kind","CORRIGENDUM"))
                .andExpect(status().isOk()).andReturn();
        String id = json.readTree(upload.getResponse().getContentAsString()).required("id").asText();
        discovery.processNext();
        String root = "/api/v1/admin/amendments";
        String link = json.createObjectNode().put("noticeId", id).put("recruitmentId", recruitment.toString())
                .put("reason","Verified fixture link").toString();
        mvc.perform(post(root).header(HttpHeaders.AUTHORIZATION,bearer(user)).contentType(MediaType.APPLICATION_JSON)
                .content(link)).andExpect(status().isForbidden());
        mvc.perform(post(root).header(HttpHeaders.AUTHORIZATION,bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(link)).andExpect(status().isOk()).andExpect(jsonPath("$.version_no").value(2));
        mvc.perform(get("/api/v1/jobs/" + postId)).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/admin/recruitments/" + recruitment + "/publish")
                .header(HttpHeaders.AUTHORIZATION,bearer(admin))).andExpect(status().isConflict());
        documents.processNext();
        discovery.processNext();
        var facts = json.createObjectNode();
        var evidence = json.createObjectNode().put("page",1).put("quote",quote);
        facts.putObject("noticeNumber").put("value","RR1").set("evidence",evidence);
        var revisedPost = facts.putArray("posts").addObject();
        revisedPost.putObject("name").put("value","Clerk").set("evidence",evidence);
        revisedPost.putObject("vacancyCount").put("value",20).set("evidence",evidence);
        when(provider.extract(any(),any())).thenReturn(facts.toString());
        extraction.processNext();
        jdbc.sql("UPDATE job_posts SET vacancy_count=20 WHERE id=:id").param("id",postId).update();
        String policy = """
                {"mandatory":{"type":"ATTRIBUTE","attribute":"NATIONALITY","accepted":["Indian"],
                "evidence":{"section":"Nationality","page":1,"quote":"Indian nationals."}}}
                """;
        mvc.perform(put(
                        "/api/v1/admin/posts/" + postId + "/eligibility-policy")
                .header(HttpHeaders.AUTHORIZATION,bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(policy)).andExpect(status().isOk());
        var detail = mvc.perform(get(root + "/" + id).header(HttpHeaders.AUTHORIZATION,bearer(admin))).andReturn();
        String fingerprint = json.readTree(detail.getResponse().getContentAsString()).required("catalogFingerprint").asText();
        var decision = json.createObjectNode().put("reason","Verified revised vacancies").put("catalogFingerprint",fingerprint);
        String activate = root + "/" + id + "/activate";
        mvc.perform(post(activate).header(HttpHeaders.AUTHORIZATION,bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(decision.toString())).andExpect(status().isConflict());
        UUID run = jdbc.sql("SELECT extraction_run_id FROM discovery_notices WHERE id=:id")
                .param("id",UUID.fromString(id)).query(UUID.class).single();
        mvc.perform(post("/api/v1/admin/extractions/" + run + "/review").header(HttpHeaders.AUTHORIZATION,bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(decision.deepCopy().put("decision","APPROVE").toString()))
                .andExpect(status().isOk());
        for (int attempt=0; attempt<2; attempt++) {
            mvc.perform(post(activate).header(HttpHeaders.AUTHORIZATION,bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                    .content(decision.toString())).andExpect(status().isOk())
                    .andExpect(jsonPath("$.after_catalog.posts[0].vacancy_count").value(20));
        }
        evaluations.processNext();
        assertThat(jdbc.sql("SELECT rule_version FROM eligibility_results WHERE user_id=:u AND post_id=:p")
                .param("u",user.getId()).param("p",postId).query(String.class).single()).isNotEqualTo(old.ruleVersion());
        assertThat(jdbc.sql("SELECT status FROM eligibility_results WHERE user_id=:u AND post_id=:p")
                .param("u",user.getId()).param("p",postId).query(String.class).single()).isEqualTo("ELIGIBLE");
        when(rag.embed(any())).thenAnswer(call -> {
            java.util.List<String> inputs = call.getArgument(0);
            return inputs.stream().map(input -> {
                float[] vector = new float[1536];
                vector[0] = 1f;
                return vector;
            }).toList();
        });
        indexes.processNext();
        assertThat(jdbc.sql("SELECT count(*) FROM rag_indexes WHERE post_id=:p AND review_id=:review")
                .param("p",postId).param("review",run).query(Long.class).single()).isOne();
        mvc.perform(get("/api/v1/jobs/" + postId)).andExpect(status().isOk());
        var cancellation = new MockMultipartFile("file","withdrawal.pdf","application/pdf",pdf("RR1 Clerk recruitment cancelled."));
        var cancelledUpload = mvc.perform(multipart(ADMIN + "/notices/manual/rrb").file(cancellation)
                .header(HttpHeaders.AUTHORIZATION,bearer(admin)).param("officialUrl","https://rrbcdg.gov.in/cancelled.pdf")
                .param("title","RR1 cancellation").param("kind","CANCELLATION")).andExpect(status().isOk()).andReturn();
        String cancelledId = json.readTree(cancelledUpload.getResponse().getContentAsString()).required("id").asText();
        discovery.processNext();
        var linked = mvc.perform(post(root).header(HttpHeaders.AUTHORIZATION,bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(link.replace(id,cancelledId))).andExpect(status().isOk()).andExpect(jsonPath("$.version_no").value(3))
                .andExpect(jsonPath("$.prior_document").isString()).andReturn();
        String cancelFingerprint = json.readTree(linked.getResponse().getContentAsString()).required("catalogFingerprint").asText();
        documents.processNext();
        mvc.perform(post(root + "/" + cancelledId + "/activate").header(HttpHeaders.AUTHORIZATION,bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(decision.put("catalogFingerprint",cancelFingerprint).toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cancelled").value(true));
        jdbc.sql("""
                UPDATE notification_outbox SET available_at=now()-interval '3 days'
                WHERE edition=:edition AND user_id=:user AND post_id=:post AND kind='CANCELLATION'
                """).param("edition",cancelledId).param("user",user.getId()).param("post",postId).update();
        notifications.processNext();
        assertThat(jdbc.sql("SELECT official_url FROM notifications WHERE user_id=:u AND post_id=:p AND kind='CANCELLATION'")
                .param("u",user.getId()).param("p",postId).query(String.class).single()).isEqualTo("https://rrbcdg.gov.in/cancelled.pdf");
        mvc.perform(post("/api/v1/admin/recruitments/" + recruitment + "/publish").header(HttpHeaders.AUTHORIZATION,bearer(admin)))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/v1/jobs/" + postId)).andExpect(status().isNotFound());

    }

    private org.springframework.test.web.servlet.ResultActions importNotice(UserEntity admin, UUID id, String body) throws Exception {
        return mvc.perform(post(ADMIN + "/notices/" + id + "/import").header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private DiscoveryHttp.Listing listing() throws Exception {
        try (var fixture = getClass().getResourceAsStream("/discovery/rrb-chandigarh-synthetic.html")) {
            return new DiscoveryHttp.Listing(adapter.listing(), false, fixture.readAllBytes(), "\"fixture-etag\"", MODIFIED);
        }
    }

    private UUID find(String kind) {
        return jdbc.sql("SELECT id FROM discovery_notices WHERE kind = :kind").param("kind", kind).query(UUID.class).single();
    }

    private void due() {
        jdbc.sql("UPDATE discovery_sources SET next_run_at = clock_timestamp() - interval '1 second' WHERE code = :code")
                .param("code", SOURCE).update();
    }

    private UserEntity account(Role role) {
        return users.save(UserEntity.create(UUID.randomUUID() + "@example.test", "unused-fixture-hash",
                "Discovery Fixture", role, true, Instant.now()));
    }

    private String bearer(UserEntity user) {
        return "Bearer " + jwt.issueAccessToken(user);
    }

    private UUID organization() {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO organizations VALUES (:id,:code,'Synthetic RRB board','https://example.test')")
                .param("id", id).param("code", id.toString()).update();
        return id;
    }

    private static byte[] pdf(String text) throws Exception {
        try (var document = new PDDocument(); var bytes = new ByteArrayOutputStream()) {
            var page = new PDPage();
            document.addPage(page);
            try (var content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                content.newLineAtOffset(45, 750);
                content.showText(text);
                content.endText();
            }
            document.save(bytes);
            return bytes.toByteArray();
        }
    }
}
