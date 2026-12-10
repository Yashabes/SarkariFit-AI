package com.sarkarifit.ai.summary.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.EncodingType;
import com.knuddels.jtokkit.api.Encoding;
import com.sarkarifit.ai.rag.repository.RagSourceRepository.Review;
import com.sarkarifit.ai.service.OfficialSourceRedactor;
import com.sarkarifit.ai.summary.model.Summary.Coverage;
import com.sarkarifit.ai.summary.model.Summary.Side;
import com.sarkarifit.ai.summary.repository.SummaryDocuments;
import com.sarkarifit.ai.summary.repository.SummaryDocuments.Source;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
class SummaryInputs {

    static final int MAX_CHARACTERS = 500_000;
    static final int MAX_CHUNKS = 320;
    private static final Pattern HEADING = Pattern.compile(
            "(?U)^(?:[\\p{Lu}][\\p{Lu}\\d /&()_-]{3,80}|(?:\\d+(?:\\.\\d+)*[.)]|(?:अध्याय|अनुभाग|खंड)\\s+\\d+)\\s+[^.!?।]{3,75})$");
    private static final Encoding ENCODING = Encodings.newLazyEncodingRegistry().getEncoding(EncodingType.CL100K_BASE);

    private final SummaryDocuments documents;
    private final ObjectMapper mapper;

    SummaryInputs(SummaryDocuments documents, ObjectMapper mapper) {
        this.documents = documents;
        this.mapper = mapper;
    }

    Input read(Source source, Side side, Review review, int chunkTokens) {
        if (documents.readableLength(source.id()) > MAX_CHARACTERS) {
            throw new SummaryProcessingFailure("SOURCE_TEXT_LIMIT");
        }
        var pages = documents.pages(source.id());
        var unreadable = new ArrayList<Integer>();
        var chunks = new ArrayList<Passage>();
        var covered = new java.util.HashSet<Integer>();
        if (review != null) {
            for (Passage excerpt : approved(source, side, review)) {
                chunks.add(excerpt);
                covered.add(excerpt.page());
            }
            pages.stream().filter(p -> p.ocrRequired() || p.text().isBlank()).forEach(p -> unreadable.add(p.pageNumber()));
        } else {
            String section = null;
            for (var page : pages) {
                int number = page.pageNumber();
                if (page.ocrRequired() || page.text().isBlank()) {
                    unreadable.add(number);
                    continue;
                }
                String active = section == null ? "Page " + number : section;
                var text = new StringBuilder();
                String redacted = OfficialSourceRedactor.redactText(page.text());
                for (String line : redacted.lines().toList()) {
                    String heading = line.strip();
                    if (HEADING.matcher(heading).matches()) {
                        append(chunks, source, side, number, active, text.toString(), chunkTokens);
                        text.setLength(0);
                        section = heading;
                        active = section;
                    }
                    text.append(line).append('\n');
                }
                append(chunks, source, side, number, active, text.toString(), chunkTokens);
                covered.add(number);
            }
        }
        return new Input(List.copyOf(chunks), new Coverage(source.id(), side, pages.size(), covered.size(), List.copyOf(unreadable)));
    }

    private List<Passage> approved(Source source, Side side, Review review) {
        try {
            JsonNode root = mapper.readTree(review.factsJson());
            for (JsonNode post : root.path("posts")) {
                if (key(post.path("name").path("value").asText()).equals(key(review.postTitle()))) {
                    var result = new ArrayList<Passage>();
                    post.fields().forEachRemaining(field -> {
                        var evidence = field.getValue().path("evidence");
                        String quote = OfficialSourceRedactor.redactText(evidence.path("quote").asText());
                        int page = evidence.path("page").asInt();
                        if (page > 0 && !quote.isBlank()) {
                            String label = field.getKey().replaceAll("([a-z])([A-Z])", "$1 $2");
                            result.add(new Passage(source, side, page, label, quote));
                        }
                    });
                    return result.stream().distinct().toList();
                }
            }
            return List.of();
        } catch (JsonProcessingException ex) {
            throw new SummaryProcessingFailure("INVALID_REVIEW");
        }
    }

    private static String key(String value) {
        return value.replaceAll("(?U)\\s+", " ").strip().toLowerCase(Locale.ROOT);
    }

    private static void append(List<Passage> result, Source source, Side side, int page, String section,
            String text, int budget) {
        String remaining = text.strip();
        while (!remaining.isEmpty()) {
            int end = prefix(remaining, budget);
            if (end < remaining.length()) {
                int line = remaining.lastIndexOf('\n', end - 1);
                int space = remaining.lastIndexOf(' ', end - 1);
                int boundary = line >= end / 2 ? line : space;
                if (boundary >= end / 2) {
                    end = boundary;
                }
            }
            result.add(new Passage(source, side, page, section, remaining.substring(0, end).strip()));
            if (result.size() > MAX_CHUNKS) {
                throw new SummaryProcessingFailure("CHUNK_LIMIT");
            }
            remaining = remaining.substring(end).stripLeading();
        }
    }

    private static int prefix(String text, int budget) {
        int end = Math.min(text.length(), budget * 4);
        while (true) {
            if (end < text.length() && Character.isLowSurrogate(text.charAt(end))) {
                end--;
            }
            if (ENCODING.countTokensOrdinary(text.substring(0, end)) <= budget) {
                return end;
            }
            end = end * 3 / 4;
        }
    }

    record Passage(Source source, Side side, int page, String section, String text) {}
    record Input(List<Passage> chunks, Coverage coverage) {}
}
