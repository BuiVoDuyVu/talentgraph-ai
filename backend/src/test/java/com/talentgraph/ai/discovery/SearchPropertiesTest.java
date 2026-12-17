package com.talentgraph.ai.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mock.env.MockEnvironment;

class SearchPropertiesTest {

    @EnableConfigurationProperties(SearchProperties.class)
    static class BindingConfig {}

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(
        BindingConfig.class
    );

    @Test
    void bindsDefaultHybridPoolSizeOf100() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(SearchProperties.class).hybridPoolSize()).isEqualTo(100);
        });
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 50, 100, 1000 })
    void bindsConfiguredBoundsWithinRange(int poolSize) {
        runner
            .withPropertyValues("app.search.hybrid-pool-size=" + poolSize)
            .run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context.getBean(SearchProperties.class).hybridPoolSize()).isEqualTo(poolSize);
            });
    }

    @ParameterizedTest
    @ValueSource(ints = { -1, 0, 1001 })
    void rejectsOutOfRangeHybridPoolSizes(int invalid) {
        assertThatIllegalArgumentException().isThrownBy(() -> new SearchProperties(invalid));
        var env = new MockEnvironment().withProperty(
            "app.search.hybrid-pool-size",
            Integer.toString(invalid)
        );
        assertThatThrownBy(() -> Binder.get(env).bind("app.search", SearchProperties.class)).isInstanceOf(
            BindException.class
        );
    }
}
