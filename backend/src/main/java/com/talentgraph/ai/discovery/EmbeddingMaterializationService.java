package com.talentgraph.ai.discovery;

import com.talentgraph.ai.discovery.EmbeddingMaterializationRepository.Position;
import com.talentgraph.ai.discovery.EmbeddingMaterializationRepository.Snapshot;
import com.talentgraph.ai.shared.ports.AiModelRouterPort;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingRequest;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingResponse;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class EmbeddingMaterializationService {

    private static final int MAX_INPUT_CODE_POINTS = 32_768;

    public enum Outcome {
        CREATED,
        REUSED,
        STALE_OR_INELIGIBLE,
        GATE_DENIED,
        TRANSIENT_FAILURE,
        PERMANENT_FAILURE,
        INVALID_VECTOR,
    }

    public record Result(Outcome outcome, boolean costUncertain) {}

    private record ModelSpace(String id, int dimensions) {
        ModelSpace {
            if (id == null || !id.matches("[A-Za-z0-9._:-]{1,200}") || dimensions < 1 || dimensions > 4096) {
                throw new IllegalStateException("Invalid embedding model configuration");
            }
        }
    }

    private final EmbeddingMaterializationRepository repository;
    private final AiModelRouterPort router;
    private final EmbeddingProviderPort provider;
    private final ObjectProvider<PlatformTransactionManager> transactions;

    EmbeddingMaterializationService(
        EmbeddingMaterializationRepository repository,
        AiModelRouterPort router,
        EmbeddingProviderPort provider,
        ObjectProvider<PlatformTransactionManager> transactions
    ) {
        this.repository = repository;
        this.router = router;
        this.provider = provider;
        this.transactions = transactions;
    }

    public Result materialize(UUID documentId) {
        requireOutsideTransaction();
        ModelSpace model = activeModel();
        var candidate = inReadSnapshot(() -> repository.load(documentId, model.id(), model.dimensions()));
        if (candidate.isEmpty()) return new Result(Outcome.STALE_OR_INELIGIBLE, false);
        Snapshot snapshot = candidate.get();
        if (snapshot.reused()) return new Result(Outcome.REUSED, false);
        String text = snapshot.authorizedText();
        if (text == null || text.isBlank() || text.codePointCount(0, text.length()) > MAX_INPUT_CODE_POINTS) {
            return new Result(Outcome.PERMANENT_FAILURE, false);
        }
        return embedAndPublish(snapshot, model);
    }

    private Result embedAndPublish(Snapshot snapshot, ModelSpace model) {
        requireOutsideTransaction();
        if (!model.equals(activeModel())) return new Result(Outcome.STALE_OR_INELIGIBLE, false);
        var request = requestFor(snapshot, model);
        boolean paid = router.isPaidDispatchConfigured();
        EmbeddingResponse response;
        try {
            response = provider.embed(request);
        } catch (RuntimeException unavailable) {
            return new Result(Outcome.TRANSIENT_FAILURE, paid);
        }
        if (response == null) return new Result(Outcome.TRANSIENT_FAILURE, paid);
        if (!response.success()) return failedResponse(response);
        var vector = EmbeddingVectorCodec.encode(response, model.id(), model.dimensions());
        if (vector.isEmpty()) return new Result(Outcome.INVALID_VECTOR, response.costUncertain() || paid);
        return publish(snapshot, model, vector.get(), response.costUncertain(), paid);
    }

    private static EmbeddingRequest requestFor(Snapshot snapshot, ModelSpace model) {
        // Only the eligible v2 query supplies snapshots, after checking live publication or synthetic provenance.
        return new EmbeddingRequest(
            snapshot.authorizedText(),
            model.id(),
            model.dimensions(),
            true,
            true,
            UUID.randomUUID() + ":1"
        );
    }

    private static Result failedResponse(EmbeddingResponse response) {
        if (response.gateDenied()) return new Result(Outcome.GATE_DENIED, response.costUncertain());
        Outcome outcome = response.retryEligible() ? Outcome.TRANSIENT_FAILURE : Outcome.PERMANENT_FAILURE;
        return new Result(outcome, response.costUncertain());
    }

    private Result publish(
        Snapshot snapshot,
        ModelSpace model,
        String vector,
        boolean costUncertain,
        boolean paid
    ) {
        try {
            var saved = inWriteTransaction(() ->
                repository.publish(snapshot, model.id(), model.dimensions(), vector, () ->
                    model.equals(activeModel())
                )
            );
            return switch (saved) {
                case CREATED -> new Result(Outcome.CREATED, costUncertain);
                case REUSED -> new Result(Outcome.REUSED, costUncertain);
                case STALE_OR_INELIGIBLE -> new Result(Outcome.STALE_OR_INELIGIBLE, costUncertain);
            };
        } catch (RuntimeException unavailable) {
            // A failed write after paid dispatch must not automatically trigger a replacement request.
            return new Result(Outcome.TRANSIENT_FAILURE, costUncertain || paid);
        }
    }

    List<Position> pending(int limit, Position after) {
        requireOutsideTransaction();
        ModelSpace model = activeModel();
        return inReadSnapshot(() -> repository.listPending(model.id(), model.dimensions(), limit, after));
    }

    public int purgeIncompatibleEmbeddings() {
        requireOutsideTransaction();
        ModelSpace model = activeModel();
        return inWriteTransaction(() -> repository.purge(model.id(), model.dimensions()));
    }

    private ModelSpace activeModel() {
        return new ModelSpace(router.activeEmbeddingModelSpace(), router.activeEmbeddingDimensions());
    }

    private static void requireOutsideTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Embedding materialization requires a transaction-free caller");
        }
    }

    private <T> T inReadSnapshot(Supplier<T> work) {
        return inTransaction(work, true, TransactionDefinition.ISOLATION_REPEATABLE_READ);
    }

    private <T> T inWriteTransaction(Supplier<T> work) {
        return inTransaction(work, false, TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    private <T> T inTransaction(Supplier<T> work, boolean readOnly, int isolation) {
        PlatformTransactionManager manager = transactions.getIfAvailable();
        if (manager == null) throw new IllegalStateException("Embedding transaction manager unavailable");
        var transaction = new TransactionTemplate(manager);
        transaction.setReadOnly(readOnly);
        transaction.setIsolationLevel(isolation);
        return Objects.requireNonNull(transaction.execute(status -> work.get()));
    }
}
