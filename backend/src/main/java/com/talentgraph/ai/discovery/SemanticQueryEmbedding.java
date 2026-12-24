package com.talentgraph.ai.discovery;

import com.talentgraph.ai.discovery.cache.ScopedDiscoveryCache;
import com.talentgraph.ai.shared.ports.AiModelRouterPort;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingRequest;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
class SemanticQueryEmbedding {

    record Model(String space, int dimensions) {}

    private final AiModelRouterPort router;
    private final EmbeddingProviderPort provider;

    SemanticQueryEmbedding(AiModelRouterPort router, EmbeddingProviderPort provider) {
        this.router = router;
        this.provider = provider;
    }

    Optional<Model> activeModel() {
        try {
            String space = router.activeEmbeddingModelSpace();
            int dimensions = router.activeEmbeddingDimensions();
            if (
                space == null ||
                !space.matches("[A-Za-z0-9._:-]{1,200}") ||
                dimensions < 1 ||
                dimensions > 4096
            ) {
                return Optional.empty();
            }
            return Optional.of(new Model(space, dimensions));
        } catch (RuntimeException unavailable) {
            return Optional.empty();
        }
    }

    boolean mockOnly() {
        try {
            return "mock".equals(router.activeProviderId()) && !router.isPaidDispatchConfigured();
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    Optional<String> encode(String query, Model model, String scope, long seq, ScopedDiscoveryCache cache) {
        String redacted = ProjectionText.searchable(query);
        if (
            redacted == null ||
            redacted.isBlank() ||
            TransactionSynchronizationManager.isActualTransactionActive()
        ) {
            return Optional.empty();
        }
        try {
            // Search authorization does not attest synthetic provenance for paid outbound requests.
            if (!mockOnly()) return Optional.empty();
            var ticket = seq < 0
                ? null
                : cache.vector(false, scope, seq, model.space(), model.dimensions(), redacted);
            Optional<String> hit = ticket == null
                ? Optional.empty()
                : cache
                    .vector(ticket)
                    .flatMap(value ->
                        DiscoveryCacheSnapshot.validate(value, model.space(), model.dimensions())
                    );
            if (hit.isPresent()) return hit;
            var request = new EmbeddingRequest(
                redacted,
                model.space(),
                model.dimensions(),
                true,
                true,
                UUID.randomUUID() + ":1"
            );
            var result = provider.embed(request);
            var vector = EmbeddingVectorCodec.encode(result, model.space(), model.dimensions());
            if (ticket != null && vector.isPresent() && !result.costUncertain()) cache.putVector(
                ticket,
                vector.get()
            );
            return vector;
        } catch (RuntimeException unavailable) {
            return Optional.empty();
        }
    }
}
