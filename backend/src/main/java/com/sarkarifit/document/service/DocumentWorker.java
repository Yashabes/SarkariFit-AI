package com.sarkarifit.document.service;

import com.sarkarifit.document.repository.DocumentRepository;
import com.sarkarifit.document.repository.DocumentRepository.Claim;
import com.sarkarifit.storage.StorageService;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DocumentWorker {

    private static final Logger log = LoggerFactory.getLogger(DocumentWorker.class);

    private final DocumentRepository documents;
    private final StorageService storage;
    private final PdfDocumentExtractor extractor;

    public DocumentWorker(DocumentRepository documents, StorageService storage, PdfDocumentExtractor extractor) {
        this.documents = documents;
        this.storage = storage;
        this.extractor = extractor;
    }

    @Scheduled(fixedDelayString = "${app.documents.poll-delay}", initialDelayString = "${app.documents.poll-delay}")
    public void processNext() {
        documents.claim().ifPresent(this::process);
    }

    private void process(Claim claim) {
        try (var pdf = storage.open(claim.documentId())) {
            documents.complete(claim, extractor.extract(pdf));
        } catch (PdfDocumentExtractor.RejectedPdf ex) {
            documents.fail(claim, ex.getMessage(), false);
        } catch (IOException ex) {
            log.warn("Storage could not be read for document id={} attempt={}", claim.documentId(), claim.attempts());
            documents.fail(claim, "STORAGE_UNAVAILABLE", true);
        } catch (RuntimeException ex) {
            log.warn("Extraction could not complete for document id={} attempt={} type={}",
                    claim.documentId(), claim.attempts(), ex.getClass().getSimpleName());
            documents.fail(claim, "PROCESSING_ERROR", true);
        }
    }
}
