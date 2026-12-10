package com.talentgraph.ai.aiusage.provider;

import com.talentgraph.ai.aiusage.ledger.AiUsageLedger;
import java.math.BigDecimal;
import java.util.function.Function;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronizationManager;

final class PaidLedgerDispatch {

    static final String UNAVAILABLE = "BUDGET_GATE_UNAVAILABLE";
    private static final Logger LOG = LoggerFactory.getLogger(PaidLedgerDispatch.class);

    private final AiUsageLedger ledger;

    PaidLedgerDispatch(AiUsageLedger ledger) {
        this.ledger = ledger;
    }

    record Hold(String operationKey, String kind, String modelVersion, BigDecimal reservedMax) {}

    record Outcome(
        boolean success,
        boolean uncertain,
        BigDecimal actual,
        int input,
        int output,
        String bill
    ) {
        boolean requiresSettlement() {
            // TG-026 uses a zero sentinel for confirmed provider rejections.
            return !uncertain && actual != null && (success || actual.signum() != 0);
        }
    }

    enum Failure {
        UNCERTAIN,
        SETTLEMENT_FAILED,
    }

    <T> T execute(
        Hold hold,
        Supplier<T> call,
        Function<T, Outcome> outcome,
        Function<String, T> deny,
        Function<Failure, T> fail
    ) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            return deny.apply(UNAVAILABLE);
        }
        String denial = admissionResult(hold);
        if (denial != null) {
            return deny.apply(denial);
        }
        T response;
        Outcome usage;
        try {
            response = call.get();
            usage = outcome.apply(response);
        } catch (RuntimeException ex) {
            retainUncertain(hold.operationKey());
            return fail.apply(Failure.UNCERTAIN);
        }
        return complete(hold, response, usage, fail);
    }

    private <T> T complete(Hold hold, T response, Outcome usage, Function<Failure, T> fail) {
        try {
            finalizeHold(hold, usage);
            return response;
        } catch (RuntimeException ex) {
            String key = hold.operationKey();
            if (usage.requiresSettlement()) {
                recover(key, () -> ledger.markUncertainAndFreeze(key), "SETTLEMENT_FREEZE_FAILED");
                return fail.apply(Failure.SETTLEMENT_FAILED);
            }
            retainUncertain(key);
            return fail.apply(Failure.UNCERTAIN);
        }
    }

    private String admissionResult(Hold hold) {
        try {
            return admit(hold);
        } catch (RuntimeException ex) {
            LOG.warn("ai_ledger_outcome outcome=LEDGER_ADMISSION_FAILED");
            return UNAVAILABLE;
        }
    }

    private String admit(Hold hold) {
        var reservation = ledger.reserveHeld(
            hold.operationKey(),
            hold.kind(),
            null,
            hold.reservedMax(),
            "openai",
            hold.modelVersion()
        );
        if (!reservation.allowed()) {
            return reservation.safeReason();
        }
        // If the transition cannot be confirmed, keep the existing exposure for reconciliation.
        return ledger.markDispatching(hold.operationKey()) ? null : UNAVAILABLE;
    }

    private void finalizeHold(Hold hold, Outcome outcome) {
        String key = hold.operationKey();
        if (outcome.requiresSettlement()) {
            ledger.settle(
                key,
                outcome.actual(),
                hold.modelVersion(),
                outcome.input(),
                outcome.output(),
                outcome.bill()
            );
        } else if (!outcome.uncertain() && !outcome.success()) {
            ledger.release(key);
        } else {
            ledger.markUncertain(key);
        }
    }

    private void retainUncertain(String key) {
        recover(key, () -> ledger.markUncertain(key), "UNCERTAIN_FALLBACK_FAILED");
    }

    private void recover(String operationKey, Runnable action, String safeOutcome) {
        try {
            action.run();
        } catch (RuntimeException ex) {
            // DISPATCHING still counts at the full reserve when the database cannot persist UNCERTAIN.
            LOG.warn("ai_ledger_outcome operationKey={} outcome={}", operationKey, safeOutcome);
        }
    }
}
