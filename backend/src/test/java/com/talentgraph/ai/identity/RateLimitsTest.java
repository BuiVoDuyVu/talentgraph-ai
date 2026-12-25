package com.talentgraph.ai.identity;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.ports.RateLimitStore;
import java.time.Duration;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class RateLimitsTest {

    private final AtomicLong now = new AtomicLong();
    private final RateLimitStore store = mock(RateLimitStore.class);
    private final RateLimits limits = new RateLimits(store, now::get);

    private void denied(Runnable action, int seconds) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class, error -> {
            assertThat(error.code()).isEqualTo(ApiErrorCode.RATE_LIMITED);
            assertThat(error.retryAfterSeconds()).isEqualTo(seconds);
        });
    }

    @Test
    void preservesRefillFractionsAcrossRejectedRequests() {
        when(store.opaqueKey("login/test")).thenReturn("opaque");
        for (int i = 0; i < 5; i++) limits.login("test");
        denied(() -> limits.login("test"), 12);
        now.set(Duration.ofMillis(11999).toNanos());
        denied(() -> limits.login("test"), 1);
        now.set(Duration.ofSeconds(12).toNanos());
        limits.login("test");
        denied(() -> limits.login("test"), 12);
    }

    @Test
    void enforcesBoundAndExpiresIdleFallbackEntries() {
        RateLimitStore unavailable = new RateLimitStore() {
            public String opaqueKey(String key) {
                return key;
            }

            public OptionalInt retryAfter(String key, int capacity) {
                return OptionalInt.empty();
            }
        };
        var bounded = new RateLimits(unavailable, now::get);
        for (int i = 0; i < 16384; i++) bounded.take("anonymous/" + i, 120);
        denied(() -> bounded.take("anonymous/next", 120), 60);
        now.set(Duration.ofMinutes(10).toNanos());
        bounded.take("anonymous/next", 120);
    }

    @Test
    void remoteDenialAndOutageDoNotGrantFreshQuota() {
        when(store.opaqueKey("upload/id")).thenReturn("opaque");
        when(store.retryAfter("opaque", 3)).thenReturn(
            OptionalInt.of(9),
            OptionalInt.empty(),
            OptionalInt.of(0)
        );
        denied(() -> limits.take("upload/id", 3), 9);
        denied(() -> limits.take("upload/id", 3), 20);
        limits.take("upload/id", 3);
    }

    @Test
    void concurrentFallbackRequestsShareOneBucket() {
        when(store.opaqueKey("auth/peer")).thenReturn("opaque");
        long admitted = IntStream.range(0, 50)
            .parallel()
            .filter(i -> {
                try {
                    limits.take("auth/peer", 10);
                    return true;
                } catch (ApiException failure) {
                    assertThat(failure.code()).isEqualTo(ApiErrorCode.RATE_LIMITED);
                    return false;
                }
            })
            .count();
        assertThat(admitted).isEqualTo(10);
    }
}
