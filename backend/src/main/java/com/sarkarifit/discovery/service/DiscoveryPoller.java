package com.sarkarifit.discovery.service;

import com.sarkarifit.discovery.DiscoverySettings;
import com.sarkarifit.discovery.adapter.RecruitmentSourceAdapter;
import com.sarkarifit.discovery.model.Discovery.RunState;
import com.sarkarifit.discovery.net.DiscoveryFailure;
import com.sarkarifit.discovery.net.DiscoveryHttp;
import com.sarkarifit.discovery.repository.DiscoveryNotices;
import com.sarkarifit.discovery.repository.DiscoveryRuns;
import com.sarkarifit.discovery.repository.DiscoveryRuns.Claim;
import com.sarkarifit.document.DocumentSettings;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DiscoveryPoller {

    private static final Logger log = LoggerFactory.getLogger(DiscoveryPoller.class);

    private final List<RecruitmentSourceAdapter> adapters;
    private final DiscoverySettings settings;
    private final DiscoveryRuns runs;
    private final DiscoveryNotices notices;
    private final DiscoveryHttp http;
    private final int pdfLimit;

    public DiscoveryPoller(List<RecruitmentSourceAdapter> adapters, DiscoverySettings settings, DiscoveryRuns runs,
            DiscoveryNotices notices, DiscoveryHttp http, DocumentSettings documents) {
        this.adapters = adapters;
        this.settings = settings;
        this.runs = runs;
        this.notices = notices;
        this.http = http;
        pdfLimit = (int) Math.min(settings.maxPdfBytes(), documents.maxFileSize().toBytes());
    }

    @Scheduled(scheduler = "discoveryScheduler", fixedDelayString = "${app.discovery.poll-delay}",
            initialDelayString = "${app.discovery.poll-delay}")
    public void poll() {
        if (settings.enabled()) {
            adapters.forEach(adapter -> runs.claim(adapter.code()).ifPresent(claim -> process(adapter, claim)));
        }
    }

    private void process(RecruitmentSourceAdapter adapter, Claim claim) {
        int interval = settings.intervalMinutes() * 60;
        int found = 0;
        int downloaded = 0;
        int staged = 0;
        try {
            var browser = http.open(adapter);
            var listing = browser.listing(claim.forceFull() ? null : claim.etag(), claim.forceFull() ? null : claim.modified());
            if (listing.unchanged()) {
                runs.finish(claim, RunState.UNCHANGED, 0, 0, 0, null, interval, false, null, null);
                return;
            }
            var candidates = adapter.discover(listing.body(), listing.uri());
            found = candidates.size();
            DiscoveryFailure failure = null;
            for (var candidate : candidates.stream().limit(settings.maxPdfsPerRun()).toList()) {
                try {
                    var pdf = browser.pdf(candidate.url(), pdfLimit);
                    downloaded++;
                    if (notices.stage(claim, candidate, pdf.uri().toASCIIString(), DiscoveryPdf.sha256(pdf.body()), pdf.body())) {
                        staged++;
                    }
                } catch (DiscoveryFailure ex) {
                    failure = ex;
                    if (ex.retrySeconds() > 0 || List.of("SOURCE_THROTTLED", "LEASE_EXPIRED", "INBOX_CAPACITY",
                            "POLL_INTERRUPTED").contains(ex.getMessage())) {
                        break;
                    }
                }
            }
            if (failure != null) {
                fail(claim, found, downloaded, staged, failure.getMessage(), failure.retrySeconds());
            } else {
                runs.finish(claim, RunState.SUCCEEDED, found, downloaded, staged, null, interval, true, listing.etag(), listing.modified());
            }
        } catch (DiscoveryFailure ex) {
            fail(claim, found, downloaded, staged, ex.getMessage(), ex.retrySeconds());
        } catch (RuntimeException ex) {
            log.warn("Discovery processing failed source={} type={}", claim.source(), ex.getClass().getSimpleName());
            fail(claim, found, downloaded, staged, "PROCESSING_ERROR", 0);
        }
    }

    private void fail(Claim claim, int found, int downloaded, int staged, String code, int retrySeconds) {
        int interval = settings.intervalMinutes() * 60;
        int backoff = Math.max(retrySeconds, Math.min(interval, 300 << Math.min(claim.failures(), 8)));
        runs.finish(claim, RunState.FAILED, found, downloaded, staged, code, backoff, false, null, null);
    }

}
