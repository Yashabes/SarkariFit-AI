package com.sarkarifit.document.service;

import com.sarkarifit.common.exception.ApiErrorCode;
import com.sarkarifit.common.exception.BusinessValidationException;
import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.document.DocumentSettings;
import com.sarkarifit.document.dto.DocumentAccepted;
import com.sarkarifit.document.dto.DocumentPage;
import com.sarkarifit.document.dto.DocumentStatus;
import com.sarkarifit.document.dto.DocumentView;
import com.sarkarifit.document.repository.DocumentRepository;
import com.sarkarifit.storage.StorageService;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);
    private static final byte[] PDF_SIGNATURE = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final DocumentRepository documents;
    private final StorageService storage;
    private final DocumentSettings settings;
    private final TransactionTemplate transactions;

    public DocumentService(DocumentRepository documents, StorageService storage, DocumentSettings settings,
            TransactionTemplate transactions) {
        this.documents = documents;
        this.storage = storage;
        this.settings = settings;
        this.transactions = transactions;
    }

    public DocumentAccepted uploadPrivate(UUID owner, MultipartFile file) throws IOException {
        return upload(owner, file, null, null, null, "/api/v1/documents/");
    }

    public DocumentAccepted uploadOfficial(UUID uploader, MultipartFile file, UUID recruitment, String url,
            LocalDate publicationDate) throws IOException {
        return upload(uploader, file, recruitment, officialUrl(url), publicationDate, "/api/v1/admin/documents/");
    }

    private DocumentAccepted upload(UUID uploader, MultipartFile file, UUID recruitment, String url,
            LocalDate publicationDate, String base) throws IOException {
        if (!documents.consumeUpload(uploader, settings.uploadsPerMinute())) {
            throw new DocumentUploadRejected(HttpStatus.TOO_MANY_REQUESTS, ApiErrorCode.RATE_LIMIT_EXCEEDED,
                    "Too many document uploads. Try again in the next minute.");
        }
        String name = validateFile(file);
        UUID id = UUID.randomUUID();
        MessageDigest hash = sha256();
        try (var source = new BufferedInputStream(file.getInputStream())) {
            source.mark(PDF_SIGNATURE.length);
            if (!Arrays.equals(PDF_SIGNATURE, source.readNBytes(PDF_SIGNATURE.length))) {
                throw new BusinessValidationException("The file does not have a PDF signature.");
            }
            source.reset();
            transactions.executeWithoutResult(transaction -> {
                if (!documents.lockUploader(uploader)) {
                    throw new ResourceNotFoundException("Uploader was not found.");
                }
                if (documents.uploadCount(uploader) >= settings.maxPerAccount()) {
                    throw new ConflictException("This account has reached its document quota.");
                }
                if (recruitment != null && !documents.lockRecruitment(recruitment)) {
                    throw new ResourceNotFoundException("Recruitment was not found.");
                }
                if (recruitment != null && documents.hasPendingAmendment(recruitment)) {
                    throw new ConflictException("The linked amendment already has a review document.");
                }
                try {
                    storage.store(id, new DigestInputStream(source, hash));
                } catch (IOException ex) {
                    throw new java.io.UncheckedIOException(ex);
                }
                deleteAfterRollback(id);
                if (!documents.insert(id, uploader, recruitment, url, publicationDate, name, file.getSize(),
                        HexFormat.of().formatHex(hash.digest()))) {
                    throw new ConflictException("This PDF has already been uploaded in this scope.");
                }
                documents.enqueue(id);
            });
        }
        return new DocumentAccepted(id, base + id + "/status");
    }

    public DocumentView details(UUID id, UUID owner) {
        return documents.details(id, owner).orElseThrow(DocumentService::missing);
    }

    public DocumentStatus status(UUID id, UUID owner) {
        return documents.status(id, owner).orElseThrow(DocumentService::missing);
    }

    public DocumentPage page(UUID id, UUID owner, int number) {
        return documents.page(id, owner, number)
                .orElseThrow(() -> new ResourceNotFoundException("Document page was not found."));
    }

    private String validateFile(MultipartFile file) {
        if (file.getSize() > settings.maxFileSize().toBytes()) {
            throw new DocumentUploadRejected(HttpStatus.PAYLOAD_TOO_LARGE, ApiErrorCode.PAYLOAD_TOO_LARGE,
                    "The PDF exceeds the upload size limit.");
        }
        String name = file.getOriginalFilename();
        if (name == null || name.length() > 180 || !name.toLowerCase(Locale.ROOT).endsWith(".pdf")
                || name.startsWith(".") || name.contains("/") || name.contains("\\")
                || name.codePoints().anyMatch(Character::isISOControl)) {
            throw new BusinessValidationException("Provide a PDF filename without directory segments or control characters.");
        }
        String contentType = file.getContentType();
        try {
            if (file.isEmpty() || contentType == null
                    || !MediaType.APPLICATION_PDF.equalsTypeAndSubtype(MediaType.parseMediaType(contentType))) {
                throw new BusinessValidationException("Provide a nonempty application/pdf file.");
            }
        } catch (org.springframework.http.InvalidMediaTypeException ex) {
            throw new BusinessValidationException("Provide a valid application/pdf content type.");
        }
        return name;
    }

    private static String officialUrl(String value) {
        try {
            URI uri = URI.create(value.strip());
            if (value.length() <= 2048 && uri.getHost() != null && uri.getUserInfo() == null
                    && ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))) {
                return uri.toString();
            }
        } catch (IllegalArgumentException ex) {
            // Return the same error for malformed or unsupported URLs.
        }
        throw new BusinessValidationException("Provide an absolute HTTP or HTTPS official URL without credentials.");
    }

    private void deleteAfterRollback(UUID id) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    try {
                        storage.delete(id);
                    } catch (IOException ex) {
                        log.warn("Could not remove rolled-back document blob id={}", id);
                    }
                }
            }
        });
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("Document was not found.");
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable.", ex);
        }
    }
}
