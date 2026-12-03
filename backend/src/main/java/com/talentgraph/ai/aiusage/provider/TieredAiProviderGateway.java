package com.talentgraph.ai.aiusage.provider;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.aiusage.config.AiBudgetProperties;
import com.talentgraph.ai.aiusage.config.AiProviderProperties;
import com.talentgraph.ai.shared.ports.AiExecutionTier;
import com.talentgraph.ai.shared.ports.AiModelRouterPort;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort;
import com.talentgraph.ai.shared.ports.ExtractionProviderPort;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

/**
 * Unified AI Usage provider gateway implementing {@link ExtractionProviderPort},
 * {@link EmbeddingProviderPort}, and {@link AiModelRouterPort}.
 * Routes every request through the fail-closed {@link AiDispatchGate} before invoking package-private
 * mock or OpenAI providers, ensuring no direct external caller can bypass budget or safety gates.
 */
@Service
public class TieredAiProviderGateway
    implements ExtractionProviderPort, EmbeddingProviderPort, AiModelRouterPort, AutoCloseable {

    private final AiBudgetProperties budgetProps;
    private final AiProviderProperties providerProps;
    private final AiDispatchGate dispatchGate;
    private final MockExtractionProvider mockExtractionProvider;
    private final MockEmbeddingProvider mockEmbeddingProvider;
    private final OpenAiHttpProvider openAiHttpProvider;

    @Autowired
    TieredAiProviderGateway(
        AiBudgetProperties budgetProps,
        AiProviderProperties providerProps,
        AiDispatchGate dispatchGate,
        MockExtractionProvider mockExtractionProvider,
        MockEmbeddingProvider mockEmbeddingProvider,
        OpenAiHttpProvider openAiHttpProvider
    ) {
        this.budgetProps = budgetProps;
        this.providerProps = providerProps;
        this.dispatchGate = dispatchGate;
        this.mockExtractionProvider = mockExtractionProvider;
        this.mockEmbeddingProvider = mockEmbeddingProvider;
        this.openAiHttpProvider = openAiHttpProvider;
    }

    /**
     * Constructs an isolated gateway instance wired with its own fail-closed {@link AiDispatchGate}
     * (used by integration tests verifying alternate budget/provider profiles without exposing
     * package-private provider adapters). Call {@link #close()} after standalone use.
     */
    public static TieredAiProviderGateway createIsolated(
        AiBudgetProperties budgetProps,
        AiProviderProperties providerProps,
        AiCostEstimator costEstimator,
        BudgetGateSnapshotReader snapshotReader,
        Environment environment,
        ObjectMapper objectMapper
    ) {
        AiDispatchGate gate = new AiDispatchGate(
            budgetProps,
            providerProps,
            costEstimator,
            snapshotReader,
            environment
        );
        return new TieredAiProviderGateway(
            budgetProps,
            providerProps,
            gate,
            new MockExtractionProvider(objectMapper, providerProps),
            new MockEmbeddingProvider(),
            new OpenAiHttpProvider(objectMapper, budgetProps, providerProps, costEstimator)
        );
    }

    @PreDestroy
    public void close() {
        openAiHttpProvider.closeClient();
    }

    @Override
    public AiExecutionTier selectExtractionTier(boolean stage1Eligible, boolean complexFallbackRequested) {
        if (!stage1Eligible) {
            return AiExecutionTier.LEVEL_0_DETERMINISTIC_RULES;
        }
        if (complexFallbackRequested && providerProps.level3FallbackEnabled()) {
            return AiExecutionTier.LEVEL_3_STRONGER_FALLBACK_AI;
        }
        return AiExecutionTier.LEVEL_2_COST_EFFICIENT_AI;
    }

    @Override
    public String activeProviderId() {
        return budgetProps.providerMode();
    }

    @Override
    public String activeExtractionModelVersion(AiExecutionTier tier) {
        if ("mock".equals(budgetProps.providerMode())) {
            return MockExtractionProvider.MODEL_VERSION;
        }
        if (tier == AiExecutionTier.LEVEL_3_STRONGER_FALLBACK_AI) {
            return providerProps.level3Model();
        }
        return budgetProps.extractionModel();
    }

    @Override
    public String activeEmbeddingModelSpace() {
        if ("mock".equals(budgetProps.providerMode())) {
            return MockEmbeddingProvider.modelSpaceForDimensions(budgetProps.embeddingDimensions());
        }
        return OpenAiHttpProvider.modelSpaceFor(
            budgetProps.embeddingModel(),
            budgetProps.embeddingDimensions()
        );
    }

    @Override
    public boolean isPaidDispatchConfigured() {
        return "openai".equals(budgetProps.providerMode()) && budgetProps.paidDispatchEnabled();
    }

    public AiDispatchGate.GateDecision previewExtractionGate(ExtractionRequest request) {
        boolean stage1Eligible = request != null && request.stage1Eligible();
        boolean complexRequested = request != null && request.complexFallbackRequested();
        AiExecutionTier tier = selectExtractionTier(stage1Eligible, complexRequested);
        String modelVersion = activeExtractionModelVersion(tier);
        return dispatchGate.admitExtraction(request, tier, () ->
            openAiHttpProvider.prepareExtractionWirePayload(request, modelVersion)
        );
    }

    @Override
    public ExtractionResponse extract(ExtractionRequest request) {
        boolean stage1Eligible = request != null && request.stage1Eligible();
        boolean complexRequested = request != null && request.complexFallbackRequested();
        AiExecutionTier tier = selectExtractionTier(stage1Eligible, complexRequested);
        String modelVersion = activeExtractionModelVersion(tier);

        AtomicReference<String> preparedWireRef = new AtomicReference<>();
        AiDispatchGate.GateDecision decision = dispatchGate.admitExtraction(request, tier, () -> {
            String payload = openAiHttpProvider.prepareExtractionWirePayload(request, modelVersion);
            preparedWireRef.set(payload);
            return payload;
        });
        if (!decision.allowed()) {
            return ExtractionResponse.gateDenied(
                decision.safeErrorCode(),
                tier,
                activeProviderId(),
                modelVersion
            );
        }

        if (decision.route() == AiDispatchGate.DispatchRoute.MOCK) {
            return mockExtractionProvider.extract(request, tier);
        }

        String apiKey = dispatchGate.resolveApiKeyOrNull();
        if (apiKey == null) {
            return ExtractionResponse.gateDenied(
                "OPENAI_API_KEY_INVALID",
                tier,
                activeProviderId(),
                modelVersion
            );
        }
        return openAiHttpProvider.extract(
            request,
            preparedWireRef.get(),
            tier,
            modelVersion,
            apiKey,
            decision
        );
    }

    @Override
    public EmbeddingResponse embed(EmbeddingRequest request) {
        String activeModelSpace = activeEmbeddingModelSpace();
        String requestedSpace = request != null && request.requestedModelSpace() != null
            ? request.requestedModelSpace()
            : activeModelSpace;

        AtomicReference<String> preparedWireRef = new AtomicReference<>();
        AiDispatchGate.GateDecision decision = dispatchGate.admitEmbedding(request, activeModelSpace, () -> {
            String payload = openAiHttpProvider.prepareEmbeddingWirePayload(
                request,
                budgetProps.embeddingModel()
            );
            preparedWireRef.set(payload);
            return payload;
        });
        if (!decision.allowed()) {
            return EmbeddingResponse.gateDenied(decision.safeErrorCode(), requestedSpace, activeProviderId());
        }

        if (decision.route() == AiDispatchGate.DispatchRoute.MOCK) {
            return mockEmbeddingProvider.embed(request);
        }

        String apiKey = dispatchGate.resolveApiKeyOrNull();
        if (apiKey == null) {
            return EmbeddingResponse.gateDenied(
                "OPENAI_API_KEY_INVALID",
                activeModelSpace,
                activeProviderId()
            );
        }
        return openAiHttpProvider.embed(request, preparedWireRef.get(), apiKey, decision);
    }
}
