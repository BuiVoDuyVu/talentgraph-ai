package com.talentgraph.ai.administration;

import com.talentgraph.ai.shared.ports.AiUsageAdminPort.BudgetSnapshot;
import com.talentgraph.ai.shared.ports.AiUsageAdminPort.Envelope;
import com.talentgraph.ai.shared.ports.ScreeningAdminPort.ScreeningSummary;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

record AiUsageSummaryView(
    String projectCapUsd,
    String settledUsd,
    String outstandingHoldsUsd,
    String remainingAllowanceUsd,
    boolean executionGateEnabled,
    boolean reconciled,
    String providerMode,
    boolean paidDispatchEnabled,
    String utilizationPercent,
    String alertLevel,
    boolean hardStopActive,
    String averageCostPerScreenedResumeUsd,
    int stage1AvoidedAiCalls,
    List<Envelope> envelopes
) {
    private static final int USD_SCALE = 6;

    static AiUsageSummaryView from(BudgetSnapshot budget, ScreeningSummary screening) {
        return new AiUsageSummaryView(
            usd(budget.projectCapUsd()),
            usd(budget.settledUsd()),
            usd(budget.outstandingHoldsUsd()),
            usd(budget.remainingAllowanceUsd()),
            budget.executionGateEnabled(),
            budget.reconciled(),
            budget.providerMode(),
            budget.paidDispatchEnabled(),
            budget.utilizationPercent(),
            budget.alertLevel(),
            budget.hardStopActive(),
            average(budget.settledUsd(), screening.countsByStatus()),
            screening.stage1BlockedOrReusedCount(),
            budget.envelopes()
        );
    }

    private static String average(BigDecimal settled, Map<String, Integer> counts) {
        long screened = counts
            .entrySet()
            .stream()
            .filter(entry -> !"PENDING_SCREENING".equals(entry.getKey()))
            .mapToLong(Map.Entry::getValue)
            .sum();
        if (screened == 0) return usd(BigDecimal.ZERO);
        return settled.divide(BigDecimal.valueOf(screened), USD_SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    private static String usd(BigDecimal amount) {
        return amount.setScale(USD_SCALE).toPlainString();
    }
}
