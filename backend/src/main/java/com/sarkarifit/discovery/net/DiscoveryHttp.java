package com.sarkarifit.discovery.net;

import com.sarkarifit.discovery.adapter.RecruitmentSourceAdapter;
import com.sarkarifit.discovery.adapter.RecruitmentSourceAdapter.Resource;
import com.sarkarifit.discovery.net.OfficialTransport.Reply;
import com.sarkarifit.discovery.net.OfficialTransport.Validators;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class DiscoveryHttp {

    private static final byte[] PDF_SIGNATURE = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final OfficialTransport transport;

    DiscoveryHttp(OfficialTransport transport) {
        this.transport = transport;
    }

    public Browser open(RecruitmentSourceAdapter adapter) {
        return new Browser(adapter);
    }

    public final class Browser {
        private final RecruitmentSourceAdapter adapter;
        private final Map<String, RobotsPolicy> policies = new HashMap<>();
        private final Map<String, Long> lastRequest = new HashMap<>();

        private Browser(RecruitmentSourceAdapter adapter) {
            this.adapter = adapter;
        }

        public Listing listing(String etag, String modified) {
            var fetched = fetch(adapter.listing(), Resource.LISTING, new Validators(etag, modified), 2_000_000);
            Reply reply = fetched.reply();
            if (reply.status() == 304) {
                return new Listing(fetched.uri(), true, new byte[0], etag, modified);
            }
            requireMedia(reply, adapter.listingMediaType());
            return new Listing(fetched.uri(), false, reply.body(), reply.validators().etag(), reply.validators().modified());
        }

        public Pdf pdf(URI uri, int maxBytes) {
            var fetched = fetch(uri, Resource.PDF, Validators.NONE, maxBytes);
            Reply reply = fetched.reply();
            requireMedia(reply, "application/pdf");
            if (reply.body().length < PDF_SIGNATURE.length
                    || java.util.Arrays.mismatch(reply.body(), 0, PDF_SIGNATURE.length, PDF_SIGNATURE, 0, PDF_SIGNATURE.length) >= 0) {
                throw new DiscoveryFailure("PDF_SIGNATURE_INVALID");
            }
            return new Pdf(fetched.uri(), reply.body());
        }

        private Fetched fetch(URI input, Resource resource, Validators validators, int maxBytes) {
            URI uri = OfficialUrls.require(input, adapter, resource);
            for (int redirects = 0; redirects <= 3; redirects++) {
                int delay = 2;
                if (resource != Resource.ROBOTS) {
                    URI robotsUri = uri;
                    var policy = policies.computeIfAbsent(uri.getHost(), ignored -> fetchRobots(robotsUri));
                    if (!policy.permits(uri)) {
                        throw new DiscoveryFailure("ROBOTS_DISALLOWED");
                    }
                    delay = Math.max(delay, policy.delaySeconds());
                    if (delay > 20) {
                        throw new DiscoveryFailure("ROBOTS_DELAY_UNSUPPORTED");
                    }
                }
                spaceRequests(uri.getHost(), delay);
                String accept = switch (resource) {
                    case ROBOTS -> "text/plain";
                    case LISTING -> adapter.listingMediaType();
                    case PDF -> "application/pdf";
                };
                Reply response = transport.get(uri, accept, maxBytes, validators);
                int status = response.status();
                if (List.of(301, 302, 303, 307, 308).contains(status)) {
                    uri = OfficialUrls.redirect(uri, response.location(), adapter, resource);
                    validators = Validators.NONE;
                    continue;
                }
                boolean conditional = validators.etag() != null || validators.modified() != null;
                if (status == 200 || resource == Resource.LISTING && conditional && status == 304
                        || resource == Resource.ROBOTS && (status == 404 || status == 410)) {
                    return new Fetched(uri, response);
                }
                if (status == 401 || status == 403) {
                    throw new DiscoveryFailure("ACCESS_DENIED");
                }
                if (status == 429 || status == 503) {
                    throw new DiscoveryFailure("SOURCE_THROTTLED", retryAfter(response.retryAfter()));
                }
                throw new DiscoveryFailure("UNEXPECTED_HTTP_STATUS");
            }
            throw new DiscoveryFailure("REDIRECT_LIMIT");
        }

        private RobotsPolicy fetchRobots(URI uri) {
            var fetched = fetch(uri.resolve("/robots.txt"), Resource.ROBOTS, Validators.NONE, 128_000);
            var reply = fetched.reply();
            if (reply.status() == 404 || reply.status() == 410) {
                return new RobotsPolicy(List.of(), 0);
            }
            requireMedia(reply, "text/plain");
            return RobotsPolicy.parse(reply.body());
        }

        private void spaceRequests(String host, int seconds) {
            long now = System.nanoTime();
            long delay = lastRequest.containsKey(host) ? Duration.ofSeconds(seconds).toNanos() - (now - lastRequest.get(host)) : 0;
            if (delay > 0) {
                try {
                    Thread.sleep(Duration.ofNanos(delay));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new DiscoveryFailure("POLL_INTERRUPTED");
                }
            }
            lastRequest.put(host, System.nanoTime());
        }
    }

    private static void requireMedia(Reply response, String media) {
        String type = response.contentType();
        if (type == null || !type.split(";", 2)[0].strip().toLowerCase(Locale.ROOT).equals(media)) {
            throw new DiscoveryFailure("CONTENT_TYPE_INVALID");
        }
    }

    private static int retryAfter(String value) {
        if (value == null || value.length() > 100) {
            return 0;
        }
        long seconds;
        try {
            seconds = Long.parseLong(value.strip());
        } catch (NumberFormatException ex) {
            try {
                seconds = Duration.between(Instant.now(), ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)
                        .toInstant()).getSeconds();
            } catch (java.time.DateTimeException ignored) {
                return 0;
            }
        }
        return (int) Math.clamp(seconds, 0L, 86_400L);
    }

    private record Fetched(URI uri, Reply reply) {}
    public record Listing(URI uri, boolean unchanged, byte[] body, String etag, String modified) {}
    public record Pdf(URI uri, byte[] body) {}
}
