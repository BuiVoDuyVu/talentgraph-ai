package com.talentgraph.ai.shared.ports;

/**
 * Four-level cost-aware AI execution strategy defined in ADR-015.
 * Level 0 and Level 1 run locally at USD 0.00; Level 2 is the default structured AI tier;
 * Level 3 is an explicit opt-in fallback disabled by default until benchmark-justified.
 */
public enum AiExecutionTier {
    LEVEL_0_DETERMINISTIC_RULES(0, false),
    LEVEL_1_LOCAL_TEXT_ANALYSIS(1, false),
    LEVEL_2_COST_EFFICIENT_AI(2, true),
    LEVEL_3_STRONGER_FALLBACK_AI(3, true);

    private final int level;
    private final boolean paidCapable;

    AiExecutionTier(int level, boolean paidCapable) {
        this.level = level;
        this.paidCapable = paidCapable;
    }

    public int level() {
        return level;
    }

    public boolean paidCapable() {
        return paidCapable;
    }
}
