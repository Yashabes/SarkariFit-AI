package com.sarkarifit.exam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.ai.rag.RagSettings;
import com.sarkarifit.ai.rag.provider.RagProvider;
import com.sarkarifit.auth.security.CookieService;
import com.sarkarifit.auth.security.JwtService;
import com.sarkarifit.support.AbstractPostgresIntegrationTest;
import com.sarkarifit.user.entity.Role;
import com.sarkarifit.user.entity.UserEntity;
import com.sarkarifit.user.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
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
class ExamComparisonIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final String COMPARE = "/api/v1/jobs/compare";
    private static final String SYLLABUS = "/api/v1/syllabus/compare";
    private static final String PLAN = "/api/v1/syllabus/preparation";
    private static final String OFFICIAL_PDF_URL = "https://example.test/approved.pdf";

    @Autowired private JdbcClient jdbc;
    @Autowired private UserRepository users;
    @Autowired private JwtService jwt;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @MockitoBean private RagProvider provider;

    private final List<UUID> documents = new ArrayList<>();
    private final List<UUID> recruitments = new ArrayList<>();
    private final List<UUID> organizations = new ArrayList<>();

    @AfterEach
    void cleanup() {
        delete("documents", documents);
        delete("recruitments", recruitments);
        delete("organizations", organizations);
    }

    @Test
    void comparesCitedReviewedFactsAndPreservesUnknownsAndInputOrder() throws Exception {
        var user = account(Role.USER);
        var admin = account(Role.ADMIN);
        var official = newNotice(false);
        UUID analyst = newPost(official, "Analyst");
        newPost(official, "Operator");
        var facts = new HashMap<String, Object>();
        facts.put("name", fact("Analyst", 1, "Post: Analyst"));
        facts.put("qualifications", fact("Bachelor's degree", 4, "Analyst: Bachelor's degree or equivalent."));
        facts.put("minimumAge", fact(18, 4, "Minimum age: 18 years"));
        facts.put("fees", fact("Exempt for listed groups", 7, "Exempt for listed groups"));
        facts.put("salary", fact("Level 6", 9, "Analyst Pay: Level 6"));
        facts.put("closesOn", fact("2027-01-10", 1, "Closing date: 10 January 2027"));
        facts.put("selectionStages", fact("Written examination", 10, "Stage 1: Written examination"));
        facts.put("syllabus", fact("Algebra; Reasoning", 14, "Algebra; Reasoning"));
        var active = approved(admin, official, List.of(facts, Map.of(
                "name", fact("Operator", 1, "Post: Operator"),
                "fees", fact("Fee 900", 2, "Operator: Fee 900"))));
        var legacy = newNotice(true);
        UUID manualPost = newPost(legacy, "Clerk");
        jdbc.sql("""
                INSERT INTO eligibility_rules(post_id, minimum_age, age_cutoff_date, qualification_level, official_reference)
                VALUES (:post, 19, DATE '2027-01-01', 'TWELFTH', 'Minimum requirements')
                """).param("post", manualPost).update();

        request(COMPARE, user, List.of(manualPost, analyst), "HI", false).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.labels.unknown").value("जानकारी उपलब्ध नहीं"))
                .andExpect(jsonPath("$.exams[0].postId").value(manualPost.toString()))
                .andExpect(jsonPath("$.exams[0].sourceStatus").value("PUBLISHED_CATALOG"))
                .andExpect(jsonPath("$.exams[0].facts.minimumAge.value").value(19))
                .andExpect(jsonPath("$.exams[0].facts.minimumAge.citation.page").isEmpty())
                .andExpect(jsonPath("$.exams[0].facts.syllabus").isEmpty())
                .andExpect(jsonPath("$.exams[1].sourceStatus").value("APPROVED_DOCUMENT"))
                .andExpect(jsonPath("$.exams[1].facts.minimumAge.value").value(18))
                .andExpect(jsonPath("$.exams[1].facts.maximumAge").isEmpty())
                .andExpect(jsonPath("$.exams[1].facts.fees.value").value("Exempt for listed groups"))
                .andExpect(jsonPath("$.exams[1].facts.pay.value").value("Level 6"))
                .andExpect(jsonPath("$.exams[1].facts.closesOn.value").value("2027-01-10"))
                .andExpect(jsonPath("$.exams[1].facts.selectionStages.value").value("Written examination"))
                .andExpect(jsonPath("$.exams[1].facts.syllabus.citation.page").value(14))
                .andExpect(jsonPath("$.exams[1].facts.syllabus.citation.documentId").value(active.document().toString()))
                .andExpect(jsonPath("$.exams[1].facts.syllabus.citation.reviewId").value(active.review().toString()))
                .andExpect(jsonPath("$.exams[1].facts.syllabus.citation.officialUrl").value(OFFICIAL_PDF_URL));
        verifyNoInteractions(provider);
    }

    @Test
    void reportsExactCommonAndUniqueTopicsWhileKeepingExclusionsAndUnknownsOutOfGuidance() throws Exception {
        var user = account(Role.USER);
        var admin = account(Role.ADMIN);
        UUID first = exam(admin, "Analyst", "Syllabus: Algebra; English (grammar, vocabulary); Reasoning; "
                + "Algebra; Excluded: Geometry, Trigonometry; Refer to Annexure II");
        UUID second = exam(admin, "Auditor", "ＡＬＧＥＢＲＡ; Logical Reasoning; Geometry basics");
        UUID unknown = newPost(newNotice(true), "Field Assistant");

        request(SYLLABUS, user, List.of(first, second, unknown), "EN", false).andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestionStatus").value("NOT_REQUESTED"))
                .andExpect(jsonPath("$.commonTopics.length()").value(1))
                .andExpect(jsonPath("$.commonTopics[0].key").value("algebra"))
                .andExpect(jsonPath("$.commonTopics[0].occurrences[1].officialTerm").value("ＡＬＧＥＢＲＡ"))
                .andExpect(jsonPath("$.uniqueTopics.length()").value(4))
                .andExpect(jsonPath("$.uniqueTopics[0].occurrences[0].officialTerm").value("English (grammar, vocabulary)"))
                .andExpect(jsonPath("$.exams[0].topicCount").value(3))
                .andExpect(jsonPath("$.exams[0].status").value("PARTIAL_EXCERPT"))
                .andExpect(jsonPath("$.exams[2].status").value("UNKNOWN"))
                .andExpect(jsonPath("$.scopeNote").value(containsString("may appear in another official syllabus")));

        request(PLAN, user, List.of(first, second, unknown), "HI", false).andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].type").value("SHARED_TOPICS"))
                .andExpect(jsonPath("$.steps[0].advice").value(containsString("साझा विषय")))
                .andExpect(jsonPath("$.steps[0].topics[0].key").value("algebra"))
                .andExpect(jsonPath("$.steps[0].citations[0].page").value(12))
                .andExpect(jsonPath("$.steps[1].type").value("POST_TOPICS"))
                .andExpect(jsonPath("$.steps[2].type").value("CHECK_OFFICIAL_SYLLABUS"))
                .andExpect(jsonPath("$.steps[-1].postIds[0]").value(unknown.toString()))
                .andExpect(jsonPath("$.steps[-1].topics").isEmpty());
        verifyNoInteractions(provider);
    }

    @Test
    void keepsSemanticCandidatesAdvisoryAndPreservesDeterministicResultsOnProviderFailure() throws Exception {
        var user = account(Role.USER);
        var admin = account(Role.ADMIN);
        UUID first = exam(admin, "Analyst", "Algebra; Reasoning");
        UUID second = exam(admin, "Auditor", "Logical Reasoning; Arithmetic");
        when(provider.embed(any())).thenAnswer(call -> {
            List<String> inputs = call.getArgument(0);
            assertThat(inputs).containsExactly("Algebra", "Reasoning", "Logical Reasoning", "Arithmetic");
            return inputs.stream().map(label -> vector(switch (label) {
                case "Reasoning", "Logical Reasoning" -> 0;
                case "Algebra" -> 1;
                default -> 2;
            })).toList();
        });

        request(SYLLABUS, user, List.of(first, second), "EN", true).andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestionStatus").value("COMPLETE"))
                .andExpect(jsonPath("$.possibleMatches.length()").value(1))
                .andExpect(jsonPath("$.possibleMatches[0].firstTopicKey").value("reasoning"))
                .andExpect(jsonPath("$.possibleMatches[0].secondTopicKey").value("logical reasoning"))
                .andExpect(jsonPath("$.commonTopics").isEmpty())
                .andExpect(jsonPath("$.uniqueTopics.length()").value(4));
        assertThat(jdbc.sql("SELECT requests FROM chat_rates WHERE owner_id = :id").param("id", user.getId())
                .query(Integer.class).single()).isEqualTo(1);
        doAnswer(call -> { throw new IllegalStateException("Synthetic provider failure"); }).when(provider).embed(any());
        request(SYLLABUS, user, List.of(first, second), "EN", true).andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestionStatus").value("UNAVAILABLE"))
                .andExpect(jsonPath("$.uniqueTopics.length()").value(4));
    }

    @Test
    void hidesDraftAndSupersededEvidenceAndRejectsInvalidAndCookieWrites() throws Exception {
        var user = account(Role.USER);
        var admin = account(Role.ADMIN);
        var official = newNotice(false);
        UUID first = newPost(official, "Analyst");
        approved(admin, official, List.of(postFacts("Analyst", "Old syllabus topic")));
        UUID manual = newPost(newNotice(true), "Clerk");
        UUID draft = newPost(newNotice(false), "Draft Analyst");
        request(COMPARE, user, List.of(first, draft), "EN", false).andExpect(status().isNotFound());
        request(COMPARE, user, List.of(first, UUID.randomUUID()), "EN", false).andExpect(status().isNotFound());
        request(COMPARE, user, List.of(first), "EN", false).andExpect(status().isBadRequest());
        request(COMPARE, user, List.of(first, first), "EN", false).andExpect(status().isUnprocessableEntity());

        var body = json.writeValueAsString(Map.of("postIds", List.of(first, manual), "language", "EN"));
        mvc.perform(post(COMPARE).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(COMPARE).cookie(new Cookie(CookieService.ACCESS_COOKIE_NAME, jwt.issueAccessToken(user)))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());

        document(admin, official, 10);
        request(COMPARE, user, List.of(first, manual), "EN", false).andExpect(status().isOk())
                .andExpect(jsonPath("$.exams[0].sourceStatus").value("EVIDENCE_UNAVAILABLE"))
                .andExpect(jsonPath("$.exams[0].facts.syllabus").isEmpty());
        request(PLAN, user, List.of(first), "EN", false).andExpect(status().isOk())
                .andExpect(jsonPath("$.steps.length()").value(1))
                .andExpect(jsonPath("$.steps[0].type").value("CHECK_OFFICIAL_SYLLABUS"));
        verifyNoInteractions(provider);
    }

    @Test
    void rejectsResultsIfSourceChangesDuringExternalMatching() throws Exception {
        var user = account(Role.USER);
        var admin = account(Role.ADMIN);
        var official = newNotice(false);
        UUID first = newPost(official, "Analyst");
        approved(admin, official, List.of(postFacts("Analyst", "Reasoning")));
        UUID second = exam(admin, "Auditor", "Logical Reasoning");
        when(provider.embed(any())).thenAnswer(call -> {
            document(admin, official, 10);
            return List.of(vector(0), vector(0));
        });
        request(SYLLABUS, user, List.of(first, second), "EN", true).andExpect(status().isConflict());
    }

    private UUID exam(UserEntity admin, String title, String syllabus) throws Exception {
        var fixture = newNotice(false);
        UUID post = newPost(fixture, title);
        approved(admin, fixture, List.of(postFacts(title, syllabus)));
        return post;
    }

    private static Map<String, Object> postFacts(String post, String syllabus) {
        return Map.of("name", fact(post, 1, "Post: " + post), "syllabus", fact(syllabus, 12, syllabus));
    }

    private static Map<String, Object> fact(Object value, int page, String quote) {
        return Map.of("value", value, "evidence", Map.of("page", page, "quote", quote));
    }

    private Fixture newNotice(boolean published) {
        UUID organization = UUID.randomUUID();
        UUID notice = UUID.randomUUID();
        organizations.add(organization);
        recruitments.add(notice);
        jdbc.sql("INSERT INTO organizations VALUES (:id, :code, 'Synthetic board', 'https://example.test')")
                .param("id", organization).param("code", organization.toString()).update();
        jdbc.sql("""
                INSERT INTO recruitments(id, organization_id, notice_number, title, official_notice_url, published_at)
                VALUES (:id, :org, 'EXAM-FIXTURE', 'Synthetic exam notice', 'https://example.test/notice',
                        CASE WHEN :published THEN clock_timestamp() ELSE NULL END)
                """).param("id", notice).param("org", organization).param("published", published).update();
        return new Fixture(notice);
    }

    private UUID newPost(Fixture fixture, String title) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO job_posts(id,recruitment_id,code,title,category) VALUES (:id,:notice,:code,:title,'Technical')
                """).param("id", id).param("notice", fixture.notice()).param("code", id.toString()).param("title", title).update();
        return id;
    }

    private Active approved(UserEntity admin, Fixture fixture, List<Map<String, Object>> posts) throws Exception {
        UUID doc = document(admin, fixture, 0);
        UUID review = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO extraction_runs (id, document_id, requested_by, provider, model, state,
                    reviewed_facts, review_snapshot, catalog_fingerprint, reviewed_by, reviewed_at, review_reason)
                VALUES (:id, :doc, :admin, 'fixture', 'fixture', 'APPROVED', CAST(:facts AS jsonb),
                    '{}'::jsonb, 'fixture', :admin, clock_timestamp(), 'Synthetic fixture')
                """).param("id", review).param("doc", doc).param("admin", admin.getId())
                .param("facts", json.writeValueAsString(Map.of("posts", posts))).update();
        jdbc.sql("UPDATE recruitments SET published_at = clock_timestamp() WHERE id = :id")
                .param("id", fixture.notice()).update();
        return new Active(doc, review);
    }

    private UUID document(UserEntity admin, Fixture fixture, int offset) {
        UUID doc = UUID.randomUUID();
        documents.add(doc);
        jdbc.sql("""
                INSERT INTO documents(id,uploader_id,scope,recruitment_id,official_url,file_name,size_bytes,sha256,created_at)
                VALUES (:id,:admin,'OFFICIAL',:notice,:url,'synthetic.pdf',500,:hash,clock_timestamp() + make_interval(secs => :offset))
                """).param("id", doc).param("admin", admin.getId()).param("notice", fixture.notice())
                .param("url", OFFICIAL_PDF_URL).param("hash", doc.toString()).param("offset", offset).update();
        jdbc.sql("INSERT INTO ingestion_jobs(document_id,state,page_count) VALUES (:id,'SUCCEEDED',14)")
                .param("id", doc).update();
        return doc;
    }

    private UserEntity account(Role role) {
        return users.save(UserEntity.create(UUID.randomUUID() + "@example.test", "fixture-hash",
                "Exam Comparison Fixture", role, true, Instant.now()));
    }

    private ResultActions request(String route, UserEntity user, List<UUID> ids, String language, boolean suggestions) throws Exception {
        var body = new HashMap<String, Object>(Map.of("postIds", ids, "language", language));
        if (route.equals(SYLLABUS)) {
            body.put("includeSuggestions", suggestions);
        }
        return mvc.perform(post(route).header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt.issueAccessToken(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private void delete(String table, List<UUID> ids) {
        if (!ids.isEmpty()) {
            jdbc.sql("DELETE FROM " + table + " WHERE id IN (:ids)").param("ids", ids).update();
        }
    }

    private static float[] vector(int index) {
        float[] vector = new float[RagSettings.DIMENSIONS];
        vector[index] = 1;
        return vector;
    }

    private record Fixture(UUID notice) {}
    private record Active(UUID document, UUID review) {}
}
