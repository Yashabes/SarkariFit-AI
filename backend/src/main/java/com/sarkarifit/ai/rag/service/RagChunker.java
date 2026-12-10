package com.sarkarifit.ai.rag.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import com.sarkarifit.ai.rag.RagSettings;
import com.sarkarifit.ai.rag.repository.RagSourceRepository.Passage;
import com.sarkarifit.ai.rag.repository.RagSourceRepository.Review;
import com.sarkarifit.ai.service.OfficialSourceRedactor;
import com.sarkarifit.common.exception.BusinessValidationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
class RagChunker {

    private static final Encoding TOKENS = Encodings.newLazyEncodingRegistry().getEncoding(EncodingType.CL100K_BASE);
    private static final Pattern HEADING = Pattern.compile(
            "(?U)^(?:[\\p{Lu}][\\p{Lu}\\d /&()_-]{3,80}|\\d+(?:\\.\\d+)*[.)]?\\s+[^.!?]{3,75})$");
    private static final int MAX_SOURCE_CHARS = 60_000;
    private static final int MAX_CHUNKS = 400;

    private final RagSettings settings;
    private final ObjectMapper mapper;

    RagChunker(RagSettings settings, ObjectMapper mapper) {
        this.settings = settings;
        this.mapper = mapper;
    }

    List<Passage> split(List<Passage> sources, boolean privatePdf) {
        if (sources.stream().mapToLong(source -> source.excerpt().length()).sum() > MAX_SOURCE_CHARS) {
            throw new BusinessValidationException("The document exceeds the chat text limit.");
        }
        var chunks = new ArrayList<Passage>();
        for (Passage source : sources) {
            String text = OfficialSourceRedactor.redactText(source.excerpt()).strip();
            for (Passage section : privatePdf ? sections(source, text) : List.of(new Passage(source.page(), source.section(), text))) {
                String remaining = section.excerpt().strip();
                while (!remaining.isEmpty()) {
                    int end = prefix(remaining, settings.chunkTokens());
                    if (end < remaining.length()) {
                        int boundary = Math.max(remaining.lastIndexOf('\n', end - 1), remaining.lastIndexOf(' ', end - 1));
                        if (boundary >= end / 2) {
                            end = boundary;
                        }
                    }
                    String chunk = remaining.substring(0, end).strip();
                    if (!chunk.isEmpty()) {
                        chunks.add(new Passage(section.page(), section.section(), chunk));
                    }
                    if (chunks.size() > MAX_CHUNKS) {
                        throw new BusinessValidationException("The document exceeds the chat chunk limit.");
                    }
                    if (end == remaining.length()) {
                        break;
                    }
                    int overlap = overlapStart(remaining.substring(0, end), settings.overlapTokens());
                    remaining = remaining.substring(overlap).stripLeading();
                }
            }
        }
        return List.copyOf(chunks);
    }

    List<Passage> reviewedPassages(Review review) {
        try {
            var root = mapper.readTree(review.factsJson());
            var passages = new ArrayList<Passage>();
            for (JsonNode post : root.path("posts")) {
                if (!name(post.path("name").path("value").asText()).equals(name(review.postTitle()))) {
                    continue;
                }
                post.fields().forEachRemaining(field -> addFact(passages, field.getKey(), field.getValue()));
                addFact(passages, "organization", root.path("organization"));
                addFact(passages, "noticeNumber", root.path("noticeNumber"));
                return passages.stream().distinct().toList();
            }
            return List.of();
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Reviewed chat source could not be read.");
        }
    }

    private static void addFact(List<Passage> passages, String name, JsonNode fact) {
        var evidence = fact.path("evidence");
        int page = evidence.path("page").asInt();
        String quote = evidence.path("quote").asText();
        if (page > 0 && !quote.isBlank()) {
            String label = name.replaceAll("([a-z])([A-Z])", "$1 $2");
            passages.add(new Passage(page, Character.toUpperCase(label.charAt(0)) + label.substring(1), quote));
        }
    }

    private static String name(String text) {
        return text.replaceAll("(?U)\\s+", " ").strip().toLowerCase(Locale.ROOT);
    }

    private static List<Passage> sections(Passage source, String text) {
        var result = new ArrayList<Passage>();
        String section = source.section();
        var body = new StringBuilder();
        for (String line : text.lines().toList()) {
            String clean = line.strip();
            if (HEADING.matcher(clean).matches()) {
                result.add(new Passage(source.page(), section, body.toString()));
                body.setLength(0);
                section = clean;
            }
            body.append(line).append('\n');
        }
        result.add(new Passage(source.page(), section, body.toString()));
        return result;
    }

    private static int prefix(String text, int budget) {
        if (TOKENS.countTokensOrdinary(text) <= budget) {
            return text.length();
        }
        int end = Math.min(text.length(), budget * 5);
        while (true) {
            end = safeBoundary(text, end);
            if (TOKENS.countTokensOrdinary(text.substring(0, end)) <= budget) {
                return end;
            }
            end = end * 3 / 4;
        }
    }

    private static int overlapStart(String chunk, int budget) {
        int start = Math.max(1, chunk.length() - budget * 4);
        if (start < chunk.length() && Character.isLowSurrogate(chunk.charAt(start))) {
            start++;
        }
        while (start < chunk.length() && TOKENS.countTokensOrdinary(chunk.substring(start)) > budget) {
            start += Character.charCount(chunk.codePointAt(start));
        }
        return start;
    }

    private static int safeBoundary(String text, int index) {
        return index < text.length() && Character.isLowSurrogate(text.charAt(index)) ? index - 1 : index;
    }
}
