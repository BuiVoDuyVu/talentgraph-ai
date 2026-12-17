package com.talentgraph.ai.shared.ports;

/**
 * Exposes deterministic ADR-015 tier selection and active provider/model-space identity
 * without leaking AI Usage internals across module boundaries.
 */
public interface AiModelRouterPort {
    AiExecutionTier selectExtractionTier(boolean stage1Eligible, boolean complexFallbackRequested);

    String activeProviderId();

    String activeExtractionModelVersion(AiExecutionTier tier);

    String activeEmbeddingModelSpace();

    int activeEmbeddingDimensions();

    boolean isPaidDispatchConfigured();
}
