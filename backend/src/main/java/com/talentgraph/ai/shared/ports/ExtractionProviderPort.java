package com.talentgraph.ai.shared.ports;

import java.math.BigDecimal;

/**
 * Boundary port between Resumes (Stage 2 extraction consumer) and AI Usage (provider gateway).
 * Preserves the strict acyclic 7-module monolith DAG while enforcing Stage 1 eligibility and
 * synthetic provenance gating before any provider execution.
 */
public interface ExtractionProviderPort {
    record ExtractionRequest(
        String redactedWindowText,
        int baseOffsetCp,
        String schemaVersion,
        String promptVersion,
        int maxOutputTokens,
        boolean stage1Eligible,
        boolean syntheticProvenanceVerified,
        boolean complexFallbackRequested,
        String operationKey
    ) {
        public static final int MAX_ALLOWED_OUTPUT_TOKENS = 2048;
        public static final int MIN_ALLOWED_OUTPUT_TOKENS = 64;
        public static final int MAX_VERSION_CODE_POINTS = 200;

        public ExtractionRequest {
            if (baseOffsetCp < 0) {
                throw new IllegalArgumentException("baseOffsetCp must be non-negative");
            }
            if (
                schemaVersion == null ||
                schemaVersion.isBlank() ||
                schemaVersion.codePointCount(0, schemaVersion.length()) > MAX_VERSION_CODE_POINTS
            ) {
                throw new IllegalArgumentException(
                    "schemaVersion must be non-blank and at most " + MAX_VERSION_CODE_POINTS + " code points"
                );
            }
            if (
                promptVersion == null ||
                promptVersion.isBlank() ||
                promptVersion.codePointCount(0, promptVersion.length()) > MAX_VERSION_CODE_POINTS
            ) {
                throw new IllegalArgumentException(
                    "promptVersion must be non-blank and at most " + MAX_VERSION_CODE_POINTS + " code points"
                );
            }
            if (maxOutputTokens < MIN_ALLOWED_OUTPUT_TOKENS || maxOutputTokens > MAX_ALLOWED_OUTPUT_TOKENS) {
                throw new IllegalArgumentException(
                    "maxOutputTokens must be between " +
                        MIN_ALLOWED_OUTPUT_TOKENS +
                        " and " +
                        MAX_ALLOWED_OUTPUT_TOKENS
                );
            }
        }
    }

    record ExtractionResponse(
        boolean success,
        boolean retryEligible,
        boolean gateDenied,
        String safeErrorCode,
        String rawModelJson,
        AiExecutionTier executionTier,
        String providerId,
        String modelVersion,
        int inputTokens,
        int outputTokens,
        BigDecimal estimatedCostUsd,
        BigDecimal actualCostUsd,
        boolean costUncertain,
        String billingRef
    ) {
        private static final BigDecimal ZERO_USD = new BigDecimal("0.000000");

        public static ExtractionResponse success(
            String rawModelJson,
            AiExecutionTier executionTier,
            String providerId,
            String modelVersion,
            int inputTokens,
            int outputTokens,
            BigDecimal estimatedCostUsd,
            BigDecimal actualCostUsd,
            boolean costUncertain,
            String billingRef
        ) {
            return new ExtractionResponse(
                true,
                false,
                false,
                null,
                rawModelJson,
                executionTier,
                providerId,
                modelVersion,
                Math.max(0, inputTokens),
                Math.max(0, outputTokens),
                estimatedCostUsd != null ? estimatedCostUsd : ZERO_USD,
                actualCostUsd,
                costUncertain,
                billingRef
            );
        }

        public static ExtractionResponse gateDenied(
            String safeErrorCode,
            AiExecutionTier executionTier,
            String providerId,
            String modelVersion
        ) {
            return new ExtractionResponse(
                false,
                false,
                true,
                safeErrorCode,
                null,
                executionTier,
                providerId,
                modelVersion,
                0,
                0,
                ZERO_USD,
                ZERO_USD,
                false,
                null
            );
        }

        public static ExtractionResponse transientFailure(
            String safeErrorCode,
            AiExecutionTier executionTier,
            String providerId,
            String modelVersion,
            BigDecimal estimatedCostUsd,
            boolean costUncertain
        ) {
            return new ExtractionResponse(
                false,
                true,
                false,
                safeErrorCode,
                null,
                executionTier,
                providerId,
                modelVersion,
                0,
                0,
                estimatedCostUsd != null ? estimatedCostUsd : ZERO_USD,
                costUncertain ? null : ZERO_USD,
                costUncertain,
                null
            );
        }

        public static ExtractionResponse permanentFailure(
            String safeErrorCode,
            AiExecutionTier executionTier,
            String providerId,
            String modelVersion,
            BigDecimal estimatedCostUsd,
            boolean costUncertain,
            String billingRef
        ) {
            return new ExtractionResponse(
                false,
                false,
                false,
                safeErrorCode,
                null,
                executionTier,
                providerId,
                modelVersion,
                0,
                0,
                estimatedCostUsd != null ? estimatedCostUsd : ZERO_USD,
                costUncertain ? null : ZERO_USD,
                costUncertain,
                billingRef
            );
        }
    }

    ExtractionResponse extract(ExtractionRequest request);
}
