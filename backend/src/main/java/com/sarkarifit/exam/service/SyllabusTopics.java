package com.sarkarifit.exam.service;

import com.sarkarifit.exam.model.ExamComparison.*;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

@Component
class SyllabusTopics {

    private static final int MAX_TOPICS = 24;
    private static final int MAX_TOPIC_LENGTH = 160;
    private static final Pattern PREFIX = Pattern.compile(
            "(?iu)^\\s*(?:(?:syllabus|topics|पाठ्यक्रम|विषय)\\s*[:：]\\s*|[0-9०-९]{1,3}[.)]\\s+|[-–—*]\\s+)+");
    private static final Pattern UNRESOLVED = Pattern.compile(
            "(?iu)\\b(?:as per|refer to|to be (?:notified|announced)|see (?:annexure|appendix)|not (?:available|specified|included)|excludes?|excluded|does not include|not part of|except)\\b"
            + "|(?:अनुलग्नक देखें|अलग से सूचित|बाद में घोषित|शामिल नहीं|को छोड़कर)");
    private static final Pattern LETTER = Pattern.compile("\\p{L}");

    Analysis analyze(List<Exam> exams) {
        var details = new ArrayList<SyllabusExam>();
        var grouped = new LinkedHashMap<String, List<Occurrence>>();
        for (Exam exam : exams) {
            Fact<String> fact = exam.facts().syllabus();
            if (fact == null) {
                details.add(detail(exam, SyllabusStatus.UNKNOWN, 0));
                continue;
            }
            var topics = new LinkedHashMap<String, String>();
            var supportedClauses = split(fact.citation().quote(), false).stream()
                    .filter(clause -> !UNRESOLVED.matcher(clause).find()).map(SyllabusTopics::canonical).toList();
            boolean partial = false;
            for (String part : segments(fact.value())) {
                String display = PREFIX.matcher(part.strip()).replaceFirst("").strip().replaceFirst("[.।]+$", "").strip();
                String key = canonical(display);
                if (!LETTER.matcher(key).find() || UNRESOLVED.matcher(display).find()
                        || display.length() > MAX_TOPIC_LENGTH || supportedClauses.stream().noneMatch(clause -> supported(clause, key))) {
                    partial = true;
                    continue;
                }
                if (topics.size() >= MAX_TOPICS && !topics.containsKey(key)) {
                    partial = true;
                    continue;
                }
                topics.putIfAbsent(key, display);
            }
            topics.forEach((key, display) -> grouped.computeIfAbsent(key, ignored -> new ArrayList<>())
                    .add(new Occurrence(exam.postId(), display, fact.citation())));
            details.add(detail(exam, topics.isEmpty() ? SyllabusStatus.UNRESOLVED
                    : partial ? SyllabusStatus.PARTIAL_EXCERPT : SyllabusStatus.REVIEWED_EXCERPT, topics.size()));
        }
        var common = new ArrayList<Topic>();
        var unique = new ArrayList<Topic>();
        grouped.forEach((key, sources) -> {
            var topic = new Topic(key, List.copyOf(sources));
            (sources.size() > 1 ? common : unique).add(topic);
        });
        return new Analysis(List.copyOf(details), List.copyOf(common), List.copyOf(unique));
    }

    private static SyllabusExam detail(Exam exam, SyllabusStatus status, int count) {
        return new SyllabusExam(exam.postId(), exam.postTitle(), exam.officialNoticeUrl(), status, exam.facts().syllabus(), count);
    }

    private static boolean supported(String quote, String key) {
        String wordCharacters = "[\\p{L}\\p{M}\\p{N}]";
        return Pattern.compile("(?<!" + wordCharacters + ")" + Pattern.quote(key) + "(?!" + wordCharacters + ")")
                .matcher(quote).find();
    }

    private static String canonical(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("[‐‑‒–—]", "-").replaceAll("(?U)\\s+", " ").strip();
    }

    private static List<String> segments(String text) {
        return split(text, false).stream().flatMap(clause -> UNRESOLVED.matcher(clause).find()
                ? Stream.of(clause) : split(clause, true).stream()).toList();
    }

    private static List<String> split(String text, boolean commasOnly) {
        var parts = new ArrayList<String>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '(' || ch == '[' || ch == '{') {
                depth++;
            } else if ((ch == ')' || ch == ']' || ch == '}') && depth > 0) {
                depth--;
            } else if (depth == 0 && separator(text, i, commasOnly)) {
                addPart(parts, text.substring(start, i));
                start = i + 1;
            }
        }
        addPart(parts, text.substring(start));
        return parts;
    }

    private static boolean separator(String text, int i, boolean commasOnly) {
        char ch = text.charAt(i);
        if (!commasOnly) {
            return ch == '\n' || ch == '\r' || ch == ';' || ch == '•' || ch == '●';
        }
        boolean betweenDigits = i > 0 && i + 1 < text.length()
                && Character.isDigit(text.charAt(i - 1)) && Character.isDigit(text.charAt(i + 1));
        return ch == ',' && !betweenDigits;
    }

    private static void addPart(List<String> parts, String text) {
        if (!text.isBlank()) {
            parts.add(text);
        }
    }

    record Analysis(List<SyllabusExam> exams, List<Topic> common, List<Topic> unique) {}
}
