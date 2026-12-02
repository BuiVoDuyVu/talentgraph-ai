package com.talentgraph.ai.aiusage.config;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.ai")
public record AiBudgetProperties(
        @DefaultValue("mock") String providerMode,
        @DefaultValue("false") boolean paidDispatchEnabled,
        @DefaultValue("100.000000") BigDecimal lifetimeCapUsd,
        @DefaultValue("gpt-4o-mini") String extractionModel,
        @DefaultValue("text-embedding-3-small") String embeddingModel,
        @DefaultValue("1536") int embeddingDimensions) {

    public static final BigDecimal MAX_LIFETIME_CAP_USD = new BigDecimal("100.000000");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal THRESHOLD_25 = BigDecimal.valueOf(25);
    private static final BigDecimal THRESHOLD_50 = BigDecimal.valueOf(50);
    private static final BigDecimal THRESHOLD_75 = BigDecimal.valueOf(75);
    private static final BigDecimal THRESHOLD_90 = BigDecimal.valueOf(90);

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
        if (lifetimeCapUsd == null
                || lifetimeCapUsd.signum() <= 0
                || lifetimeCapUsd.scale() > 6
                || lifetimeCapUsd.compareTo(MAX_LIFETIME_CAP_USD) > 0) {
            throw new IllegalArgumentException(
                    "Lifetime cap must be positive, at most 6 decimal places, and at most USD 100.000000");
        }
    }

    /**
     * Evaluates deterministic budget alert thresholds (25%, 50%, 75%, 90%, 100% hard stop) using exact
     * BigDecimal arithmetic (exposure * 100 vs cap * threshold) with zero floating-point rounding drift.
     */
    public BudgetAlertLevel evaluateAlertLevel(BigDecimal totalExposureUsd) {
        if (totalExposureUsd == null || totalExposureUsd.signum() < 0) {
            throw new IllegalArgumentException("Total budget exposure must be non-negative");
        }
        if (totalExposureUsd.compareTo(lifetimeCapUsd) >= 0) {
            return BudgetAlertLevel.HARD_STOP_100;
        }
        BigDecimal scaledExposure = totalExposureUsd.multiply(HUNDRED);
        if (scaledExposure.compareTo(lifetimeCapUsd.multiply(THRESHOLD_90)) >= 0) {
            return BudgetAlertLevel.ALERT_90;
        }
        if (scaledExposure.compareTo(lifetimeCapUsd.multiply(THRESHOLD_75)) >= 0) {
            return BudgetAlertLevel.ALERT_75;
        }
        if (scaledExposure.compareTo(lifetimeCapUsd.multiply(THRESHOLD_50)) >= 0) {
            return BudgetAlertLevel.ALERT_50;
        }
        if (scaledExposure.compareTo(lifetimeCapUsd.multiply(THRESHOLD_25)) >= 0) {
            return BudgetAlertLevel.ALERT_25;
        }
        return BudgetAlertLevel.NONE;
    }

    public boolean isHardStopReached(BigDecimal totalExposureUsd) {
        return evaluateAlertLevel(totalExposureUsd) == BudgetAlertLevel.HARD_STOP_100;
    }
}
