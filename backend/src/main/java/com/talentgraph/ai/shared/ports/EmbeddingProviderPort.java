package com.talentgraph.ai.shared.ports;

import java.math.BigDecimal;
import java.util.Arrays;

/**
 * Boundary port between Discovery (embedding materialization & query embedding) and AI Usage.
 * Enforces explicit model-space identity (never silently substituting a different vector space),
 * synthetic provenance verification, and finite non-zero L2-normalized vector invariants.
 */
public interface EmbeddingProviderPort {
    record EmbeddingRequest(
        String redactedCanonicalText,
        String requestedModelSpace,
        int expectedDimensions,
        boolean stage1Eligible,
        boolean syntheticProvenanceVerified,
        String operationKey
    ) {
        public EmbeddingRequest {
            if (expectedDimensions <= 0 || expectedDimensions > 4096) {
                throw new IllegalArgumentException("expectedDimensions must be in [1, 4096]");
            }
        }
    }

    final class EmbeddingResponse {

        private static final BigDecimal ZERO_USD = new BigDecimal("0.000000");

        private final boolean success;
        private final boolean retryEligible;
        private final boolean gateDenied;
        private final String safeErrorCode;
        private final float[] vector;
        private final String modelSpace;
        private final String providerId;
        private final int inputTokens;
        private final BigDecimal estimatedCostUsd;
        private final BigDecimal actualCostUsd;
        private final boolean costUncertain;
        private final String billingRef;

        private EmbeddingResponse(
            boolean success,
            boolean retryEligible,
            boolean gateDenied,
            String safeErrorCode,
            float[] vector,
            String modelSpace,
            String providerId,
            int inputTokens,
            BigDecimal estimatedCostUsd,
            BigDecimal actualCostUsd,
            boolean costUncertain,
            String billingRef
        ) {
            this.success = success;
            this.retryEligible = retryEligible;
            this.gateDenied = gateDenied;
            this.safeErrorCode = safeErrorCode;
            this.vector = vector == null ? null : Arrays.copyOf(vector, vector.length);
            this.modelSpace = modelSpace;
            this.providerId = providerId;
            this.inputTokens = Math.max(0, inputTokens);
            this.estimatedCostUsd = estimatedCostUsd != null ? estimatedCostUsd : ZERO_USD;
            this.actualCostUsd = actualCostUsd;
            this.costUncertain = costUncertain;
            this.billingRef = billingRef;
        }

        public static EmbeddingResponse success(
            float[] vector,
            String modelSpace,
            String providerId,
            int inputTokens,
            BigDecimal estimatedCostUsd,
            BigDecimal actualCostUsd,
            boolean costUncertain,
            String billingRef
        ) {
            return new EmbeddingResponse(
                true,
                false,
                false,
                null,
                vector,
                modelSpace,
                providerId,
                inputTokens,
                estimatedCostUsd,
                actualCostUsd,
                costUncertain,
                billingRef
            );
        }

        public static EmbeddingResponse gateDenied(
            String safeErrorCode,
            String modelSpace,
            String providerId
        ) {
            return new EmbeddingResponse(
                false,
                false,
                true,
                safeErrorCode,
                null,
                modelSpace,
                providerId,
                0,
                ZERO_USD,
                ZERO_USD,
                false,
                null
            );
        }

        public static EmbeddingResponse transientFailure(
            String safeErrorCode,
            String modelSpace,
            String providerId,
            BigDecimal estimatedCostUsd,
            boolean costUncertain
        ) {
            return new EmbeddingResponse(
                false,
                true,
                false,
                safeErrorCode,
                null,
                modelSpace,
                providerId,
                0,
                estimatedCostUsd,
                costUncertain ? null : ZERO_USD,
                costUncertain,
                null
            );
        }

        public static EmbeddingResponse permanentFailure(
            String safeErrorCode,
            String modelSpace,
            String providerId,
            BigDecimal estimatedCostUsd,
            boolean costUncertain,
            String billingRef
        ) {
            return new EmbeddingResponse(
                false,
                false,
                false,
                safeErrorCode,
                null,
                modelSpace,
                providerId,
                0,
                estimatedCostUsd,
                costUncertain ? null : ZERO_USD,
                costUncertain,
                billingRef
            );
        }

        public boolean success() {
            return success;
        }

        public boolean retryEligible() {
            return retryEligible;
        }

        public boolean gateDenied() {
            return gateDenied;
        }

        public String safeErrorCode() {
            return safeErrorCode;
        }

        public float[] vector() {
            return vector == null ? null : Arrays.copyOf(vector, vector.length);
        }

        public String modelSpace() {
            return modelSpace;
        }

        public String providerId() {
            return providerId;
        }

        public int inputTokens() {
            return inputTokens;
        }

        public BigDecimal estimatedCostUsd() {
            return estimatedCostUsd;
        }

        public BigDecimal actualCostUsd() {
            return actualCostUsd;
        }

        public boolean costUncertain() {
            return costUncertain;
        }

        public String billingRef() {
            return billingRef;
        }
    }

    EmbeddingResponse embed(EmbeddingRequest request);
}
