package com.sarkarifit.discovery.service;

import com.sarkarifit.ai.summary.service.SummaryService;
import com.sarkarifit.ai.summary.model.Summary;
import com.sarkarifit.ai.provider.ExtractionProvider;
import com.sarkarifit.ai.repository.ExtractionRepository;
import com.sarkarifit.ai.service.ExtractionService;
import com.sarkarifit.common.exception.BusinessValidationException;
import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.common.exception.SarkariFitException;
import com.sarkarifit.discovery.model.Discovery.*;
import com.sarkarifit.discovery.repository.DiscoveryNotices;
import com.sarkarifit.discovery.repository.DiscoveryNotices.ExtractionIntake;
import com.sarkarifit.document.service.DocumentService;
import com.sarkarifit.recruitment.dto.RecruitmentData;
import com.sarkarifit.recruitment.service.RecruitmentCatalog;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class DiscoveryIntake {

    private final DiscoveryNotices notices;
    private final SummaryService summaries;
    private final RecruitmentCatalog catalog;
    private final DocumentService documents;
    private final ExtractionRepository runs;
    private final ExtractionService extraction;
    private final ObjectProvider<ExtractionProvider> providers;
    private final TransactionTemplate extractionTransaction;

    public DiscoveryIntake(DiscoveryNotices notices, RecruitmentCatalog catalog, DocumentService documents,
            ExtractionRepository runs, ExtractionService extraction, ObjectProvider<ExtractionProvider> providers,
            PlatformTransactionManager manager, SummaryService summaries) {
        this.notices = notices;
        this.summaries = summaries;
        this.catalog = catalog;
        this.documents = documents;
        this.runs = runs;
        this.extraction = extraction;
        this.providers = providers;
        extractionTransaction = new TransactionTemplate(manager);
        extractionTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(rollbackFor = IOException.class)
    public Notice importDraft(UUID id, UUID reviewer, ImportRequest request) throws IOException {
        var intake = notices.lock(id);
        Notice notice = intake.notice();
        if (notice.state() == NoticeState.IMPORTED) {
            return notice;
        }
        if (notice.state() != NoticeState.NEEDS_REVIEW || notice.kind() != Kind.NOTICE) {
            throw new ConflictException("Only a reviewed new notice can be imported as a draft.");
        }
        String number = request.noticeNumber() == null ? notice.officialIdentifier() : request.noticeNumber().strip();
        String title = request.title() == null ? notice.title() : request.title().strip();
        if (number == null || number.isBlank() || title.isBlank() || hasControl(number) || hasControl(title)) {
            throw new BusinessValidationException("Provide a verified notice number and title.");
        }
        var draft = catalog.createRecruitment(new RecruitmentData.Request(request.organizationId(), null,
                number, title, notice.canonicalUrl(), notice.noticeDate()));
        return attachDocument(intake, reviewer, draft.id());
    }

    public Notice attachDocument(DiscoveryNotices.Intake intake, UUID reviewer, UUID recruitment) throws IOException {
        Notice notice = intake.notice();
        var uploaded = documents.uploadOfficial(reviewer, new StagedPdf(intake.pdf()), recruitment,
                notice.canonicalUrl(), notice.noticeDate());
        notices.imported(notice.id(), reviewer, recruitment, uploaded.documentId());
        return notices.get(notice.id());
    }

    @Transactional
    public Notice dismiss(UUID id, UUID reviewer) {
        var notice = notices.lock(id).notice();
        if (notice.state() == NoticeState.DISMISSED) {
            return notice;
        }
        if (notice.state() != NoticeState.NEEDS_REVIEW && notice.state() != NoticeState.FAILED) {
            throw new ConflictException("Only items awaiting review or with failed PDF processing can be dismissed.");
        }
        notices.dismiss(id, reviewer);
        return notices.get(id);
    }

    @Transactional
    public void queueStructuredExtraction() {
        notices.lockExtraction().ifPresent(this::queue);
    }

    @Transactional
    public void queueManualSummary() {
        notices.lockSummary().ifPresent(input -> {
            try {
                var view = extractionTransaction.execute(tx -> summaries.request(input.document(), input.reviewer(), true,
                        new Summary.Request(Summary.Mode.QUICK, Summary.Language.EN, null, null, false)));
                notices.summary(input.id(), view.id(), null, false);
            } catch (SarkariFitException ex) {
                boolean retry = ex.getStatus() == HttpStatus.TOO_MANY_REQUESTS || ex.getStatus() == HttpStatus.SERVICE_UNAVAILABLE;
                notices.summary(input.id(), null, retry ? "SUMMARY_PROVIDER_WAIT" : "SUMMARY_REVIEW_REQUIRED", retry);
            }
        });
    }

    private void queue(ExtractionIntake intake) {
        UUID id = intake.id();
        if (intake.document() == null || !intake.admin() || !intake.draft()) {
            notices.extraction(id, "MANUAL_REVIEW", null, null, "IMPORT_CONTEXT_CHANGED");
            return;
        }
        if (!"SUCCEEDED".equals(intake.textState())) {
            boolean running = "PENDING".equals(intake.textState()) || "PROCESSING".equals(intake.textState());
            notices.extraction(id, running ? "WAITING_FOR_TEXT" : "MANUAL_REVIEW", null, running ? 30 : null,
                    running ? null : "TEXT_REVIEW_REQUIRED");
            return;
        }
        UUID existing = runs.latestRun(intake.document()).orElse(null);
        if (existing != null) {
            notices.extraction(id, "QUEUED", existing, null, null);
            return;
        }
        if (providers.getIfAvailable() == null) {
            notices.extraction(id, "WAITING_FOR_PROVIDER", null, 180, null);
            return;
        }
        try {
            UUID run = extractionTransaction.execute(tx -> extraction.request(intake.document(), intake.reviewer()));
            notices.extraction(id, "QUEUED", run, null, null);
        } catch (SarkariFitException ex) {
            if (ex.getStatus() == HttpStatus.TOO_MANY_REQUESTS || ex.getStatus() == HttpStatus.SERVICE_UNAVAILABLE) {
                notices.extraction(id, "WAITING_FOR_PROVIDER", null, 180, null);
            } else {
                UUID concurrent = runs.latestRun(intake.document()).orElse(null);
                notices.extraction(id, concurrent == null ? "MANUAL_REVIEW" : "QUEUED", concurrent, null,
                        concurrent == null ? "EXTRACTION_REVIEW_REQUIRED" : null);
            }
        }
    }

    private static boolean hasControl(String value) {
        return value.codePoints().anyMatch(Character::isISOControl);
    }

    private record StagedPdf(byte[] bytes) implements MultipartFile {
        @Override public String getName() { return "file"; }
        @Override public String getOriginalFilename() { return "discovered-notice.pdf"; }
        @Override public String getContentType() { return "application/pdf"; }
        @Override public boolean isEmpty() { return bytes.length == 0; }
        @Override public long getSize() { return bytes.length; }
        @Override public byte[] getBytes() { return bytes.clone(); }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        @Override public void transferTo(File destination) throws IOException { Files.write(destination.toPath(), bytes); }
    }
}
