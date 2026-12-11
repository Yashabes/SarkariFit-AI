package com.sarkarifit.discovery.service;

import com.sarkarifit.discovery.repository.DiscoveryNotices;
import com.sarkarifit.discovery.repository.DiscoveryNotices.TextClaim;
import com.sarkarifit.document.service.PdfDocumentExtractor;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DiscoveryWorker {

    private final DiscoveryNotices notices;
    private final PdfDocumentExtractor pdfs;
    private final DiscoveryIntake intake;

    public DiscoveryWorker(DiscoveryNotices notices, PdfDocumentExtractor pdfs, DiscoveryIntake intake) {
        this.notices = notices;
        this.pdfs = pdfs;
        this.intake = intake;
    }

    @Scheduled(scheduler = "discoveryScheduler", fixedDelayString = "${app.discovery.worker-delay}",
            initialDelayString = "${app.discovery.worker-delay}")
    public void processNext() {
        notices.claimText().ifPresent(this::extract);
        intake.queueStructuredExtraction();
        intake.queueManualSummary();
    }

    private void extract(TextClaim claim) {
        try {
            if (!DiscoveryPdf.sha256(claim.pdf()).equals(claim.sha256())) {
                notices.completeText(claim, null, null, "CHECKSUM_MISMATCH", false);
                return;
            }
            var pages = pdfs.extract(new ByteArrayInputStream(claim.pdf()));
            int readable = (int) pages.stream().filter(page -> !page.ocrRequired()).count();
            notices.completeText(claim, pages.size(), readable, readable < pages.size() ? "OCR_REQUIRED" : null, false);
        } catch (IOException ex) {
            notices.completeText(claim, null, null, "PDF_READ_FAILED", true);
        } catch (RuntimeException ex) {
            notices.completeText(claim, null, null, "PDF_EXTRACTION_FAILED", false);
        }
    }
}
