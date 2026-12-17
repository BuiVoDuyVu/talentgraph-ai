package com.talentgraph.ai.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class EmbeddingPropertiesTest {

    @EnableConfigurationProperties(EmbeddingProperties.class)
    static class Config {}

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(
        Config.class
    );

    @Test
    void bindsDefaultScheduleWithoutExplicitSettings() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            var properties = context.getBean(EmbeddingProperties.class);
            assertThat(properties.schedulerEnabled()).isTrue();
            assertThat(properties.pollIntervalMs()).isEqualTo(5_000L);
            assertThat(properties.batchSize()).isEqualTo(10);
        });
    }

    @Test
    void acceptsInclusivePolicyBoundaries() {
        assertThat(new EmbeddingProperties(true, 500, 1).pollIntervalMs()).isEqualTo(500L);
        assertThat(new EmbeddingProperties(false, 500, 50).batchSize()).isEqualTo(50);
    }

    @ParameterizedTest
    @ValueSource(longs = { -1, 0, 499 })
    void rejectsTooShortAnIntervalEvenIfSchedulingIsDisabled(long interval) {
        assertThatIllegalArgumentException()
            .isThrownBy(() -> new EmbeddingProperties(false, interval, 10))
            .withMessage("Embedding poll interval must be at least 500 ms");
    }

    @ParameterizedTest
    @ValueSource(ints = { -1, 0, 51 })
    void rejectsOutOfRangeBatchSizes(int invalid) {
        assertThatIllegalArgumentException().isThrownBy(() -> new EmbeddingProperties(true, 500, invalid));
    }
}
