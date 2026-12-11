package com.sarkarifit.discovery.service;

import com.sarkarifit.common.exception.BusinessValidationException;
import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.discovery.DiscoverySettings;
import com.sarkarifit.discovery.model.Discovery.*;
import com.sarkarifit.discovery.net.DiscoveryFailure;
import com.sarkarifit.discovery.repository.DiscoveryNotices;
import com.sarkarifit.document.DocumentSettings;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ManualDiscoveryIntake {

    private static final Set<String> UP_POLICE_HOSTS = Set.of("uppbpb.gov.in", "www.uppbpb.gov.in");
    private static final Set<String> RRB_HOSTS = Set.of("rrbcdg.gov.in", "rrbmumbai.gov.in", "rrbkolkata.gov.in",
            "rrbchennai.gov.in", "rrbajmer.gov.in", "rrbranchi.gov.in", "rrbahmedabad.gov.in", "rrbbhopal.gov.in",
            "rrbbnc.gov.in", "rrbbbs.gov.in", "rrbbilaspur.gov.in", "rrbgkp.gov.in", "rrbguwahati.gov.in",
            "rrbpatna.gov.in", "rrbpry.gov.in", "rrbsecunderabad.gov.in");
    private static final String NOTICE_PATH = "/FilesUploaded/Notice/";

    private final DiscoveryNotices notices;
    private final int maxBytes;

    public ManualDiscoveryIntake(DiscoveryNotices notices, DiscoverySettings discovery, DocumentSettings documents) {
        this.notices = notices;
        this.maxBytes = (int) Math.min(discovery.maxPdfBytes(), documents.maxFileSize().toBytes());
    }

    public Notice submit(String organization, UUID admin, MultipartFile file, String url, String number, String title, Kind kind, LocalDate date, String remarks)
            throws IOException {
        boolean railway = "rrb".equals(organization);
        if (!railway && !"up-police".equals(organization)) {
            throw new BusinessValidationException("Unsupported recruitment organization.");
        }
        URI official = provenance(url, railway);
        String source = railway ? (official.getHost().replaceFirst("^www[.]", "").equals("rrbcdg.gov.in")
                ? "RRB_CHANDIGARH" : "RRB_REGIONAL") : "UP_POLICE";
        number = number == null || number.isBlank() ? null : number.strip();
        if (remarks != null && (remarks.length() > 1000 || remarks.codePoints().anyMatch(Character::isISOControl))) {
            throw new BusinessValidationException("Provide single-line remarks of at most 1000 characters.");
        }
        if ((number != null && number.length() > 100) || title.isBlank() || title.length() > 250
                || (number + title).codePoints().anyMatch(Character::isISOControl)) {
            throw new BusinessValidationException("Provide a verified notice number and title.");
        }
        if (!"application/pdf".equalsIgnoreCase(file.getContentType()) || file.isEmpty() || file.getSize() > maxBytes) {
            throw new BusinessValidationException("Provide an application/pdf file within the discovery download limit.");
        }
        byte[] content;
        try (var input = file.getInputStream()) {
            content = input.readNBytes(maxBytes + 1);
        }
        if (content.length > maxBytes || !DiscoveryPdf.hasSignature(content)) {
            throw new BusinessValidationException("The upload must be a PDF within the discovery download limit.");
        }
        try {
            var candidate = new Candidate(official, number, title.strip(), date, kind);
            return notices.stageManual(source, admin, remarks, candidate, DiscoveryPdf.sha256(content), content);
        } catch (DiscoveryFailure ex) {
            throw new ConflictException("The review inbox has reached its staged PDF capacity.");
        }
    }

    private static URI provenance(String input, boolean railway) {
        try {
            var url = URI.create(input.strip());
            String path = url.getPath();
            String host = url.getHost() == null ? "" : url.getHost().toLowerCase(Locale.ROOT);
            boolean allowedHost = railway ? RRB_HOSTS.contains(host.replaceFirst("^www[.]", "")) : UP_POLICE_HOSTS.contains(host);
            if (url.toASCIIString().length() <= 2048 && "https".equalsIgnoreCase(url.getScheme()) && allowedHost
                     && url.getRawUserInfo() == null
                    && (url.getPort() == -1 || url.getPort() == 443) && url.getRawQuery() == null && url.getFragment() == null
                    && path != null && url.normalize().equals(url) && !path.contains("//")
                    && (railway || (path.startsWith(NOTICE_PATH) && !path.substring(NOTICE_PATH.length()).contains("/")))
                    && !path.contains("\\") && path.codePoints().noneMatch(Character::isISOControl)
                    && !url.getRawPath().toLowerCase(Locale.ROOT).matches(".*%(?:2f|5c|2e|25).*")
                    && path.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
                return URI.create("https://" + host + url.getRawPath());
            }
        } catch (IllegalArgumentException ignored) {
            // The submitted link is provenance only and is never fetched.
        }
        throw new BusinessValidationException("Provide a verified official board PDF URL.");
    }
}
