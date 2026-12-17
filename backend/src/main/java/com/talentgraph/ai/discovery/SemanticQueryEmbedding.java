package com.talentgraph.ai.discovery;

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

    Optional<String> encode(String query, Model model) {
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
            if (
                !"mock".equals(router.activeProviderId()) || router.isPaidDispatchConfigured()
            ) return Optional.empty();
            var request = new EmbeddingRequest(
                redacted,
                model.space(),
                model.dimensions(),
                true,
                true,
                UUID.randomUUID() + ":1"
            );
            return EmbeddingVectorCodec.encode(provider.embed(request), model.space(), model.dimensions());
        } catch (RuntimeException unavailable) {
            return Optional.empty();
        }
    }
}
