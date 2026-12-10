package com.sarkarifit.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.auth.security.JwtService;
import com.sarkarifit.document.dto.DocumentPage;
import com.sarkarifit.document.repository.DocumentRepository;
import com.sarkarifit.document.service.DocumentWorker;
import com.sarkarifit.support.AbstractPostgresIntegrationTest;
import com.sarkarifit.user.entity.Role;
import com.sarkarifit.user.entity.UserEntity;
import com.sarkarifit.user.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;

@AutoConfigureMockMvc
class DocumentIngestionIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final String PRIVATE = "/api/v1/documents";
    private static final String ADMIN = "/api/v1/admin/documents";

    @TempDir
    static Path storage;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TestRestTemplate http;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private UserRepository users;
    @Autowired
    private JwtService jwt;
    @Autowired
    private DocumentWorker worker;
    @Autowired
    private DocumentRepository documents;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private TransactionTemplate transactions;

    @AfterEach
    void removeFixtureDocuments() {
        jdbc.sql("""
                DELETE FROM documents WHERE uploader_id IN (SELECT id FROM users WHERE full_name = 'Document Fixture')
                """).update();
    }

    @DynamicPropertySource
    static void limits(DynamicPropertyRegistry properties) {
        properties.add("app.storage.local-root", () -> storage.toString());
        properties.add("app.documents.poll-delay", () -> 600_000);
        properties.add("app.documents.max-pages", () -> 3);
        properties.add("app.documents.max-file-size", () -> "64KB");
        properties.add("spring.servlet.multipart.max-file-size", () -> "64KB");
        properties.add("spring.servlet.multipart.max-request-size", () -> "72KB");
    }

    @Test
    void extractsNumberedPagesAndKeepsPrivateFilesOwnerOnly() throws Exception {
        String owner = bearer(Role.USER);
        String another = bearer(Role.USER);
        String admin = bearer(Role.ADMIN);
        byte[] pdf = pdf(false, "Page one text", "Page two text");
        UUID id = upload(owner, pdf);
        assertThat(storage.resolve(id + ".pdf")).hasBinaryContent(pdf);
        mvc.perform(get(PRIVATE + "/" + id + "/status").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("PENDING"));
        mvc.perform(get(PRIVATE + "/" + id)).andExpect(status().isUnauthorized());
        mvc.perform(get(PRIVATE + "/" + id).header(HttpHeaders.AUTHORIZATION, another))
                .andExpect(status().isNotFound());
        mvc.perform(get(PRIVATE + "/" + id + "/status").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isNotFound());
        mvc.perform(get(ADMIN + "/" + id).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isNotFound());

        worker.processNext();

        expectState(id, owner, "SUCCEEDED", null);
        mvc.perform(get(PRIVATE + "/" + id + "/status").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.pageCount").value(2));
        mvc.perform(get(PRIVATE + "/" + id + "/pages/2").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pageNumber").value(2))
                .andExpect(jsonPath("$.text").value("Page two text"));
        mvc.perform(get(PRIVATE + "/" + id + "/pages/2").header(HttpHeaders.AUTHORIZATION, another))
                .andExpect(status().isNotFound());
        long filesBefore = fileCount();
        mvc.perform(multipart(PRIVATE).file(file("same.pdf", pdf)).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isConflict());
        assertThat(fileCount()).isEqualTo(filesBefore);
    }

    @Test
    void storesOfficialProvenanceAndSeparatesAdminAccess() throws Exception {
        String admin = bearer(Role.ADMIN);
        String user = bearer(Role.USER);
        UUID organization = UUID.randomUUID();
        UUID recruitment = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO organizations (id, code, name, website_url)
                VALUES (:id, :code, 'Document Fixture', 'https://example.test')
                """).param("id", organization).param("code", organization.toString()).update();
        jdbc.sql("""
                INSERT INTO recruitments (id, organization_id, notice_number, title, official_notice_url)
                VALUES (:id, :org, 'TEST-01', 'Document Fixture', 'https://example.test/notice')
                """).param("id", recruitment).param("org", organization).update();
        byte[] pdf = pdf(false, "Test recruitment fixture");

        mvc.perform(multipart(ADMIN).file(file("official.pdf", pdf)).header(HttpHeaders.AUTHORIZATION, user))
                .andExpect(status().isForbidden());
        mvc.perform(multipart(ADMIN).file(file("official.pdf", pdf)).header(HttpHeaders.AUTHORIZATION, admin)
                        .param("recruitmentId", recruitment.toString()).param("officialUrl", "file:///etc/passwd"))
                .andExpect(status().isUnprocessableEntity());
        var result = mvc.perform(multipart(ADMIN).file(file("official.pdf", pdf))
                        .header(HttpHeaders.AUTHORIZATION, admin)
                        .param("recruitmentId", recruitment.toString())
                        .param("officialUrl", "https://example.test/official.pdf").param("publicationDate", "2026-12-01"))
                .andExpect(status().isAccepted()).andReturn();
        UUID id = acceptedId(result.getResponse().getContentAsString());
        worker.processNext();

        mvc.perform(get(ADMIN + "/" + id).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.scope").value("OFFICIAL"))
                .andExpect(jsonPath("$.officialUrl").value("https://example.test/official.pdf"))
                .andExpect(jsonPath("$.publicationDate").value("2026-12-01"))
                .andExpect(jsonPath("$.recruitmentId").value(recruitment.toString()));
        mvc.perform(get(ADMIN + "/" + id + "/pages/1").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.text").value("Test recruitment fixture"));
        mvc.perform(get(ADMIN + "/" + id).header(HttpHeaders.AUTHORIZATION, user)).andExpect(status().isForbidden());
        mvc.perform(get(PRIVATE + "/" + id).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/admin/recruitments/" + recruitment).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isConflict());
    }

    @Test
    void distinguishesImageOnlyMixedInvalidEncryptedAndOverLimitPdfs() throws Exception {
        String owner = bearer(Role.USER);
        UUID mixed = upload(owner, pdf(false, "Readable page", null, "Last page"));
        worker.processNext();
        expectState(mixed, owner, "NEEDS_REVIEW", "OCR_REQUIRED");
        mvc.perform(get(PRIVATE + "/" + mixed + "/pages/2").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ocrRequired").value(true))
                .andExpect(jsonPath("$.text").value(""));
        mvc.perform(get(PRIVATE + "/" + mixed + "/pages/3").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.text").value("Last page"));
        UUID scan = upload(owner, pdf(false, (String) null));
        worker.processNext();
        expectState(scan, owner, "NEEDS_REVIEW", "OCR_REQUIRED");

        UUID invalid = upload(owner, "%PDF-1.7\nBroken data".getBytes(StandardCharsets.US_ASCII));
        worker.processNext();
        expectState(invalid, owner, "FAILED", "INVALID_PDF");
        UUID encrypted = upload(owner, pdf(true, "Encrypted"));
        worker.processNext();
        expectState(encrypted, owner, "FAILED", "ENCRYPTED_PDF");
        UUID many = upload(owner, pdf(false, "One", "Two", "Three", "Four"));
        worker.processNext();
        expectState(many, owner, "FAILED", "PAGE_LIMIT_EXCEEDED");
    }

    @Test
    void validatesUploadBoundaryAndRealServletSizeLimit() throws Exception {
        String owner = bearer(Role.USER);
        byte[] pdf = pdf(false, "Input validation");
        mvc.perform(multipart(PRIVATE).file(file("../unsafe.pdf", pdf)).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(multipart(PRIVATE).file(new MockMultipartFile("file", "wrong.pdf", "text/plain", pdf))
                        .header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isUnprocessableEntity());
        mvc.perform(multipart(PRIVATE).file(file("wrong.pdf", new byte[] {1, 2, 3}))
                        .header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isUnprocessableEntity());
        mvc.perform(multipart(PRIVATE).file(file("safe.pdf", pdf))
                        .cookie(new Cookie("sf_access_token", owner.substring("Bearer ".length()))))
                .andExpect(status().isForbidden());

        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, owner);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        HttpHeaders partHeaders = new HttpHeaders();
        partHeaders.setContentType(MediaType.APPLICATION_PDF);
        var parts = new LinkedMultiValueMap<String, Object>();
        parts.add("file", new HttpEntity<>(new ByteArrayResource(new byte[66 * 1024]) {
            @Override
            public String getFilename() {
                return "oversize.pdf";
            }
        }, partHeaders));
        var oversized = http.postForEntity(PRIVATE, new HttpEntity<>(parts, headers), String.class);
        assertThat(oversized.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(json.readTree(oversized.getBody()).path("errorCode").asText()).isEqualTo("PAYLOAD_TOO_LARGE");
    }

    @Test
    void recoversExpiredClaimsAndIgnoresStaleCompletion() throws Exception {
        String owner = bearer(Role.USER);
        UUID id = upload(owner, pdf(false, "Current worker text"));
        var stale = documents.claim().orElseThrow();
        assertThat(stale.documentId()).isEqualTo(id);
        assertThat(documents.claim()).isEmpty();
        jdbc.sql("UPDATE ingestion_jobs SET lease_until = CURRENT_TIMESTAMP - interval '1 second' WHERE document_id = :id")
                .param("id", id).update();

        worker.processNext();
        documents.complete(stale, List.of(new DocumentPage(1, "Stale text", false)));

        expectState(id, owner, "SUCCEEDED", null);
        mvc.perform(get(PRIVATE + "/" + id + "/status").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.attempts").value(2));
        mvc.perform(get(PRIVATE + "/" + id + "/pages/1").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.text").value("Current worker text"));
    }

    @Test
    void appliesAccountUploadQuotaAndRateLimit() throws Exception {
        UserEntity account = account(Role.USER);
        String owner = "Bearer " + jwt.issueAccessToken(account);
        UUID id = upload(owner, pdf(false, "Rate fixture"));
        worker.processNext();
        assertThat(id).isNotNull();
        var rateRequest = multipart(PRIVATE).file(file("rate.pdf", pdf(false, "Rate check")))
                .header(HttpHeaders.AUTHORIZATION, owner);
        transactions.executeWithoutResult(transaction -> {
            jdbc.sql("""
                    UPDATE document_upload_rates
                    SET uploads = 10, minute_bucket = floor(extract(epoch FROM CURRENT_TIMESTAMP) / 60)::bigint
                    WHERE uploader_id = :id
                    """).param("id", account.getId()).update();
            try {
                mvc.perform(rateRequest).andExpect(status().isTooManyRequests());
            } catch (Exception ex) {
                throw new AssertionError(ex);
            }
        });
        jdbc.sql("DELETE FROM document_upload_rates WHERE uploader_id = :id").param("id", account.getId()).update();
        jdbc.sql("""
                INSERT INTO documents (id, uploader_id, scope, file_name, size_bytes, sha256)
                SELECT gen_random_uuid(), :id, 'PRIVATE', 'fixture.pdf', 1, lpad(i::text, 64, '0')
                FROM generate_series(1, 49) AS n(i)
                """).param("id", account.getId()).update();
        mvc.perform(multipart(PRIVATE).file(file("quota.pdf", pdf(false, "Quota check")))
                        .header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isConflict());
    }

    private void expectState(UUID id, String owner, String state, String errorCode) throws Exception {
        var request = mvc.perform(get(PRIVATE + "/" + id + "/status").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value(state));
        if (errorCode != null) {
            request.andExpect(jsonPath("$.errorCode").value(errorCode));
        }
    }

    private UUID upload(String owner, byte[] content) throws Exception {
        var result = mvc.perform(multipart(PRIVATE).file(file("fixture.pdf", content))
                        .header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isAccepted()).andExpect(header().exists(HttpHeaders.LOCATION)).andReturn();
        return acceptedId(result.getResponse().getContentAsString());
    }

    private UUID acceptedId(String body) throws IOException {
        return UUID.fromString(json.readTree(body).required("documentId").asText());
    }

    private String bearer(Role role) {
        return "Bearer " + jwt.issueAccessToken(account(role));
    }

    private UserEntity account(Role role) {
        return users.save(UserEntity.create(UUID.randomUUID() + "@example.test",
                "unused-test-hash", "Document Fixture", role, true, Instant.now()));
    }

    private long fileCount() throws IOException {
        try (var files = Files.list(storage)) {
            return files.count();
        }
    }

    private static MockMultipartFile file(String name, byte[] content) {
        return new MockMultipartFile("file", name, MediaType.APPLICATION_PDF_VALUE, content);
    }

    private static byte[] pdf(boolean encrypted, String... pages) throws IOException {
        try (var document = new PDDocument(); var buffer = new ByteArrayOutputStream()) {
            for (String text : pages) {
                PDPage page = new PDPage();
                document.addPage(page);
                try (var content = new PDPageContentStream(document, page)) {
                    if (text == null) {
                        BufferedImage image = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
                        content.drawImage(LosslessFactory.createFromImage(document, image), 50, 700, 100, 100);
                    } else {
                        content.beginText();
                        content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                        content.newLineAtOffset(50, 700);
                        content.showText(text);
                        content.endText();
                    }
                }
            }
            if (encrypted) {
                document.protect(new StandardProtectionPolicy("fixture-owner", "fixture-reader", new AccessPermission()));
            }
            document.save(buffer);
            return buffer.toByteArray();
        }
    }
}
