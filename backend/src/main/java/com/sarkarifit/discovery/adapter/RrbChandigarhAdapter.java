package com.sarkarifit.discovery.adapter;

import com.sarkarifit.discovery.model.Discovery.Candidate;
import com.sarkarifit.discovery.model.Discovery.Kind;
import com.sarkarifit.discovery.net.DiscoveryFailure;
import com.sarkarifit.discovery.net.OfficialUrls;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

@Component
public class RrbChandigarhAdapter implements RecruitmentSourceAdapter {

    private static final URI LISTING = URI.create("https://www.rrbcdg.gov.in/");
    private static final Pattern IDENTIFIER = Pattern.compile(
            "(?i)(?:\\bCEN[\u0020–-]*(?:no\\.?\\s*)?|\\bnotification\\s+no\\.?\\s*|\\bnotice\\s+no\\.?\\s*)(\\d{1,2})\\s*/\\s*(20\\d{2})");
    private static final Pattern DATE = Pattern.compile("\\b(\\d{2}-\\d{2}-20\\d{2})\\b");
    private static final Pattern AMENDMENT = Pattern.compile("(?iu)\\b(?:corrigendum|addendum|amendment)\\b|शुद्धिपत्र|संशोधन");
    private static final Pattern NOTICE = Pattern.compile("(?i)centralis[ez]ed employment (?:notice|notification)|detailed\\s+CEN");
    private static final Pattern NON_NOTICE = Pattern.compile("(?i)indicative|advance notice|frequently asked|\\bFAQ\\b");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd-MM-uuuu")
            .withResolverStyle(java.time.format.ResolverStyle.STRICT);

    @Override
    public String code() {
        return "RRB_CHANDIGARH";
    }

    @Override
    public URI listing() {
        return LISTING;
    }

    @Override
    public boolean permits(URI uri, Resource resource) {
        if (!"www.rrbcdg.gov.in".equalsIgnoreCase(uri.getHost()) && !"rrbcdg.gov.in".equalsIgnoreCase(uri.getHost())) {
            return false;
        }
        if (uri.getRawQuery() != null) {
            return false;
        }
        String path = uri.getPath();
        return switch (resource) {
            case ROBOTS -> path.equals("/robots.txt");
            case LISTING -> List.of("/", "/index.php", "/employment-notices.php").contains(path);
            case PDF -> path.startsWith("/uploads/") && path.toLowerCase(Locale.ROOT).endsWith(".pdf");
        };
    }

    @Override
    public List<Candidate> discover(byte[] html, URI listing) {
        var findings = new LinkedHashMap<URI, Candidate>();
        try (var input = new ByteArrayInputStream(html)) {
            var document = Jsoup.parse(input, null, listing.toString());
            for (Element link : document.select("a[href]")) {
                var url = OfficialUrls.listedPdf(listing, link.attr("href"), this);
                if (url.isEmpty()) {
                    continue;
                }
                String label = link.text().strip();
                Element block = link.closest("p, li, td");
                Element row = link.closest("tr");
                String surrounding = block == null ? label : block.text().strip();
                String context = row == null ? surrounding : row.text().strip();
                String title = NOTICE.matcher(label).find() || AMENDMENT.matcher(label).find() ? label : surrounding;
                boolean amendment = AMENDMENT.matcher(title).find();
                if (!amendment && (!NOTICE.matcher(title).find() || NON_NOTICE.matcher(title).find())) {
                    continue;
                }
                var parsed = IDENTIFIER.matcher(title);
                if (!parsed.find()) {
                    parsed = IDENTIFIER.matcher(context);
                    if (!parsed.find()) {
                        continue;
                    }
                }
                String id = "%02d/%s".formatted(Integer.parseInt(parsed.group(1)), parsed.group(2));
                String safeTitle = title.replaceAll("[\\p{Cntrl}]", " ").strip();
                if (safeTitle.length() > 250) {
                    int end = Character.isLowSurrogate(safeTitle.charAt(250)) ? 249 : 250;
                    safeTitle = safeTitle.substring(0, end).strip();
                }
                findings.putIfAbsent(url.get(), new Candidate(url.get(), id, safeTitle,
                        date(context), amendment ? Kind.AMENDMENT : Kind.NOTICE));
            }
        } catch (IOException ex) {
            throw new DiscoveryFailure("LISTING_INVALID");
        }
        if (findings.isEmpty()) {
            throw new DiscoveryFailure("LISTING_UNRECOGNIZED");
        }
        return findings.values().stream().sorted(java.util.Comparator.comparing(Candidate::date,
                java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder()))).limit(100).toList();
    }

    private static LocalDate date(String context) {
        var match = DATE.matcher(context);
        if (match.find()) {
            try {
                return LocalDate.parse(match.group(1), DAY);
            } catch (DateTimeParseException ignored) {
                return null;
            }
        }
        return null;
    }
}
