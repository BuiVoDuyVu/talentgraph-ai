package com.talentgraph.ai.aiusage.config;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.ai")
public record AiBudgetProperties(
        @DefaultValue("mock") String providerMode,
        @DefaultValue("false") boolean paidDispatchEnabled,
        @DefaultValue("10.000000") BigDecimal lifetimeCapUsd,
        @DefaultValue("gpt-4o-mini") String extractionModel,
        @DefaultValue("text-embedding-3-small") String embeddingModel,
        @DefaultValue("1536") int embeddingDimensions) {
    public AiBudgetProperties {
        if (!"mock".equals(providerMode) && !"openai".equals(providerMode)) {
            throw new IllegalArgumentException("Unsupported AI provider mode");
        }
        if ("mock".equals(providerMode) && paidDispatchEnabled) {
            throw new IllegalArgumentException("Mock mode requires paid dispatch to be disabled");
        }
        if (lifetimeCapUsd == null || lifetimeCapUsd.signum() <= 0 || lifetimeCapUsd.compareTo(BigDecimal.TEN) > 0) {
            throw new IllegalArgumentException("Lifetime cap must be positive and at most USD 10");
        }
    }
}
