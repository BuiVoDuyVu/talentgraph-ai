package com.talentgraph.ai.discovery.cache;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class ScopedDiscoveryCacheTest {

    private final RedisCacheStore store = mock(RedisCacheStore.class);
    private final RedisCacheProperties settings = new RedisCacheProperties(
        true,
        "redis",
        6379,
        1000,
        300,
        600,
        60,
        32768
    );
    private final RedisCacheKeyCodec keys = new RedisCacheKeyCodec(new byte[32]);
    private final CacheEpochs epochs = new CacheEpochs(keys, store, settings);
    private final ScopedDiscoveryCache cache = new ScopedDiscoveryCache(settings, store, keys, epochs);
    private final String scope = "CANDIDATE:" + UUID.randomUUID();
    private final String query = "synthetic CV demo@example.invalid";

    ScopedDiscoveryCacheTest() {
        when(store.epoch(anyString())).thenReturn("epoch");
    }

    @Test
    void scopesAndInputsAreOpaqueAndIndependent() {
        var ticket = cache.vector(false, scope, 1, "mock", 2, query);
        assertThat(ticket.key())
            .startsWith("tg:v1:qemb:")
            .doesNotContain(scope, scope.substring(10), query, "mock");
        assertThat(
            List.of(
                ticket,
                cache.vector(false, scope, 2, "mock", 2, query),
                cache.vector(false, scope, 1, "mock", 3, query),
                cache.vector(false, scope, 1, "other", 2, query),
                cache.vector(false, scope + "b", 1, "mock", 2, query),
                cache.vector(true, scope, 1, "mock", 2, query)
            )
        ).doesNotHaveDuplicates();
        when(store.epoch(anyString())).thenReturn("changed");
        assertThat(cache.vector(false, scope, 1, "mock", 2, query)).isNotEqualTo(ticket);
    }

    @Test
    void pagesAreSealedRandomlyAndBoundToOneKey() {
        var codec = new SearchPageCodec(keys);
        UUID id = UUID.randomUUID();
        var page = new SearchPageCodec.Page(List.of(new SearchPageCodec.Ref(id, 0)), "opaque", "HYBRID");
        String sealed = codec.seal(scope, page);
        assertThat(sealed).doesNotContain(id.toString(), "opaque").isNotEqualTo(codec.seal(scope, page));
        assertThat(codec.open(scope, sealed)).isEqualTo(page);
        assertThatThrownBy(() -> codec.open(scope + "other", sealed)).isInstanceOf(
            IllegalArgumentException.class
        );
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "{\"refs\":[],\"nextCursor\":null,\"mode\":\"HYBRID\",\"extra\":1}",
            "{\"refs\":[],\"nextCursor\":null,\"mode\":\"HYBRID\"}{}",
            "{\"refs\":[],\"nextCursor\":null,\"mode\":\"HYBRID\",\"mode\":\"HYBRID\"}",
        }
    )
    void rejectsMalformedPages(String value) {
        assertThatThrownBy(() ->
            new SearchPageCodec(keys).decode(value.getBytes(java.nio.charset.StandardCharsets.UTF_8))
        ).isInstanceOf(IOException.class);
    }

    @Test
    void failedInvalidationRequiresRecoveryBeforeReuse() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            epochs.account(UUID.randomUUID());
            verify(store, never()).bump(anyString());
            doThrow(new io.lettuce.core.RedisCommandTimeoutException("timeout"))
                .when(store)
                .bump(anyString());
            TransactionSynchronizationManager.getSynchronizations().forEach(
                TransactionSynchronization::afterCommit
            );
            assertThat(cache.search(scope, true, 1, "request")).isNull();
            doNothing().when(store).bump(anyString());
            assertThat(cache.search(scope, true, 1, "request")).isNotNull();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void accountInvalidationRotatesProfileDocumentOncePerCommittedScope() {
        var account = UUID.randomUUID();
        var owner = "PROFILE:" + UUID.randomUUID() + ":" + account;
        var accountEpoch = "tg:v1:epoch:" + keys.tag("epoch", "account:" + account);
        doAnswer(call -> {
            when(store.epoch(accountEpoch)).thenReturn("new");
            return null;
        })
            .when(store)
            .bump(accountEpoch);
        var before = cache.vector(true, owner, 1, "mock", 2, query);
        assertThat(before).isNotNull();
        TransactionSynchronizationManager.initSynchronization();
        try {
            epochs.account(account);
            epochs.account(account);
            epochs.corpus(false);
            var callbacks = TransactionSynchronizationManager.getSynchronizations();
            assertThat(callbacks).hasSize(1);
            assertThat(cache.vector(true, owner, 1, "mock", 2, query)).isEqualTo(before);
            callbacks.getFirst().afterCommit();
            verify(store, times(3)).bump(anyString());
            assertThat(cache.vector(true, owner, 1, "mock", 2, query)).isNotNull().isNotEqualTo(before);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void startupOutageFencesLookupsAndReplayDefersInsideTransactions() {
        doThrow(new IllegalStateException()).when(store).bump(anyString());
        epochs.replay();
        verify(store).bump(anyString());
        assertThat(cache.search(scope, true, 1, query)).isNull();
        doNothing().when(store).bump(anyString());
        assertThat(cache.search(scope, true, 1, query)).isNotNull();
        clearInvocations(store);
        TransactionSynchronizationManager.initSynchronization();
        try {
            epochs.replay();
            verify(store, never()).bump(anyString());
            TransactionSynchronizationManager.getSynchronizations().getFirst().afterCommit();
            verify(store).bump(anyString());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void rejectsOversizedOrTamperedVectorsAndTimeouts() {
        var ticket = cache.vector(false, scope, 1, "mock", 2, query);
        when(store.get(anyString(), anyInt()))
            .thenReturn("a".repeat(32769), "0".repeat(64) + ":[1,0]")
            .thenThrow(new IllegalStateException());
        for (int i = 0; i < 3; i++) assertThat(cache.vector(ticket)).isEmpty();
    }
}
