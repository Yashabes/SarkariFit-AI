package com.sarkarifit.discovery.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.discovery.model.Discovery.Candidate;
import com.sarkarifit.discovery.model.Discovery.Kind;
import com.sarkarifit.discovery.net.DiscoveryFailure;
import com.sarkarifit.discovery.net.OfficialUrls;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class SscNoticeBoardAdapter implements RecruitmentSourceAdapter {

    private static final String HOST = "ssc.gov.in";
    private static final String ATTACHMENTS = "/api/attachment/uploads/masterData/NoticeBoards/";
    private static final URI LISTING = URI.create("https://" + HOST + "/api/general-website/portal/notice-boards"
            + "?page=1&limit=40&contentType=notice-boards&key=createdAt&order=DESC&isAttachment=true&language=english"
            + "&attributes=id,headline,examId,contentType,redirectUrl,startDate,endDate,language,createdAt");
    private static final Pattern AMENDMENT = Pattern.compile("(?i)\\b(corrigendum|addendum|amendment)\\b");
    private static final Pattern RECRUITMENT = Pattern.compile(
            "(?i)\\b(?:notice of .*examination|recruitment (?:notice|notification)|notice for .*recruitment|notification for .*recruitment)\\b");
    private static final Pattern OTHER_UPDATE = Pattern.compile(
            "(?i)\\b(?:answer keys?|reschedul\\w*|result|admit card|exam city|re-exam|tentative vacancy|final vacancy)\\b");

    private final ObjectMapper mapper;

    public SscNoticeBoardAdapter(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override public String code() { return "SSC"; }
    @Override public URI listing() { return LISTING; }
    @Override public String listingMediaType() { return "application/json"; }

    @Override
    public boolean permits(URI uri, Resource resource) {
        if (!HOST.equalsIgnoreCase(uri.getHost())) {
            return false;
        }
        String path = uri.getPath();
        return switch (resource) {
            case ROBOTS -> "/robots.txt".equals(path) && uri.getRawQuery() == null;
            case LISTING -> LISTING.getPath().equals(path) && LISTING.getRawQuery().equals(uri.getRawQuery());
            case PDF -> uri.getRawQuery() == null && path.startsWith(ATTACHMENTS)
                    && !path.substring(ATTACHMENTS.length()).contains("/")
                    && path.toLowerCase(Locale.ROOT).endsWith(".pdf");
        };
    }

    @Override
    public List<Candidate> discover(byte[] json, URI listing) {
        try {
            var root = mapper.readTree(json);
            if (root == null || !root.path("statusCode").asText().equals("200") || !root.path("data").isArray()) {
                throw new DiscoveryFailure("LISTING_UNRECOGNIZED");
            }
            var found = new LinkedHashMap<URI, Candidate>();
            for (JsonNode row : root.path("data")) {
                String title = row.path("headline").asText().replaceAll("\\p{Cntrl}", " ").strip();
                boolean amendment = AMENDMENT.matcher(title).find();
                if ((!amendment && (!RECRUITMENT.matcher(title).find() || OTHER_UPDATE.matcher(title).find()))
                        || title.length() > 250 || !row.path("attachments").isArray()) {
                    continue;
                }
                for (JsonNode attachment : row.path("attachments")) {
                    if (!"application/pdf".equals(attachment.path("type").asText())) {
                        continue;
                    }
                    String path = attachment.path("path").asText().replace('\\', '/');
                    if (!path.startsWith("uploads/masterData/NoticeBoards/")) {
                        continue;
                    }
                    try {
                        var uri = new URI("https", HOST, "/api/attachment/" + path, null);
                        URI allowed = OfficialUrls.require(uri, this, Resource.PDF);
                        found.putIfAbsent(allowed, new Candidate(allowed, null, title, null,
                                amendment ? Kind.AMENDMENT : Kind.NOTICE));
                    } catch (URISyntaxException | DiscoveryFailure ignored) {
                        // A malformed attachment must not prevent other official attachments being read.
                    }
                    if (found.size() >= 100) {
                        return List.copyOf(found.values());
                    }
                }
            }
            return List.copyOf(found.values());
        } catch (IOException ex) {
            throw new DiscoveryFailure("LISTING_INVALID");
        }
    }

}
