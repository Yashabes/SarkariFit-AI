package com.sarkarifit.ai.summary.service;

import com.sarkarifit.ai.summary.model.Summary.Mode;
import com.sarkarifit.ai.summary.model.Summary.Side;
import com.sarkarifit.ai.summary.provider.SummaryProvider;
import com.sarkarifit.ai.summary.repository.SummaryDocuments;
import com.sarkarifit.ai.summary.repository.SummaryRepository;
import com.sarkarifit.ai.summary.repository.SummaryRepository.Claim;
import com.sarkarifit.ai.summary.service.SummaryInputs.Input;
import com.sarkarifit.common.exception.ConflictException;
import com.sarkarifit.common.exception.ResourceNotFoundException;
import java.util.ArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SummaryWorker {

    private static final Logger log = LoggerFactory.getLogger(SummaryWorker.class);

    private final SummaryRepository jobs;
    private final SummaryDocuments documents;
    private final SummaryService service;
    private final SummaryInputs inputs;
    private final HierarchicalSummarizer summarizer;
    private final ObjectProvider<SummaryProvider> providers;

    public SummaryWorker(SummaryRepository jobs, SummaryDocuments documents, SummaryService service,
            SummaryInputs inputs, HierarchicalSummarizer summarizer, ObjectProvider<SummaryProvider> providers) {
        this.jobs = jobs;
        this.documents = documents;
        this.service = service;
        this.inputs = inputs;
        this.summarizer = summarizer;
        this.providers = providers;
    }

    @Scheduled(scheduler = "summaryScheduler", fixedDelayString = "${app.summaries.poll-delay}",
            initialDelayString = "${app.summaries.poll-delay}")
    public void processNext() {
        SummaryProvider provider = providers.getIfAvailable();
        if (provider != null) {
            jobs.claim().ifPresent(claim -> process(claim, provider));
        }
    }

    private void process(Claim claim, SummaryProvider provider) {
        var job = claim.job();
        var view = job.view();
        try {
            var current = documents.find(view.documentId());
            boolean personalized = view.mode() == Mode.PERSONALIZED;
            var assessment = personalized ? service.assessCurrent(job) : null;
            var sources = new ArrayList<Input>(2);
            if (view.earlierDocumentId() != null) {
                sources.add(inputs.read(documents.find(view.earlierDocumentId()), Side.EARLIER, null, job.chunkTokens()));
            }
            sources.add(inputs.read(current, Side.CURRENT, assessment == null ? null : assessment.review(), job.chunkTokens()));
            var result = summarizer.summarize(job, sources, assessment == null ? null : assessment.outcome(), provider,
                    (phase, done, total) -> {
                        if (!jobs.progress(claim, phase, done, total)) {
                            throw new LostLease();
                        }
                    });
            if (personalized) {
                service.assessCurrent(job);
            }
            jobs.succeed(claim, result);
        } catch (LostLease ignored) {
            // Another worker can safely reclaim this job.
        } catch (SummaryProcessingFailure ex) {
            jobs.fail(claim, ex.getMessage(), false);
        } catch (ConflictException | ResourceNotFoundException ex) {
            jobs.fail(claim, "SOURCE_OR_PROFILE_CHANGED", false);
        } catch (RuntimeException ex) {
            log.warn("Summary attempt failed summaryId={} type={}", view.id(), ex.getClass().getSimpleName());
            jobs.fail(claim, "PROVIDER_OR_PROCESSING_ERROR", true);
        }
    }

    private static class LostLease extends RuntimeException {}
}
