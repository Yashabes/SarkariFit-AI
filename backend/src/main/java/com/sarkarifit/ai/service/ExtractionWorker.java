package com.sarkarifit.ai.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.sarkarifit.ai.dto.NoticeFacts;
import com.sarkarifit.ai.provider.ExtractionProvider;
import com.sarkarifit.ai.repository.ExtractionRepository;
import com.sarkarifit.ai.repository.ExtractionRepository.Claim;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ExtractionWorker {

    static final int MAX_SOURCE_CHARACTERS = 60_000;
    private static final int MAX_RESPONSE_CHARACTERS = 64_000;
    private static final Logger log = LoggerFactory.getLogger(ExtractionWorker.class);

    private final ExtractionRepository runs;
    private final ObjectProvider<ExtractionProvider> providers;
    private final ExtractionValidation validation;
    private final ObjectReader reader;

    public ExtractionWorker(ExtractionRepository runs, ObjectProvider<ExtractionProvider> providers,
            ExtractionValidation validation, ObjectMapper mapper) {
        this.runs = runs;
        this.providers = providers;
        this.validation = validation;
        this.reader = mapper.readerFor(NoticeFacts.class)
                .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
    }

    @Scheduled(fixedDelayString = "${app.extraction.poll-delay}", initialDelayString = "${app.extraction.poll-delay}")
    public void processNext() {
        ExtractionProvider provider = providers.getIfAvailable();
        if (provider != null) {
            runs.claim().ifPresent(claim -> process(claim, provider));
        }
    }

    private void process(Claim claim, ExtractionProvider provider) {
        String raw = null;
        try {
            long length = runs.textLength(claim.documentId());
            if (length > MAX_SOURCE_CHARACTERS || length == 0) {
                runs.finish(claim, null, null, length == 0 ? "NO_SOURCE_TEXT" : "INPUT_LIMIT_EXCEEDED");
                return;
            }
            var pages = runs.pages(claim.documentId());
            var providerPages = pages.stream().map(OfficialSourceRedactor::redact).toList();
            String response = provider.extract(claim.model(), providerPages);
            if (response == null || response.length() > MAX_RESPONSE_CHARACTERS) {
                runs.finish(claim, null, null, "INVALID_RESPONSE");
                return;
            }
            raw = response.replace('\0', '\uFFFD');
            NoticeFacts facts = reader.readValue(response);
            validation.validate(facts, pages);
            runs.finish(claim, raw, facts, null);
        } catch (JsonProcessingException ex) {
            runs.finish(claim, raw, null, "INVALID_SCHEMA");
        } catch (ExtractionValidation.InvalidFacts ex) {
            runs.finish(claim, raw, null, ex.code());
        } catch (RuntimeException ex) {
            log.warn("Structured extraction failed runId={} type={}", claim.id(), ex.getClass().getSimpleName());
            runs.finish(claim, raw, null, "PROVIDER_OR_PROCESSING_ERROR");
        }
    }
}
