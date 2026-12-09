package com.sarkarifit.auth.security;

import com.sarkarifit.config.AppProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Service;

/**
 * Thread-safe fixed-window in-memory rate limiter for authentication endpoints.
 */
@Service
public class RateLimitingService {

    private final int maxRequests;
    private final long windowMillis;
    private final Clock clock;
    private final ConcurrentHashMap<String, WindowCounter> counters = new ConcurrentHashMap<>();

    public RateLimitingService(AppProperties appProperties, Clock clock) {
        this.maxRequests = appProperties.security().rateLimit().auth().maxRequests();
        this.windowMillis = Math.max(1000L, appProperties.security().rateLimit().auth().window().toMillis());
        this.clock = clock;
    }

    public RateLimitDecision tryAcquire(String key) {
        long nowMillis = Instant.now(clock).toEpochMilli();
        long currentBucket = nowMillis / windowMillis;

        WindowCounter counter = counters.compute(key, (k, existing) -> {
            if (existing == null || existing.bucket != currentBucket) {
                return new WindowCounter(currentBucket);
            }
            return existing;
        });

        int count = counter.count.incrementAndGet();
        if (count > maxRequests) {
            long bucketEndMillis = (currentBucket + 1) * windowMillis;
            long retryAfterSeconds = Math.max(1L, (bucketEndMillis - nowMillis + 999L) / 1000L);
            return new RateLimitDecision(false, retryAfterSeconds);
        }

        // Bound map size opportunistically to avoid unbounded growth
        if (counters.size() > 10_000) {
            counters.entrySet().removeIf(entry -> entry.getValue().bucket < currentBucket);
        }

        return new RateLimitDecision(true, 0L);
    }

    private static final class WindowCounter {
        private final long bucket;
        private final AtomicInteger count = new AtomicInteger(0);

        private WindowCounter(long bucket) {
            this.bucket = bucket;
        }
    }

    public record RateLimitDecision(boolean allowed, long retryAfterSeconds) {}
}
