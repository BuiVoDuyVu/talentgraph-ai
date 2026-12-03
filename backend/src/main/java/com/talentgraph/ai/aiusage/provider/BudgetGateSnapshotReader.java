package com.talentgraph.ai.aiusage.provider;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * Read-only snapshot of live project budget gate state and aggregate exposure
 * ({@code SETTLED} actuals plus active {@code HELD}/{@code DISPATCHING}/{@code UNCERTAIN} holds).
 */
public interface BudgetGateSnapshotReader {
    record BudgetSnapshot(
        BigDecimal capUsd,
        boolean reconciled,
        boolean executionGateEnabled,
        BigDecimal totalExposureUsd
    ) {}

    Optional<BudgetSnapshot> readSnapshot();
}
