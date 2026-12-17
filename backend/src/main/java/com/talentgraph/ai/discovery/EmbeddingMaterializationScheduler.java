package com.talentgraph.ai.discovery;

import com.talentgraph.ai.discovery.EmbeddingMaterializationRepository.Position;
import com.talentgraph.ai.discovery.EmbeddingMaterializationService.Outcome;
import com.talentgraph.ai.discovery.EmbeddingMaterializationService.Result;
import com.talentgraph.ai.shared.ports.AiModelRouterPort;
import com.talentgraph.ai.shared.web.CorrelationIdFilter;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.embedding.scheduler-enabled", havingValue = "true", matchIfMissing = true)
class EmbeddingMaterializationScheduler {

    private static final Logger LOG = LoggerFactory.getLogger(EmbeddingMaterializationScheduler.class);

    private final EmbeddingMaterializationService service;
    private final AiModelRouterPort router;
    private final EmbeddingProperties properties;
    private final AtomicBoolean polling = new AtomicBoolean();
    private final AtomicBoolean paidAutoRetryHalted = new AtomicBoolean();
    private Position after;

    EmbeddingMaterializationScheduler(
        EmbeddingMaterializationService service,
        AiModelRouterPort router,
        EmbeddingProperties properties
    ) {
        this.service = service;
        this.router = router;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${app.embedding.poll-interval-ms:5000}")
    void pollOnce() {
        if (!polling.compareAndSet(false, true)) return;
        try (
            var correlation = MDC.putCloseable(CorrelationIdFilter.ATTRIBUTE, UUID.randomUUID().toString())
        ) {
            pollSafely();
        } finally {
            polling.set(false);
        }
    }

    private void pollSafely() {
        try {
            boolean paid = router.isPaidDispatchConfigured();
            if (paid && paidAutoRetryHalted.get()) return;
            for (Position candidate : nextBatch()) {
                Result result = service.materialize(candidate.documentId());
                after = candidate;
                LOG.debug("embedding_materialization outcome={}", result.outcome());
                if (shouldStop(result, paid)) return;
            }
        } catch (RuntimeException unavailable) {
            LOG.info("embedding_poll status=UNAVAILABLE");
        }
    }

    private List<Position> nextBatch() {
        List<Position> candidates = service.pending(properties.batchSize(), after);
        if (!candidates.isEmpty() || after == null) return candidates;
        // Resume at the beginning after traversing the corpus, including documents that failed previously.
        after = null;
        return service.pending(properties.batchSize(), null);
    }

    private boolean shouldStop(Result result, boolean paid) {
        if (paid && result.costUncertain()) {
            paidAutoRetryHalted.set(true);
            LOG.info("embedding_poll status=PAID_AUTO_RETRY_HALTED");
            return true;
        }
        return result.outcome() == Outcome.GATE_DENIED;
    }
}
