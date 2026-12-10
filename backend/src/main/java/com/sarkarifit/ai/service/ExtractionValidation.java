package com.sarkarifit.ai.service;

import com.sarkarifit.ai.dto.NoticeFacts;
import com.sarkarifit.ai.dto.NoticeFacts.Evidence;
import com.sarkarifit.ai.dto.NoticeFacts.Fact;
import com.sarkarifit.ai.dto.NoticeFacts.PostFacts;
import com.sarkarifit.ai.provider.ExtractionProvider.SourcePage;
import jakarta.validation.Validator;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class ExtractionValidation {

    private static final Pattern SPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final List<DateTimeFormatter> DATE_FORMS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE, format("d/M/uuuu"), format("dd/MM/uuuu"),
            format("d-M-uuuu"), format("dd-MM-uuuu"), format("d.M.uuuu"), format("dd.MM.uuuu"),
            format("d MMM uuuu"), format("d MMMM uuuu"), format("MMM d, uuuu"), format("MMMM d, uuuu"));

    private final Validator validator;

    public ExtractionValidation(Validator validator) {
        this.validator = validator;
    }

    public void validate(NoticeFacts facts, List<SourcePage> source) {
        if (facts == null || !validator.validate(facts).isEmpty()) {
            throw new InvalidFacts("INVALID_SCHEMA", "Required fields or evidence are missing or invalid.");
        }
        Map<Integer, String> pages = source.stream()
                .collect(Collectors.toMap(SourcePage::page, page -> normalize(page.text())));

        text(facts.organization(), pages, "organization");
        text(facts.noticeNumber(), pages, "noticeNumber");

        var names = new HashSet<String>();
        for (PostFacts post : facts.posts()) {
            text(post.name(), pages, "post name");
            if (!names.add(comparisonKey(post.name().value()))) {
                throw new InvalidFacts("CONFLICTING_FACTS", "Post names must be distinct.");
            }
            validatePost(post, pages);
        }
        if (facts.conflicts() != null) {
            for (var conflict : facts.conflicts()) {
                String first = quote(conflict.first(), pages, "conflict");
                String second = quote(conflict.second(), pages, "conflict");
                if (first.equalsIgnoreCase(second) || conflict.description().indexOf(0) >= 0) {
                    throw new InvalidFacts("INVALID_SCHEMA", "A conflict requires two distinct source quotations.");
                }
            }
        }
    }

    private void validatePost(PostFacts post, Map<Integer, String> pages) {
        number(post.vacancyCount(), pages, "vacancyCount");
        text(post.qualifications(), pages, "qualifications");
        text(post.branch(), pages, "branch");
        number(post.minimumAge(), pages, "minimumAge");
        number(post.maximumAge(), pages, "maximumAge");
        date(post.ageCutoff(), pages, "ageCutoff");
        text(post.ageRelaxations(), pages, "ageRelaxations");
        text(post.domicile(), pages, "domicile");
        text(post.nationality(), pages, "nationality");
        text(post.experience(), pages, "experience");
        text(post.physicalCriteria(), pages, "physicalCriteria");
        text(post.fees(), pages, "fees");
        text(post.salary(), pages, "salary");
        date(post.opensOn(), pages, "opensOn");
        date(post.closesOn(), pages, "closesOn");
        text(post.selectionStages(), pages, "selectionStages");
        text(post.syllabus(), pages, "syllabus");
        url(post.applicationUrl(), pages, "applicationUrl");
        text(post.additionalConditions(), pages, "additionalConditions");

        Integer min = value(post.minimumAge());
        Integer max = value(post.maximumAge());
        if ((min != null && min > 100) || (max != null && max > 100)
                || (min != null && max != null && min > max)) {
            throw new InvalidFacts("CONFLICTING_FACTS", "The extracted age bounds are inconsistent.");
        }
        LocalDate opens = value(post.opensOn());
        LocalDate closes = value(post.closesOn());
        if (opens != null && closes != null && opens.isAfter(closes)) {
            throw new InvalidFacts("CONFLICTING_FACTS", "The extracted application dates are inconsistent.");
        }
    }

    private static void text(Fact<String> fact, Map<Integer, String> pages, String field) {
        if (fact != null) {
            String value = normalize(fact.value());
            if (value.isBlank() || !quote(fact.evidence(), pages, field).contains(value)) {
                throw unsupported(field);
            }
        }
    }

    private static void number(Fact<Integer> fact, Map<Integer, String> pages, String field) {
        if (fact != null) {
            String source = quote(fact.evidence(), pages, field).replaceAll("(?<=\\d),(?=\\d)", "");
            if (fact.value() < 0 || !containsNumber(source, fact.value().toString())) {
                throw unsupported(field);
            }
        }
    }

    private static void date(Fact<LocalDate> fact, Map<Integer, String> pages, String field) {
        if (fact != null) {
            String source = quote(fact.evidence(), pages, field).toLowerCase(Locale.ROOT);
            if (DATE_FORMS.stream().map(formatter -> fact.value().format(formatter).toLowerCase(Locale.ROOT))
                    .noneMatch(value -> containsNumber(source, value))) {
                throw unsupported(field);
            }
        }
    }

    private static void url(Fact<String> fact, Map<Integer, String> pages, String field) {
        if (fact == null) {
            return;
        }
        text(fact, pages, field);
        try {
            URI uri = URI.create(fact.value());
            if (uri.getHost() != null && uri.getUserInfo() == null
                    && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
                String evidence = quote(fact.evidence(), pages, field);
                String exactUrl = "(?<![A-Za-z0-9])" + Pattern.quote(fact.value())
                        + "(?=$|[\\s)\\]>,;]|[.!](?:\\s|$))";
                if (Pattern.compile(exactUrl).matcher(evidence).find()) {
                    return;
                }
            }
        } catch (IllegalArgumentException ex) {
            // Use the same error for unsupported or malformed links.
        }
        throw unsupported(field);
    }

    private static String quote(Evidence evidence, Map<Integer, String> pages, String field) {
        String quote = normalize(evidence.quote());
        String page = pages.get(evidence.page());
        if (quote.isBlank() || page == null || !page.contains(quote)) {
            throw unsupported(field);
        }
        return quote;
    }

    private static boolean containsNumber(String source, String value) {
        return Pattern.compile("(?<![\\d-])" + Pattern.quote(value) + "(?![\\d])").matcher(source).find();
    }

    private static DateTimeFormatter format(String pattern) {
        return DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH);
    }

    static String comparisonKey(String text) {
        return normalize(text).toLowerCase(Locale.ROOT);
    }

    private static String normalize(String text) {
        return SPACE.matcher(text).replaceAll(" ").strip();
    }

    private static <T> T value(Fact<T> fact) {
        return fact == null ? null : fact.value();
    }

    private static InvalidFacts unsupported(String field) {
        return new InvalidFacts("UNSUPPORTED_EVIDENCE", "The source quotation does not support " + field + ".");
    }

    public static class InvalidFacts extends RuntimeException {

        private final String code;

        InvalidFacts(String code, String message) {
            super(message);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }
}
