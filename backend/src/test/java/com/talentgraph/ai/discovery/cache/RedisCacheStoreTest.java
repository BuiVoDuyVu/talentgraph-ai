package com.talentgraph.ai.discovery.cache;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RedisCacheStoreTest {

    @Mock
    RedisClient client;

    @Mock
    StatefulRedisConnection<String, String> stale;

    @Mock
    StatefulRedisConnection<String, String> fresh;

    @Test
    void closesStaleHandleAndWaitsAFullTimeoutAfterFailure() {
        var now = new AtomicLong();
        var store = new RedisCacheStore(client, 1000, now::get);
        when(client.connect()).thenReturn(stale).thenThrow(new IllegalStateException()).thenReturn(fresh);
        io.lettuce.core.api.sync.RedisCommands<String, String> commands = mock();
        when(stale.sync()).thenReturn(commands);
        when(fresh.sync()).thenReturn(commands);
        store.bump("test");
        assertThatIllegalStateException().isThrownBy(() -> store.bump("test"));
        var order = inOrder(stale, client);
        order.verify(client).connect();
        order.verify(stale).close();
        order.verify(client).connect();
        now.set(999_999_999);
        for (int i = 0; i < 10; i++) assertThatIllegalStateException().isThrownBy(() -> store.bump("test"));
        verify(client, times(2)).connect();
        now.incrementAndGet();
        store.bump("test");
        verify(client, times(3)).connect();
        store.close();
        verify(fresh).close();
    }

    @Test
    void concurrentCallDoesNotQueueBehindConnect() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var store = new RedisCacheStore(client, 1000, System::nanoTime);
        when(client.connect()).thenAnswer(call -> {
            entered.countDown();
            assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
            throw new IllegalStateException("offline");
        });
        try (var executor = Executors.newSingleThreadExecutor()) {
            var pending = executor.submit(() ->
                assertThatIllegalStateException().isThrownBy(() -> store.bump("test"))
            );
            try {
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                assertThatIllegalStateException()
                    .isThrownBy(() -> store.bump("test"))
                    .withMessageContaining("in progress");
            } finally {
                release.countDown();
            }
            pending.get();
        }
        verify(client).connect();
    }
}
