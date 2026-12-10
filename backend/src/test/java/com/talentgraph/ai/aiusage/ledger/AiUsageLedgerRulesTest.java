package com.talentgraph.ai.aiusage.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class AiUsageLedgerRulesTest {

    private static final String OPERATION_UUID = "00000000-0000-4000-8000-000000000001";

    @ParameterizedTest
    @ValueSource(
        strings = {
            "",
            ":1",
            OPERATION_UUID,
            OPERATION_UUID + ":0",
            OPERATION_UUID + ":-1",
            OPERATION_UUID + ":01",
            OPERATION_UUID + ":2147483648",
            OPERATION_UUID + ":1 ",
            "raw-job-id:1",
        }
    )
    void rejectsInvalidOperationKeys(String key) {
        assertThat(LedgerInput.validOperationKey(key)).isFalse();
    }

    @Test
    void acceptsBoundedCanonicalOperationKeys() {
        assertThat(LedgerInput.validOperationKey(OPERATION_UUID + ":1")).isTrue();
        assertThat(LedgerInput.validOperationKey(OPERATION_UUID + ":2147483647")).isTrue();
        assertThat(LedgerInput.validOperationKey(null)).isFalse();
    }

    @Test
    void preservesExactMicroUsdHeadroomAndMoneyBounds() {
        assertThat(
            LedgerBudget.headroom(new BigDecimal("20.000000"), new BigDecimal("19.999999"))
        ).isEqualByComparingTo("0.000001");
        assertThat(LedgerBudget.headroom(new BigDecimal("20.000000"), new BigDecimal("20.000001"))).isZero();
        assertThat(LedgerBudget.validCap(new BigDecimal("20.000001"))).isFalse();
        assertThat(LedgerBudget.validCap(new BigDecimal("0.000000"))).isFalse();
        assertThat(LedgerBudget.validAmount(new BigDecimal("0.0000001"))).isFalse();
        assertThat(LedgerBudget.validAmount(new BigDecimal("20.000001"))).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = LedgerState.class, names = { "SETTLED", "RELEASED" })
    void terminalStatesAllowNoFurtherTransitions(LedgerState state) {
        for (LedgerState target : LedgerState.values()) {
            assertThat(state.allows(target, false)).isFalse();
            assertThat(state.allows(target, true)).isFalse();
        }
    }

    @ParameterizedTest
    @EnumSource(LedgerState.class)
    void reconciliationRequiresAnUncertainEntry(LedgerState state) {
        Set<LedgerState> terminal = Set.of(LedgerState.SETTLED, LedgerState.RELEASED);
        for (LedgerState target : LedgerState.values()) {
            assertThat(state.allows(target, true)).isEqualTo(
                state == LedgerState.UNCERTAIN && terminal.contains(target)
            );
        }
    }
}
