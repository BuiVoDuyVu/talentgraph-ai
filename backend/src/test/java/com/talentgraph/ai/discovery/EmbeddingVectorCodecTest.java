package com.talentgraph.ai.discovery;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingResponse;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class EmbeddingVectorCodecTest {

    private static final String SPACE = "mock:hash-1536:v1:1536";

    @Test
    void supportsTheDefaultModelDimensions() {
        float[] coordinates = new float[1536];
        coordinates[0] = 1.0f;
        String encoded = EmbeddingVectorCodec.encode(response(coordinates, SPACE), SPACE, 1536).orElseThrow();
        assertThat(encoded).startsWith("[1.0,0.0,").endsWith(",0.0]");
        assertThat(encoded.split(",")).hasSize(1536);
    }

    @Test
    void formatsFiniteFloatsIndependentlyOfLocale() {
        Locale previous = Locale.getDefault(Locale.Category.FORMAT);
        Locale.setDefault(Locale.Category.FORMAT, Locale.FRANCE);
        try {
            assertThat(
                EmbeddingVectorCodec.encode(response(new float[] { -0.5f, 0.25f }, SPACE), SPACE, 2)
            ).contains("[-0.5,0.25]");
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, previous);
        }
    }

    @ParameterizedTest
    @MethodSource("invalidResponses")
    void rejectsUnusableProviderOutputs(EmbeddingResponse response) {
        assertThat(EmbeddingVectorCodec.encode(response, SPACE, 2)).isEmpty();
    }

    private static Stream<Arguments> invalidResponses() {
        return Stream.of(
            Arguments.of((EmbeddingResponse) null),
            Arguments.of(EmbeddingResponse.gateDenied("NOT_AVAILABLE", SPACE, "mock")),
            Arguments.of(response(null, SPACE)),
            Arguments.of(response(new float[0], SPACE)),
            Arguments.of(response(new float[] { 1.0f }, SPACE)),
            Arguments.of(response(new float[] { 1.0f, 0.0f }, "other:space:v1:2")),
            Arguments.of(response(new float[] { 1.0f, 0.0f }, null)),
            Arguments.of(response(new float[] { Float.NaN, 1.0f }, SPACE)),
            Arguments.of(response(new float[] { Float.POSITIVE_INFINITY, 1.0f }, SPACE)),
            Arguments.of(response(new float[] { Float.NEGATIVE_INFINITY, 1.0f }, SPACE)),
            Arguments.of(response(new float[] { -0.0f, 0.0f }, SPACE)),
            Arguments.of(response(new float[] { Float.MIN_VALUE, -Float.MIN_VALUE }, SPACE)),
            Arguments.of(response(new float[] { 1e20f, 0.0f }, SPACE)),
            Arguments.of(response(new float[] { Float.MAX_VALUE, 0.0f }, SPACE)),
            Arguments.of(response(new float[] { 1.5e19f, 1.5e19f }, SPACE)),
            Arguments.of(response(new float[] { 1e-23f, 0.0f }, SPACE))
        );
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 4097 })
    void rejectsOutOfRangeDimensionsEvenWhenTheOutputLengthMatches(int dimensions) {
        float[] coordinates = new float[dimensions];
        if (dimensions > 0) coordinates[0] = 1.0f;
        assertThat(EmbeddingVectorCodec.encode(response(coordinates, SPACE), SPACE, dimensions)).isEmpty();
    }

    private static EmbeddingResponse response(float[] coordinates, String space) {
        return EmbeddingResponse.success(
            coordinates,
            space,
            "mock",
            0,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            false,
            null
        );
    }
}
