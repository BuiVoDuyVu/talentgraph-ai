package com.talentgraph.ai.aiusage.ledger;

import com.talentgraph.ai.aiusage.config.AiBudgetProperties;
import java.math.BigDecimal;

final class LedgerBudget {

    private static final int MONEY_SCALE = 6;
    private static final BigDecimal MAX_STORED_MONEY = new BigDecimal("99999999.999999");

    private LedgerBudget() {}

    static boolean validAmount(BigDecimal amount) {
        return (
            amount != null &&
            amount.signum() >= 0 &&
            amount.scale() <= MONEY_SCALE &&
            amount.compareTo(MAX_STORED_MONEY) <= 0
        );
    }

    static boolean validCap(BigDecimal cap) {
        return (
            validAmount(cap) &&
            cap.signum() > 0 &&
            cap.compareTo(AiBudgetProperties.MAX_LIFETIME_CAP_USD) <= 0
        );
    }

    static BigDecimal headroom(BigDecimal cap, BigDecimal exposure) {
        return cap.subtract(exposure).max(BigDecimal.ZERO);
    }

    static boolean requiresFreeze(
        BigDecimal actual,
        BigDecimal reserved,
        BigDecimal projectExposure,
        BigDecimal effectiveCap,
        BigDecimal envelopeExposure,
        BigDecimal envelopeCap
    ) {
        return (
            actual.compareTo(reserved) > 0 ||
            projectExposure.compareTo(effectiveCap) >= 0 ||
            (envelopeCap != null && envelopeExposure.compareTo(envelopeCap) > 0)
        );
    }
}
