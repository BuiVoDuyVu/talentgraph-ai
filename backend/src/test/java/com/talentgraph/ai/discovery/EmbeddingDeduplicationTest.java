package com.talentgraph.ai.discovery;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.talentgraph.ai.discovery.cache.ScopedDiscoveryCache;
import com.talentgraph.ai.shared.ports.AiModelRouterPort;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingResponse;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EmbeddingDeduplicationTest {

    private final ScopedDiscoveryCache cache = mock(ScopedDiscoveryCache.class);
    private final AiModelRouterPort router = mock(AiModelRouterPort.class);
    private final EmbeddingProviderPort provider = mock(EmbeddingProviderPort.class);
    private final SemanticQueryEmbedding queries = new SemanticQueryEmbedding(router, provider);
    private final SemanticQueryEmbedding.Model model = new SemanticQueryEmbedding.Model("space", 2);
    private final ScopedDiscoveryCache.Ticket ticket = new ScopedDiscoveryCache.Ticket("opaque", "qemb", 300);

    EmbeddingDeduplicationTest() {
        when(router.activeProviderId()).thenReturn("mock");
        when(cache.vector(false, "scope", 1, "space", 2, "Java")).thenReturn(ticket);
    }

    private Optional<String> encode() {
        return queries.encode("Java", model, "scope", 1, cache);
    }

    @ParameterizedTest
    @ValueSource(strings = { "[0,0]", "[1]", "[NaN,0]", "[1,Infinity]", "{}", "[no,1]" })
    void rejectsInvalidVectors(String vector) {
        assertThat(DiscoveryCacheSnapshot.validate(vector, "space", 2)).isEmpty();
    }

    @Test
    void missingRevisionRejectsAllReferences() {
        var db = mock(org.springframework.jdbc.core.JdbcTemplate.class);
        var journal = mock(com.talentgraph.ai.shared.revocation.LocalRevocationJournal.class);
        var fence = new DiscoveryCacheSnapshot(db, cache, journal);
        var job = new JobPublic(
            java.util.UUID.randomUUID(),
            java.util.UUID.randomUUID(),
            "Synthetic",
            "",
            "",
            java.util.List.of(),
            "Hue",
            "INTERN",
            "ENTRY",
            java.time.Instant.EPOCH,
            1
        );
        assertThat(fence.references(java.util.List.of(job), true)).isEmpty();
    }

    @Test
    void guardRunsBeforeCache() {
        when(router.isPaidDispatchConfigured()).thenReturn(true);
        assertThat(encode()).isEmpty();
        verifyNoInteractions(cache, provider);
    }

    @Test
    void usesValidHitsButNeverStoresInvalidOrDeniedResults() {
        when(cache.vector(ticket))
            .thenReturn(Optional.of("[1,0]"))
            .thenReturn(Optional.of("[0,0]"))
            .thenReturn(Optional.empty());
        assertThat(encode()).contains("[1.0,0.0]");
        verifyNoInteractions(provider);
        when(provider.embed(any())).thenReturn(
            EmbeddingResponse.gateDenied("DENIED", "space", "mock"),
            EmbeddingResponse.success(
                new float[] { 0, 0 },
                "space",
                "mock",
                0,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                false,
                null
            )
        );
        assertThat(encode()).isEmpty();
        assertThat(encode()).isEmpty();
        verify(cache, never()).putVector(any(), any());
    }
}
