package com.talentgraph.ai.shared.ports;

import com.talentgraph.ai.shared.api.PageResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Read-only budget and ledger telemetry, with no billing or approval references. */
public interface AiUsageAdminPort {
    record BudgetSnapshot(
        BigDecimal projectCapUsd,
        BigDecimal settledUsd,
        BigDecimal outstandingHoldsUsd,
        BigDecimal remainingAllowanceUsd,
        boolean executionGateEnabled,
        boolean reconciled,
        String providerMode,
        boolean paidDispatchEnabled,
        String utilizationPercent,
        String alertLevel,
        boolean hardStopActive,
        List<Envelope> envelopes
    ) {}

    record Envelope(
        UUID envelopeId,
        String purpose,
        String ceilingUsd,
        String settledUsd,
        String outstandingHoldsUsd,
        String remainingAllowanceUsd
    ) {}

    record CostEntry(
        String kind,
        UUID envelopeId,
        Instant occurredAt,
        String operationKey,
        String state,
        String provider,
        String modelVersion,
        Integer inputTokens,
        Integer outputTokens,
        String reservedMaxUsd,
        String actualSettledUsd
    ) {}

    BudgetSnapshot readBudget();

    PageResponse<CostEntry> listEntries(UUID adminAccountId, String cursor, Integer rawLimit);
}
