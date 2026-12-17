package com.talentgraph.ai.aiusage.config;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.ai")
public record AiBudgetProperties(
    @DefaultValue("mock") String providerMode,
    @DefaultValue("false") boolean paidDispatchEnabled,
    @DefaultValue("20.000000") BigDecimal lifetimeCapUsd,
    @DefaultValue("gpt-4o-mini") String extractionModel,
    @DefaultValue("text-embedding-3-small") String embeddingModel,
    @DefaultValue("1536") int embeddingDimensions
) {
    public static final BigDecimal MAX_LIFETIME_CAP_USD = new BigDecimal("20.000000");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int MIN_EMBEDDING_DIMENSIONS = 1;
    private static final int MAX_EMBEDDING_DIMENSIONS = 4096;

    public enum BudgetAlertLevel {
        NONE(0),
        ALERT_25(25),
        ALERT_50(50),
        ALERT_75(75),
        ALERT_90(90),
        HARD_STOP_100(100);

        private final int thresholdPercent;

        BudgetAlertLevel(int thresholdPercent) {
            this.thresholdPercent = thresholdPercent;
        }

        /** Returns the highest threshold reached, using exact decimal arithmetic. */
        public static BudgetAlertLevel forExposure(BigDecimal exposureUsd, BigDecimal capUsd) {
            if (exposureUsd == null || exposureUsd.signum() < 0) {
                throw new IllegalArgumentException("Total budget exposure must be non-negative");
            }
            if (capUsd == null || capUsd.signum() <= 0) {
                throw new IllegalArgumentException("Budget cap must be positive");
            }
            BigDecimal scaledExposure = exposureUsd.multiply(HUNDRED);
            BudgetAlertLevel reached = NONE;
            for (BudgetAlertLevel level : values()) {
                BigDecimal threshold = capUsd.multiply(BigDecimal.valueOf(level.thresholdPercent));
                if (scaledExposure.compareTo(threshold) < 0) {
                    break;
                }
                reached = level;
            }
            return reached;
        }

        public int thresholdPercent() {
            return thresholdPercent;
        }
    }

    public AiBudgetProperties {
        if (!"mock".equals(providerMode) && !"openai".equals(providerMode)) {
            throw new IllegalArgumentException("Unsupported AI provider mode");
        }
        if ("mock".equals(providerMode) && paidDispatchEnabled) {
            throw new IllegalArgumentException("Mock mode requires paid dispatch to be disabled");
        }
        if (
            embeddingDimensions < MIN_EMBEDDING_DIMENSIONS || embeddingDimensions > MAX_EMBEDDING_DIMENSIONS
        ) {
            throw new IllegalArgumentException("Embedding dimensions must be in [1, 4096]");
        }
        if (
            lifetimeCapUsd == null ||
            lifetimeCapUsd.signum() <= 0 ||
            lifetimeCapUsd.scale() > 6 ||
            lifetimeCapUsd.compareTo(MAX_LIFETIME_CAP_USD) > 0
        ) {
            throw new IllegalArgumentException(
                "Lifetime cap must be positive, at most 6 decimal places, and at most USD " +
                    MAX_LIFETIME_CAP_USD
            );
        }
    }

    /**
     * Evaluates deterministic budget alert thresholds (25%, 50%, 75%, 90%, 100% hard stop) using exact
     * BigDecimal arithmetic (exposure * 100 vs cap * threshold) with zero floating-point rounding drift.
     */
    public BudgetAlertLevel evaluateAlertLevel(BigDecimal totalExposureUsd) {
        return BudgetAlertLevel.forExposure(totalExposureUsd, lifetimeCapUsd);
    }

    public boolean isHardStopReached(BigDecimal totalExposureUsd) {
        return evaluateAlertLevel(totalExposureUsd) == BudgetAlertLevel.HARD_STOP_100;
    }
}
