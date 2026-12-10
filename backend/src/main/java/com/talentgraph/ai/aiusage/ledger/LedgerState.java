package com.talentgraph.ai.aiusage.ledger;

enum LedgerState {
    HELD,
    DISPATCHING,
    UNCERTAIN,
    SETTLED,
    RELEASED;

    boolean allows(LedgerState target, boolean reconciliation) {
        if (reconciliation) {
            return this == UNCERTAIN && (target == SETTLED || target == RELEASED);
        }
        return switch (this) {
            case HELD -> target == DISPATCHING || target == RELEASED;
            case DISPATCHING -> target == SETTLED || target == RELEASED || target == UNCERTAIN;
            case UNCERTAIN -> target == SETTLED;
            case SETTLED, RELEASED -> false;
        };
    }
}
