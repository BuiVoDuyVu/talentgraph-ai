package com.talentgraph.ai.aiusage.provider;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;

/**
 * Exact micro-USD cost estimator implementing the TG-007 worst-case reservation formula:
 * {@code ceiling_to_1e-6((maxInputTokens * inputRate + maxOutputTokens * outputRate) * (1 + taxFeeBuffer))}.
 * Uses exact {@link BigDecimal} arithmetic with {@link RoundingMode#CEILING} to guarantee zero
 * floating-point under-reservation drift.
 */
@Component
public class AiCostEstimator {

    public static final int MICRO_USD_SCALE = 6;
    public static final BigDecimal ZERO_USD = new BigDecimal("0.000000");
    private static final BigDecimal MAX_TAX_FEE_BUFFER = new BigDecimal("0.50");
    private static final int CHAT_FRAMING_OVERHEAD_TOKENS = 128;

    public BigDecimal estimateWorstCaseUsd(
        int maxInputTokens,
        BigDecimal inputRateUsd,
        int maxOutputTokens,
        BigDecimal outputRateUsd,
        BigDecimal taxFeeBufferRatio
    ) {
        return computeBufferedCeilingUsd(
            maxInputTokens,
            inputRateUsd,
            maxOutputTokens,
            outputRateUsd,
            taxFeeBufferRatio
        );
    }

    public BigDecimal computeActualSettledUsd(
        int actualInputTokens,
        BigDecimal inputRateUsd,
        int actualOutputTokens,
        BigDecimal outputRateUsd,
        BigDecimal taxFeeBufferRatio
    ) {
        return computeBufferedCeilingUsd(
            actualInputTokens,
            inputRateUsd,
            actualOutputTokens,
            outputRateUsd,
            taxFeeBufferRatio
        );
    }

    /**
     * Conservative byte-level BPE upper bound over all prompt/schema/input components plus chat
     * framing overhead. Because byte-level BPE encodes every UTF-8 byte into at most one token,
     * {@code utf8Bytes + framingOverhead >= actualPromptTokens} holds strictly for worst-case holds.
     */
    public int conservativeInputTokenBound(String... parts) {
        long totalBytes = CHAT_FRAMING_OVERHEAD_TOKENS;
        if (parts != null) {
            for (String part : parts) {
                if (part != null && !part.isEmpty()) {
                    totalBytes += part.getBytes(StandardCharsets.UTF_8).length;
                    if (totalBytes > Integer.MAX_VALUE) {
                        throw new IllegalArgumentException("Input payload exceeds conservative token bound");
                    }
                }
            }
        }
        return (int) totalBytes;
    }

    private BigDecimal computeBufferedCeilingUsd(
        int inputTokens,
        BigDecimal inputRateUsd,
        int outputTokens,
        BigDecimal outputRateUsd,
        BigDecimal taxFeeBufferRatio
    ) {
        if (inputTokens < 0) {
            throw new IllegalArgumentException("inputTokens must be non-negative");
        }
        if (outputTokens < 0) {
            throw new IllegalArgumentException("outputTokens must be non-negative");
        }
        if (inputRateUsd == null || inputRateUsd.signum() < 0) {
            throw new IllegalArgumentException("Verified non-negative inputRateUsd is required");
        }
        if (outputRateUsd == null || outputRateUsd.signum() < 0) {
            throw new IllegalArgumentException("Verified non-negative outputRateUsd is required");
        }
        if (
            taxFeeBufferRatio == null ||
            taxFeeBufferRatio.signum() < 0 ||
            taxFeeBufferRatio.compareTo(MAX_TAX_FEE_BUFFER) > 0
        ) {
            throw new IllegalArgumentException("taxFeeBufferRatio must be in [0.00, 0.50]");
        }
        BigDecimal rawCost = inputRateUsd
            .multiply(BigDecimal.valueOf(inputTokens))
            .add(outputRateUsd.multiply(BigDecimal.valueOf(outputTokens)));
        BigDecimal buffered = rawCost.multiply(BigDecimal.ONE.add(taxFeeBufferRatio));
        return buffered.setScale(MICRO_USD_SCALE, RoundingMode.CEILING);
    }
}
