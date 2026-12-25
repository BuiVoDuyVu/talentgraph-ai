package com.talentgraph.ai.identity;

import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.ports.RateLimitStore;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.OptionalInt;
import java.util.function.LongSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
class RateLimits {

    private static final int MAX_BUCKETS = 16384;
    private static final long IDLE_NANOS = Duration.ofMinutes(10).toNanos();
    private static final long MINUTE_NANOS = Duration.ofMinutes(1).toNanos();

    private record Bucket(double tokens, long at) {}

    private final LinkedHashMap<String, Bucket> buckets = new LinkedHashMap<>(128, 0.75f, true);
    private final RateLimitStore store;
    private final LongSupplier clock;

    @Autowired
    RateLimits(RateLimitStore store) {
        this(store, System::nanoTime);
    }

    RateLimits(RateLimitStore store, LongSupplier clock) {
        this.store = store;
        this.clock = clock;
    }

    void login(String name) {
        take("login/" + name, 5);
    }

    void take(String subject, int capacity) {
        String key = store.opaqueKey(subject);
        OptionalInt shared = store.retryAfter(key, capacity);
        int retry = recordAttempt(key, capacity, shared);
        if (retry > 0) throw new ApiException(ApiErrorCode.RATE_LIMITED, retry);
    }

    // Mirror this instance's traffic so losing Redis does not immediately refill its buckets.
    private synchronized int recordAttempt(String key, int capacity, OptionalInt shared) {
        long now = clock.getAsLong();
        while (
            !buckets.isEmpty() && now - buckets.firstEntry().getValue().at() >= IDLE_NANOS
        ) buckets.pollFirstEntry();
        Bucket old = buckets.get(key);
        if (old == null && buckets.size() >= MAX_BUCKETS) return shared.orElse(60);
        double available = old == null
            ? capacity
            : Math.min(capacity, old.tokens() + ((now - old.at()) * (double) capacity) / MINUTE_NANOS);
        int retry = shared.orElseGet(() ->
            available >= 1 ? 0 : (int) Math.ceil(((1 - available) * 60) / capacity)
        );
        double remaining = retry == 0 ? Math.max(0, available - 1) : available;
        if (shared.isPresent() && retry > 0) remaining = 0;
        buckets.put(key, new Bucket(remaining, now));
        return retry;
    }
}
