package com.talentgraph.ai.aiusage.provider;

import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingRequest;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Package-private deterministic local mock embedding provider implementing the exact TG-007 algorithm:
 * tokenize normalized non-empty input on Unicode whitespace, SHA-256 each token, increment unsigned
 * bucket {@code (first 4 bytes big-endian modulo dimensions)}, L2-normalize in double precision, and
 * reject empty or degenerate vectors.
 */
@Component
class MockEmbeddingProvider {

    static final String PROVIDER_ID = "mock";
    static final String MODEL_NAME = "hash-1536";
    static final String PREPROCESS_VERSION = "v1";

    static String modelSpaceForDimensions(int dimensions) {
        return PROVIDER_ID + ":" + MODEL_NAME + ":" + PREPROCESS_VERSION + ":" + dimensions;
    }

    EmbeddingResponse embed(EmbeddingRequest request) {
        int dimensions = request.expectedDimensions();
        String modelSpace = modelSpaceForDimensions(dimensions);
        List<String> tokens = tokenizeUnicodeWhitespace(request.redactedCanonicalText());
        if (tokens.isEmpty()) {
            return EmbeddingResponse.permanentFailure(
                "EMPTY_EMBEDDING_INPUT",
                modelSpace,
                PROVIDER_ID,
                AiCostEstimator.ZERO_USD,
                false,
                null
            );
        }

        double[] accum = new double[dimensions];
        MessageDigest sha256 = newSha256();
        for (String token : tokens) {
            sha256.reset();
            byte[] digest = sha256.digest(token.getBytes(StandardCharsets.UTF_8));
            long unsigned32 =
                ((long) (digest[0] & 0xFF) << 24) |
                ((long) (digest[1] & 0xFF) << 16) |
                ((long) (digest[2] & 0xFF) << 8) |
                ((long) (digest[3] & 0xFF));
            int bucket = (int) (unsigned32 % dimensions);
            accum[bucket] += 1.0d;
        }

        double sumSquares = 0.0d;
        for (double v : accum) {
            sumSquares += v * v;
        }
        double norm = Math.sqrt(sumSquares);
        if (!Double.isFinite(norm) || norm <= 0.0d) {
            return EmbeddingResponse.permanentFailure(
                "DEGENERATE_EMBEDDING_VECTOR",
                modelSpace,
                PROVIDER_ID,
                AiCostEstimator.ZERO_USD,
                false,
                null
            );
        }

        float[] vector = new float[dimensions];
        double floatSumSquares = 0.0d;
        for (int i = 0; i < dimensions; i++) {
            float val = (float) (accum[i] / norm);
            if (!Float.isFinite(val)) {
                return EmbeddingResponse.permanentFailure(
                    "NON_FINITE_EMBEDDING_VALUE",
                    modelSpace,
                    PROVIDER_ID,
                    AiCostEstimator.ZERO_USD,
                    false,
                    null
                );
            }
            vector[i] = val;
            floatSumSquares += (double) val * (double) val;
        }
        if (!Double.isFinite(floatSumSquares) || floatSumSquares <= 0.0d) {
            return EmbeddingResponse.permanentFailure(
                "DEGENERATE_EMBEDDING_VECTOR",
                modelSpace,
                PROVIDER_ID,
                AiCostEstimator.ZERO_USD,
                false,
                null
            );
        }

        return EmbeddingResponse.success(
            vector,
            modelSpace,
            PROVIDER_ID,
            tokens.size(),
            AiCostEstimator.ZERO_USD,
            AiCostEstimator.ZERO_USD,
            false,
            null
        );
    }

    private List<String> tokenizeUnicodeWhitespace(String input) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        int len = input.length();
        int i = 0;
        while (i < len) {
            while (i < len && Character.isWhitespace(input.codePointAt(i))) {
                i += Character.charCount(input.codePointAt(i));
            }
            int start = i;
            while (i < len && !Character.isWhitespace(input.codePointAt(i))) {
                i += Character.charCount(input.codePointAt(i));
            }
            if (i > start) {
                tokens.add(input.substring(start, i));
            }
        }
        return tokens;
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
