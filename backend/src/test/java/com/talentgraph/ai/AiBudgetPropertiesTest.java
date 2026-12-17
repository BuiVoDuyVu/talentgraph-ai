package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.talentgraph.ai.aiusage.config.AiBudgetProperties;
import com.talentgraph.ai.aiusage.config.AiBudgetProperties.BudgetAlertLevel;
import com.talentgraph.ai.shared.config.AppProperties;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class AiBudgetPropertiesTest {

    @EnableConfigurationProperties({ AiBudgetProperties.class, AppProperties.class })
    static class Config {}

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(Config.class)
        .withPropertyValues("app.cors.allowed-origins=http://localhost:5173");

    @Test
    void startsWithMockAndBoundedUsd20Budget() {
        runner.run(context -> {
            var budget = context.getBean(AiBudgetProperties.class);
            assertThat(budget.providerMode()).isEqualTo("mock");
            assertThat(budget.paidDispatchEnabled()).isFalse();
            assertThat(budget.lifetimeCapUsd().toPlainString()).isEqualTo("20.000000");
            assertThat(budget.extractionModel()).isEqualTo("gpt-4o-mini");
            assertThat(budget.embeddingModel()).isEqualTo("text-embedding-3-small");
            assertThat(budget.embeddingDimensions()).isEqualTo(1536);
        });
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "app.ai.lifetime-cap-usd=10.000000",
            "app.ai.lifetime-cap-usd=15.000000",
            "app.ai.lifetime-cap-usd=20.000000",
        }
    )
    void acceptsValidCapsUpToUsd20(String property) {
        runner
            .withPropertyValues(property)
            .run(context -> {
                assertThat(context).hasNotFailed();
                var budget = context.getBean(AiBudgetProperties.class);
                assertThat(budget.lifetimeCapUsd()).isPositive();
                assertThat(budget.lifetimeCapUsd()).isLessThanOrEqualTo(
                    AiBudgetProperties.MAX_LIFETIME_CAP_USD
                );
            });
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "app.ai.lifetime-cap-usd=20.000001",
            "app.ai.lifetime-cap-usd=19.0000001",
            "app.ai.lifetime-cap-usd=0",
            "app.ai.lifetime-cap-usd=-1",
            "app.ai.provider-mode=unknown",
            "app.ai.paid-dispatch-enabled=true",
            "app.ai.embedding-dimensions=-1",
            "app.ai.embedding-dimensions=0",
            "app.ai.embedding-dimensions=4097",
            "app.cors.allowed-origins=http://localhost:5173,https://*.example",
        }
    )
    void rejectsUnsafeConfigurationDuringBinding(String property) {
        String[] setting = property.split("=", 2);
        Binder binder = new Binder(new MapConfigurationPropertySource(Map.of(setting[0], setting[1])));
        boolean cors = setting[0].startsWith("app.cors.");
        Class<?> type = cors ? AppProperties.class : AiBudgetProperties.class;
        assertThatThrownBy(() -> binder.bind(cors ? "app.cors" : "app.ai", type)).isInstanceOf(
            BindException.class
        );
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 4096 })
    void acceptsInclusiveEmbeddingDimensionBounds(int dimensions) {
        runner
            .withPropertyValues("app.ai.embedding-dimensions=" + dimensions)
            .run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context.getBean(AiBudgetProperties.class).embeddingDimensions()).isEqualTo(
                    dimensions
                );
            });
    }

    @ParameterizedTest
    @CsvSource(
        {
            "0.000000,NONE,false",
            "4.999999,NONE,false",
            "5.000000,ALERT_25,false",
            "9.999999,ALERT_25,false",
            "10.000000,ALERT_50,false",
            "14.999999,ALERT_50,false",
            "15.000000,ALERT_75,false",
            "17.999999,ALERT_75,false",
            "18.000000,ALERT_90,false",
            "19.999999,ALERT_90,false",
            "20.000000,HARD_STOP_100,true",
            "20.000001,HARD_STOP_100,true",
        }
    )
    void evaluatesDeterministicAlertThresholdsAndHardStop(
        String exposureUsd,
        BudgetAlertLevel expectedLevel,
        boolean expectedHardStop
    ) {
        var budget = new AiBudgetProperties(
            "mock",
            false,
            new BigDecimal("20.000000"),
            "gpt-4o-mini",
            "text-embedding-3-small",
            1536
        );
        BigDecimal exposure = new BigDecimal(exposureUsd);
        assertThat(budget.evaluateAlertLevel(exposure)).isEqualTo(expectedLevel);
        assertThat(budget.isHardStopReached(exposure)).isEqualTo(expectedHardStop);
    }

    @Test
    void evaluatesThresholdsProportionallyForLowerConfiguredCapAndRejectsNegativeExposure() {
        var budget = new AiBudgetProperties(
            "mock",
            false,
            new BigDecimal("10.000000"),
            "gpt-4o-mini",
            "text-embedding-3-small",
            1536
        );
        assertThat(budget.evaluateAlertLevel(new BigDecimal("2.499999"))).isEqualTo(BudgetAlertLevel.NONE);
        assertThat(budget.evaluateAlertLevel(new BigDecimal("2.500000"))).isEqualTo(
            BudgetAlertLevel.ALERT_25
        );
        assertThat(budget.evaluateAlertLevel(new BigDecimal("9.000000"))).isEqualTo(
            BudgetAlertLevel.ALERT_90
        );
        assertThat(budget.evaluateAlertLevel(new BigDecimal("10.000000"))).isEqualTo(
            BudgetAlertLevel.HARD_STOP_100
        );
        assertThatThrownBy(() -> budget.evaluateAlertLevel(new BigDecimal("-0.000001"))).isInstanceOf(
            IllegalArgumentException.class
        );
        assertThatThrownBy(() -> budget.evaluateAlertLevel(null)).isInstanceOf(
            IllegalArgumentException.class
        );
    }
}
