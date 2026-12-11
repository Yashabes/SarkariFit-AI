package com.sarkarifit.ai.rag.service;

import com.sarkarifit.ai.rag.RagSettings;
import com.sarkarifit.ai.rag.model.Chat.*;
import com.sarkarifit.ai.rag.provider.RagProvider;
import com.sarkarifit.ai.rag.repository.ChatRepository;
import com.sarkarifit.ai.rag.repository.RagSourceRepository;
import com.sarkarifit.ai.rag.repository.RagSourceRepository.Hit;
import com.sarkarifit.ai.rag.repository.RagSourceRepository.Source;
import com.sarkarifit.ai.service.AiRequestBudget;
import com.sarkarifit.ai.service.OfficialSourceRedactor;
import com.sarkarifit.common.exception.BusinessValidationException;
import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import com.sarkarifit.eligibility.repository.EligibilityRepository;
import com.sarkarifit.eligibility.service.EligibilityService;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ChatService {

    private static final ZoneId NOTICE_ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern NUMBER = Pattern.compile("\\p{Nd}+");
    private static final Pattern URL = Pattern.compile("(?i)(?:https?://|\\bwww\\.)");

    private final ChatRepository chats;
    private final RagSourceRepository sources;
    private final RagIndexer indexer;
    private final ObjectProvider<RagProvider> providers;
    private final RagSettings settings;
    private final AiRequestBudget budget;
    private final EligibilityRepository policy;
    private final EligibilityService eligibility;
    private final Clock clock;
    private final MeterRegistry metrics;
    private final TransactionTemplate writes;
    private final TransactionTemplate snapshot;

    public ChatService(ChatRepository chats, RagSourceRepository sources, RagIndexer indexer,
            ObjectProvider<RagProvider> providers, RagSettings settings, AiRequestBudget budget, EligibilityRepository policy,
            EligibilityService eligibility, Clock clock, MeterRegistry metrics, PlatformTransactionManager manager) {
        this.chats = chats;
        this.sources = sources;
        this.indexer = indexer;
        this.providers = providers;
        this.settings = settings;
        this.budget = budget;
        this.policy = policy;
        this.eligibility = eligibility;
        this.clock = clock;
        this.metrics = metrics;
        this.writes = new TransactionTemplate(manager);
        this.snapshot = new TransactionTemplate(manager);
        this.snapshot.setReadOnly(true);
        this.snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    }

    public Session create(UUID owner, Create request) {
        if ((request.documentId() == null) == (request.postId() == null)) {
            throw new BusinessValidationException("Select exactly one private document or published post.");
        }
        if (request.documentId() != null) {
            if (!sources.ownsPrivateDocument(owner, request.documentId())) {
                throw missingSource();
            }
            if (!request.allowPrivateDocumentProcessing()) {
                throw new BusinessValidationException("Consent is required to send private document text to the chat provider.");
            }
        } else if (!sources.publishedPost(request.postId(), false)) {
            throw missingSource();
        }
        provider();
        acquire(owner);
        return chats.create(owner, request.documentId(), request.postId());
    }

    public History history(UUID owner, UUID id) {
        return snapshot.execute(transaction -> {
            Session session = chats.get(owner, id);
            String version = version(source(owner, session));
            return new History(session, chats.history(id, version));
        });
    }

    public Answer ask(UUID owner, UUID id, Ask request) {
        Session session = chats.get(owner, id);
        if (session.turns() >= 30) {
            throw new ConflictException("This chat has reached its 30-message limit. Start a new session.");
        }
        if (request.includeEligibility() && session.postId() == null) {
            throw new BusinessValidationException("Candidate eligibility is available only for a published post.");
        }
        if (request.question().indexOf(0) >= 0) {
            throw new BusinessValidationException("The question contains an unsupported character.");
        }
        RagProvider provider = provider();
        acquire(owner);
        String question = OfficialSourceRedactor.redactText(request.question()).strip();
        var context = snapshot.execute(tx -> new Context(source(owner, session),
                request.includeEligibility() ? eligibility(owner, session.postId()) : null));
        Answer result = context.source() == null
                ? abstain(request.language(), Outcome.INSUFFICIENT_EVIDENCE, List.of(), context.eligibility())
                : retrieve(owner, session, request.language(), question, context, provider);
        writes.executeWithoutResult(tx -> {
            if (session.postId() != null && !sources.publishedPost(session.postId(), true)) {
                throw missingSource();
            }
            requireVersion(owner, session, context.source());
            chats.append(owner, session, version(context.source()), question, result);
        });
        metrics.counter("sarkarifit.rag.answers", "outcome", result.outcome().name()).increment();
        metrics.summary("sarkarifit.rag.citations").record(result.citations().size());
        return result;
    }

    private Answer retrieve(UUID owner, Session session, Language language, String question, Context context, RagProvider provider) {
        return metrics.timer("sarkarifit.rag.retrieval").record(() -> {
            Source source = context.source();
            indexer.ensureIndexed(owner, source, provider);
            var earlier = chats.earlierQuestions(session.id(), source.version());
            String query = earlier.isEmpty() ? question : earlier.getLast() + "\n" + question;
            String vector = RagIndexer.embeddings(provider, List.of(query)).getFirst();
            requireVersion(owner, session, source);
            var hits = sources.search(source, indexer.indexKey(), vector, settings.minimumSimilarity());
            metrics.summary("sarkarifit.rag.retrieved.chunks").record(hits.size());
            if (hits.isEmpty()) {
                return abstain(language, Outcome.INSUFFICIENT_EVIDENCE, List.of(), context.eligibility());
            }
            var evidence = hits.stream().map(hit -> new RagProvider.Evidence(hit.ordinal(), hit.section(), hit.excerpt())).toList();
            RagProvider.Output output;
            try {
                output = provider.answer(new RagProvider.Input(language, question, earlier, evidence, context.eligibility()));
            } catch (RuntimeException failure) {
                throw ChatFailure.unavailable("The chat answer provider is temporarily unavailable.");
            }
            return grounded(language, source, hits, output, context.eligibility());
        });
    }

    private static Answer grounded(Language language, Source source, List<Hit> hits, RagProvider.Output output,
            EligibilitySummary eligibility) {
        if (output == null || output.outcome() == null || output.outcome() == Outcome.INSUFFICIENT_EVIDENCE
                || output.references() == null || output.references().isEmpty() || output.references().size() > 6) {
            return abstain(language, Outcome.INSUFFICIENT_EVIDENCE, List.of(), eligibility);
        }
        var byId = new HashMap<Integer, Hit>();
        hits.forEach(hit -> byId.put(hit.ordinal(), hit));
        var citations = new ArrayList<Citation>();
        var quoted = new HashSet<String>();
        for (var reference : output.references()) {
            Hit hit = reference == null ? null : byId.get(reference.evidenceId());
            if (hit == null || reference.quote() == null || reference.quote().isBlank() || reference.quote().length() > 1000
                    || !hit.excerpt().contains(reference.quote()) || reference.quote().contains("[REDACTED")) {
                return abstain(language, Outcome.INSUFFICIENT_EVIDENCE, List.of(), eligibility);
            }
            if (quoted.add(reference.quote())) {
                citations.add(new Citation(source.documentId(), source.reviewId(), source.title(), hit.page(),
                        hit.section(), source.officialUrl(), reference.quote()));
            }
        }
        if (output.outcome() == Outcome.CONFLICTING_EVIDENCE) {
            return citations.size() >= 2 ? abstain(language, Outcome.CONFLICTING_EVIDENCE, List.copyOf(citations), eligibility)
                    : abstain(language, Outcome.INSUFFICIENT_EVIDENCE, List.of(), eligibility);
        }
        String text = output.text();
        if (text == null || text.isBlank() || text.length() > 3000 || text.indexOf(0) >= 0 || URL.matcher(text).find()
                || !supportedNumbers(text, citations)) {
            return abstain(language, Outcome.INSUFFICIENT_EVIDENCE, List.of(), eligibility);
        }
        return new Answer(Outcome.ANSWERED, OfficialSourceRedactor.redactText(text.strip()), List.copyOf(citations), eligibility);
    }

    private static boolean supportedNumbers(String answer, List<Citation> citations) {
        var observed = new HashSet<String>();
        citations.forEach(citation -> NUMBER.matcher(asciiDigits(citation.quote())).results()
                .forEach(match -> observed.add(match.group())));
        return NUMBER.matcher(asciiDigits(answer)).results().allMatch(match -> observed.contains(match.group()));
    }

    private static String asciiDigits(String text) {
        var normalized = new StringBuilder(text.length());
        text.codePoints().forEach(character -> {
            int digit = Character.digit(character, 10);
            normalized.appendCodePoint(digit < 0 ? character : '0' + digit);
        });
        return normalized.toString();
    }

    private static Answer abstain(Language language, Outcome outcome, List<Citation> citations, EligibilitySummary eligibility) {
        boolean conflict = outcome == Outcome.CONFLICTING_EVIDENCE;
        String text = switch (language) {
            case HI -> conflict ? "स्रोतों में विरोध है। कृपया संबंधित पृष्ठ देखें।" : "उत्तर देने के लिए पर्याप्त स्रोत प्रमाण नहीं मिला।";
            case EN -> conflict ? "The source statements conflict. Please review the cited passages."
                    : "There is insufficient source evidence to answer this question.";
        };
        return new Answer(outcome, text, citations, eligibility);
    }

    private Source source(UUID owner, Session session) {
        return sources.source(owner, session.documentId(), session.postId()).orElse(null);
    }

    private void requireVersion(UUID owner, Session session, Source expected) {
        if (!Objects.equals(version(expected), version(source(owner, session)))) {
            throw new ConflictException("The active chat source changed. Retry against the current source.");
        }
    }

    private static String version(Source source) {
        return source == null ? null : source.version();
    }

    private EligibilitySummary eligibility(UUID owner, UUID postId) {
        var post = policy.find(postId, true).orElseThrow(ChatService::missingSource);
        var now = clock.instant();
        var decision = eligibility.assess(postId, post, eligibility.candidateFacts(owner),
                now.atZone(NOTICE_ZONE).toLocalDate(), now);
        return new EligibilitySummary(decision.status(), decision.applicationStatus());
    }

    private RagProvider provider() {
        RagProvider provider = providers.getIfAvailable();
        if (provider == null) {
            throw ChatFailure.unavailable("Citation chat is disabled.");
        }
        return provider;
    }

    private void acquire(UUID owner) {
        if (!budget.acquire(owner)) {
            throw ChatFailure.rateLimit();
        }
    }

    private static ResourceNotFoundException missingSource() {
        return new ResourceNotFoundException("Chat source was not found.");
    }

    private record Context(Source source, EligibilitySummary eligibility) {}
}
