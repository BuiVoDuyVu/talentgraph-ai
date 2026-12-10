package com.talentgraph.ai.administration;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentgraph.ai.shared.ports.AiUsageAdminPort.BudgetSnapshot;
import com.talentgraph.ai.shared.ports.ScreeningAdminPort.ScreeningSummary;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AiUsageSummaryViewTest {

    @Test
    void averagesSettledCostAcrossNonPendingScreeningsWithMicroUsdRounding() {
        var counts = Map.of("PENDING_SCREENING", 99, "VALID", 2, "DUPLICATE", 1);
        var summary = AiUsageSummaryView.from(budget(), new ScreeningSummary(counts, 0, 1, 2, null));
        assertThat(summary.averageCostPerScreenedResumeUsd()).isEqualTo("0.333333");
        assertThat(summary.stage1AvoidedAiCalls()).isEqualTo(1);
    }

    @Test
    void pendingOnlyReportsZeroAverageEvenWithExistingSpend() {
        var summary = AiUsageSummaryView.from(
            budget(),
            new ScreeningSummary(Map.of("PENDING_SCREENING", 2), 0, 0, 0, null)
        );
        assertThat(summary.averageCostPerScreenedResumeUsd()).isEqualTo("0.000000");
        assertThat(summary.projectCapUsd()).isEqualTo("20.000000");
    }

    private static BudgetSnapshot budget() {
        return new BudgetSnapshot(
            new BigDecimal("20"),
            BigDecimal.ONE,
            BigDecimal.ZERO,
            new BigDecimal("19"),
            false,
            false,
            "mock",
            false,
            "5.00",
            "NONE",
            true,
            List.of()
        );
    }
}
