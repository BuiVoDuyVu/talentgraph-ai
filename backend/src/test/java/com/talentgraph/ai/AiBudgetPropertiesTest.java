package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentgraph.ai.aiusage.config.AiBudgetProperties;
import com.talentgraph.ai.shared.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class AiBudgetPropertiesTest {
    @EnableConfigurationProperties({AiBudgetProperties.class, AppProperties.class})
    static class Config {}

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Config.class)
            .withPropertyValues("app.cors.allowed-origins=http://localhost:5173");

    @Test
    void startsWithMockAndBoundedBudget() {
        runner.run(context -> {
            var budget = context.getBean(AiBudgetProperties.class);
            assertThat(budget.providerMode()).isEqualTo("mock");
            assertThat(budget.paidDispatchEnabled()).isFalse();
            assertThat(budget.lifetimeCapUsd().toPlainString()).isEqualTo("10.000000");
            assertThat(budget.extractionModel()).isEqualTo("gpt-4o-mini");
            assertThat(budget.embeddingModel()).isEqualTo("text-embedding-3-small");
            assertThat(budget.embeddingDimensions()).isEqualTo(1536);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"app.ai.lifetime-cap-usd=10.000001", "app.ai.lifetime-cap-usd=0",
            "app.ai.lifetime-cap-usd=-1", "app.ai.provider-mode=unknown", "app.ai.paid-dispatch-enabled=true",
            "app.cors.allowed-origins=http://localhost:5173,https://*.example"})
    void rejectsUnsafeConfigurationAtStartup(String property) {
        runner.withPropertyValues(property).run(context -> assertThat(context).hasFailed());
    }
}
