package com.sarkarifit.ai.summary.service;

import com.sarkarifit.ai.service.OfficialSourceRedactor;
import com.sarkarifit.ai.summary.model.Summary.*;
import com.sarkarifit.ai.summary.provider.SummaryProvider;
import com.sarkarifit.ai.summary.repository.SummaryRepository.Job;
import com.sarkarifit.ai.summary.service.SummaryInputs.Input;
import com.sarkarifit.ai.summary.service.SummaryInputs.Passage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
class HierarchicalSummarizer {

    private static final int GROUP_SIZE = 8;
    private static final Pattern NUMBERS = Pattern.compile("\\p{Nd}+");
    private static final Pattern URL = Pattern.compile("(?i)(?:https?://|\\bwww\\.)");

    Result summarize(Job job, List<Input> inputs, CandidateAssessment eligibility, SummaryProvider provider, Progress progress) {
        var passages = inputs.stream().flatMap(input -> input.chunks().stream()).toList();
        if (passages.size() > SummaryInputs.MAX_CHUNKS) {
            throw new SummaryProcessingFailure("CHUNK_LIMIT");
        }
        var distinct = new LinkedHashMap<Finding, Fact>();
        progress.update(Phase.MAPPING, 0, passages.size());
        for (int i = 0; i < passages.size(); i++) {
            Passage passage = passages.get(i);
            var mapping = provider.map(job.model(), new SummaryProvider.Chunk(job.view().mode(), job.view().language(),
                    passage.side(), passage.page(), passage.section(), passage.text()));
            if (mapping == null || mapping.findings() == null || mapping.findings().size() > 5) {
                throw new SummaryProcessingFailure("INVALID_PROVIDER_OUTPUT");
            }
            for (var item : mapping.findings()) {
                Finding finding = validated(item, passage);
                if (finding != null) {
                    distinct.computeIfAbsent(finding, f -> new Fact(distinct.size() + 1, passage.side(), f));
                }
            }
            progress.update(Phase.MAPPING, i + 1, passages.size());
        }
        Runnable heartbeat = () -> progress.update(Phase.REDUCING, passages.size(), passages.size());
        heartbeat.run();
        List<Fact> findings = List.copyOf(distinct.values());
        Mode mode = job.view().mode();
        List<Fact> highlights;
        List<Change> changes = List.of();
        if (mode == Mode.AMENDMENT_COMPARISON) {
            var earlier = select(job, findings.stream().filter(f -> f.side() == Side.EARLIER).toList(), 4, provider, heartbeat);
            var current = select(job, findings.stream().filter(f -> f.side() == Side.CURRENT).toList(), 4, provider, heartbeat);
            highlights = new ArrayList<>(earlier);
            highlights.addAll(current);
            if (!earlier.isEmpty() && !current.isEmpty()) {
                heartbeat.run();
                changes = compare(job, highlights, provider);
                heartbeat.run();
            }
        } else {
            highlights = select(job, findings, mode == Mode.QUICK ? 5 : 7, provider, heartbeat);
        }

        var keyFacts = findings.stream().map(Fact::finding).filter(f -> f.kind() != Kind.FACT).toList();
        return new Result(findings.isEmpty() ? EvidenceStatus.NO_RELEVANT_EVIDENCE : EvidenceStatus.CITED_FINDINGS,
                mode == Mode.PERSONALIZED ? CoverageScope.APPROVED_POST_EVIDENCE : CoverageScope.DOCUMENT,
                highlights.stream().map(Fact::finding).toList(), keyFacts, sections(mode, findings), changes,
                inputs.stream().map(Input::coverage).toList(), eligibility);
    }

    private static List<Fact> select(Job job, List<Fact> facts, int limit, SummaryProvider provider, Runnable heartbeat) {
        List<Fact> level = facts;
        while (level.size() > limit) {
            var next = new ArrayList<Fact>();
            for (int start = 0; start < level.size(); start += GROUP_SIZE) {
                var group = level.subList(start, Math.min(start + GROUP_SIZE, level.size()));
                if (group.size() == 1) {
                    next.add(group.getFirst());
                    continue;
                }
                int size = Math.min(limit, (group.size() + 1) / 2);
                heartbeat.run();
                var reduced = provider.reduce(job.model(), group(job, group, size));
                next.addAll(selected(group, size, reduced));
                heartbeat.run();
            }
            level = next;
        }
        return List.copyOf(level);
    }

    private static List<Fact> selected(List<Fact> options, int size, SummaryProvider.Reduction reduction) {
        var byId = byId(options);
        if (reduction == null || reduction.selected() == null || reduction.selected().size() != size
                || new HashSet<>(reduction.selected()).size() != size
                || !reduction.selected().stream().allMatch(byId::containsKey)) {
            throw new SummaryProcessingFailure("INVALID_PROVIDER_OUTPUT");
        }
        return reduction.selected().stream().map(byId::get).toList();
    }

    private static List<Change> compare(Job job, List<Fact> facts, SummaryProvider provider) {
        var answer = provider.compare(job.model(), group(job, facts, 8));
        if (answer == null || answer.changes() == null || answer.changes().size() > 8) {
            throw new SummaryProcessingFailure("INVALID_PROVIDER_OUTPUT");
        }
        var byId = byId(facts);
        var result = new ArrayList<Change>();
        for (var change : answer.changes()) {
            if (change == null || change.kind() == null || change.references() == null || change.references().isEmpty()
                    || change.references().size() > 4 || !change.references().stream().allMatch(byId::containsKey)) {
                continue;
            }
            var evidence = change.references().stream().distinct().map(byId::get).toList();
            boolean earlier = evidence.stream().anyMatch(f -> f.side() == Side.EARLIER);
            boolean current = evidence.stream().anyMatch(f -> f.side() == Side.CURRENT);
            boolean validSides = switch (change.kind()) {
                case CHANGED, UNCHANGED -> earlier && current;
                case EARLIER_ONLY -> earlier && !current;
                case CURRENT_ONLY -> current && !earlier;
                case UNCLEAR -> earlier || current;
            };
            var citations = evidence.stream().map(f -> f.finding().citation()).distinct().toList();
            if (validSides && supported(change.text(), 360, citations.stream().map(Citation::quote).toList())) {
                result.add(new Change(change.kind(), OfficialSourceRedactor.redactText(change.text().strip()), citations));
            }
        }
        return result.stream().distinct().toList();
    }

    private static SummaryProvider.Group group(Job job, List<Fact> facts, int limit) {
        return new SummaryProvider.Group(job.view().mode(), job.view().language(), limit, facts.stream().map(f ->
                new SummaryProvider.Item(f.id(), f.side(), f.finding().kind(), f.finding().citation().section(),
                        f.finding().text(), f.finding().citation().quote())).toList());
    }

    private static Map<Integer, Fact> byId(List<Fact> facts) {
        var result = new HashMap<Integer, Fact>();
        facts.forEach(f -> result.put(f.id(), f));
        return result;
    }

    private static Finding validated(SummaryProvider.Draft draft, Passage passage) {
        if (draft == null || draft.kind() == null || draft.quote() == null || draft.quote().isBlank()
                || draft.quote().length() > 320 || draft.quote().contains("[REDACTED") || !passage.text().contains(draft.quote())
                || !supported(draft.text(), 320, List.of(draft.quote()))) {
            return null;
        }
        var citation = new Citation(passage.source().id(), passage.source().title(), passage.page(), passage.section(),
                passage.source().url(), draft.quote());
        return new Finding(draft.kind(), OfficialSourceRedactor.redactText(draft.text().strip()), citation);
    }

    private static boolean supported(String text, int max, List<String> quotes) {
        if (text == null || text.isBlank() || text.length() > max || text.indexOf(0) >= 0 || URL.matcher(text).find()) {
            return false;
        }
        var observed = new HashSet<String>();
        quotes.forEach(quote -> NUMBERS.matcher(asciiDigits(quote)).results()
                .forEach(match -> observed.add(match.group())));
        return NUMBERS.matcher(asciiDigits(text)).results().allMatch(match -> observed.contains(match.group()));
    }

    private static String asciiDigits(String text) {
        var normalized = new StringBuilder(text.length());
        text.codePoints().forEach(character -> {
            int digit = Character.digit(character, 10);
            normalized.appendCodePoint(digit < 0 ? character : '0' + digit);
        });
        return normalized.toString();
    }

    private static List<Section> sections(Mode mode, List<Fact> findings) {
        if (mode == Mode.QUICK) {
            return List.of();
        }
        var bySection = new LinkedHashMap<SectionKey, List<Finding>>();
        for (Fact fact : findings) {
            Citation citation = fact.finding().citation();
            var key = new SectionKey(citation.documentId(), citation.section());
            bySection.computeIfAbsent(key, ignored -> new ArrayList<>()).add(fact.finding());
        }
        return bySection.entrySet().stream().map(entry ->
                new Section(entry.getKey().section(), List.copyOf(entry.getValue()))).toList();
    }

    @FunctionalInterface
    interface Progress {
        void update(Phase phase, int done, int total);
    }

    private record Fact(int id, Side side, Finding finding) {}
    private record SectionKey(java.util.UUID source, String section) {}
}
