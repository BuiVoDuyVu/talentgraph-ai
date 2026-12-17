package com.talentgraph.ai.discovery;

import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingResponse;
import java.util.Optional;
import java.util.StringJoiner;

final class EmbeddingVectorCodec {

    private EmbeddingVectorCodec() {}

    static Optional<String> encode(EmbeddingResponse response, String modelSpace, int dimensions) {
        if (
            response == null ||
            !response.success() ||
            modelSpace == null ||
            !modelSpace.equals(response.modelSpace())
        ) {
            return Optional.empty();
        }
        float[] vector = response.vector();
        if (
            dimensions < 1 ||
            dimensions > 4096 ||
            vector == null ||
            vector.length != dimensions ||
            !validNorm(vector)
        ) {
            return Optional.empty();
        }
        StringJoiner values = new StringJoiner(",", "[", "]");
        for (float component : vector) values.add(Float.toString(component));
        return Optional.of(values.toString());
    }

    private static boolean validNorm(float[] vector) {
        double sumSquares = 0.0d;
        float floatSquares = 0.0f;
        for (float component : vector) {
            if (!Float.isFinite(component)) return false;
            sumSquares += (double) component * component;
            floatSquares += component * component;
        }
        double norm = Math.sqrt(sumSquares);
        // Cosine distance also uses float32 accumulation, which must neither overflow nor underflow.
        return (
            Double.isFinite(sumSquares) &&
            sumSquares > 0.0d &&
            Double.isFinite(norm) &&
            norm > 0.0d &&
            Float.isFinite(floatSquares) &&
            floatSquares > 0.0f
        );
    }
}
