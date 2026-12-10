package com.talentgraph.ai.aiusage.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.talentgraph.ai.aiusage.ledger.AiUsageLedger;
import com.talentgraph.ai.aiusage.ledger.AiUsageLedger.Reservation;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class PaidLedgerDispatchTest {

    private static final String KEY = "00000000-0000-4000-8000-000000000001:1";
    private static final String MODEL = "gpt-4o-mini";
    private static final BigDecimal RESERVE = new BigDecimal("0.300000");
    private final AiUsageLedger ledger = mock(AiUsageLedger.class);
    private final PaidLedgerDispatch dispatch = new PaidLedgerDispatch(ledger);
    private final PaidLedgerDispatch.Hold hold = new PaidLedgerDispatch.Hold(
        KEY,
        "AI_EXTRACTION",
        MODEL,
        RESERVE
    );

    @Test
    void unexpectedFailureAfterDispatchMarksUncertain() {
        allowDispatch();
        String result = dispatch.execute(
            hold,
            () -> {
                throw new IllegalStateException("provider failed");
            },
            ignored -> {
                throw new AssertionError("Missing response");
            },
            reason -> reason,
            Enum::name
        );
        assertThat(result).isEqualTo("UNCERTAIN");
        var order = inOrder(ledger);
        order.verify(ledger).reserveHeld(KEY, "AI_EXTRACTION", null, RESERVE, "openai", MODEL);
        order.verify(ledger).markDispatching(KEY);
        order.verify(ledger).markUncertain(KEY);
        verifyNoMoreInteractions(ledger);
    }

    @Test
    void failedOverageSettlementFreezesTheGateAndKeepsTheHoldUncertain() {
        allowDispatch();
        var actual = new BigDecimal("0.400000");
        doThrow(new IllegalStateException("settlement failed"))
            .when(ledger)
            .settle(KEY, actual, MODEL, 4, 3, "bill-1");
        String result = dispatch.execute(
            hold,
            () -> "success",
            ignored -> new PaidLedgerDispatch.Outcome(true, false, actual, 4, 3, "bill-1"),
            reason -> reason,
            Enum::name
        );
        assertThat(result).isEqualTo("SETTLEMENT_FAILED");
        var order = inOrder(ledger);
        order.verify(ledger).reserveHeld(KEY, "AI_EXTRACTION", null, RESERVE, "openai", MODEL);
        order.verify(ledger).markDispatching(KEY);
        order.verify(ledger).settle(KEY, actual, MODEL, 4, 3, "bill-1");
        order.verify(ledger).markUncertainAndFreeze(KEY);
        verifyNoMoreInteractions(ledger);
    }

    @Test
    void settlesVerifiedUsageWithAnAbsentBillingReference() {
        var actual = new BigDecimal("0.200000");
        assertFinalization(new PaidLedgerDispatch.Outcome(true, false, actual, 4, 3, null), () ->
            verify(ledger).settle(KEY, actual, MODEL, 4, 3, null)
        );
    }

    @Test
    void releasesConfirmedRejectionWithZeroExposure() {
        assertFinalization(new PaidLedgerDispatch.Outcome(false, false, BigDecimal.ZERO, 0, 0, null), () ->
            verify(ledger).release(KEY)
        );
    }

    @Test
    void retainsExplicitUncertainOutcomeEvenIfItContainsAnAmount() {
        assertFinalization(new PaidLedgerDispatch.Outcome(false, true, BigDecimal.ZERO, 0, 0, null), () ->
            verify(ledger).markUncertain(KEY)
        );
    }

    @Test
    void rejectsActiveTransactionsBeforeTouchingTheLedgerOrHttp() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            String reply = dispatch.execute(
                hold,
                this::unexpectedCall,
                ignored -> null,
                reason -> reason,
                failure -> unexpectedCall()
            );
            assertThat(reply).isEqualTo(PaidLedgerDispatch.UNAVAILABLE);
            verifyNoInteractions(ledger);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }

    @Test
    void failedFreezeRecoveryDoesNotReleaseTheHoldAndLogsOnlySafeFields() {
        allowDispatch();
        var actual = new BigDecimal("0.400000");
        doThrow(new IllegalArgumentException("synthetic untrusted billing reference"))
            .when(ledger)
            .settle(KEY, actual, MODEL, 4, 3, "bill-1");
        doThrow(new IllegalStateException("synthetic private database details"))
            .when(ledger)
            .markUncertainAndFreeze(KEY);
        var logger = (Logger) LoggerFactory.getLogger(PaidLedgerDispatch.class);
        var capture = new ListAppender<ILoggingEvent>();
        capture.start();
        boolean additive = logger.isAdditive();
        logger.setAdditive(false);
        logger.addAppender(capture);
        try {
            assertThat(
                dispatch.execute(
                    hold,
                    () -> "success",
                    ignored -> new PaidLedgerDispatch.Outcome(true, false, actual, 4, 3, "bill-1"),
                    reason -> reason,
                    Enum::name
                )
            ).isEqualTo("SETTLEMENT_FAILED");
        } finally {
            logger.detachAppender(capture);
            logger.setAdditive(additive);
            capture.stop();
        }
        assertRedactedRecovery(capture);
        assertCompletedInteractions(() -> {
            verify(ledger).settle(KEY, actual, MODEL, 4, 3, "bill-1");
            verify(ledger).markUncertainAndFreeze(KEY);
        });
    }

    @Test
    void duplicateAndUnconfirmedTransitionsCannotStartHttp() {
        String duplicate = "DUPLICATE_OPERATION_KEY";
        when(ledger.reserveHeld(KEY, "AI_EXTRACTION", null, RESERVE, "openai", MODEL)).thenReturn(
            new Reservation(false, duplicate, "UNCERTAIN"),
            new Reservation(true, null, null)
        );
        var result = dispatch.execute(
            hold,
            this::unexpectedCall,
            ignored -> null,
            reason -> reason,
            failure -> unexpectedCall()
        );
        assertThat(result).isEqualTo(duplicate);
        result = dispatch.execute(
            hold,
            this::unexpectedCall,
            ignored -> null,
            reason -> reason,
            failure -> unexpectedCall()
        );
        assertThat(result).isEqualTo(PaidLedgerDispatch.UNAVAILABLE);
    }

    private String unexpectedCall() {
        throw new AssertionError("Paid HTTP requires a committed dispatch transition");
    }

    private void assertFinalization(PaidLedgerDispatch.Outcome outcome, Runnable expected) {
        allowDispatch();
        String response = dispatch.execute(
            hold,
            () -> "provider response",
            ignored -> outcome,
            reason -> reason,
            Enum::name
        );
        assertThat(response).isEqualTo("provider response");
        assertCompletedInteractions(expected);
    }

    private void assertCompletedInteractions(Runnable expected) {
        verify(ledger).reserveHeld(KEY, "AI_EXTRACTION", null, RESERVE, "openai", MODEL);
        verify(ledger).markDispatching(KEY);
        expected.run();
        verifyNoMoreInteractions(ledger);
    }

    private static void assertRedactedRecovery(ListAppender<ILoggingEvent> capture) {
        assertThat(capture.list)
            .singleElement()
            .satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getFormattedMessage()).isEqualTo(
                    "ai_ledger_outcome operationKey=" + KEY + " outcome=SETTLEMENT_FREEZE_FAILED"
                );
                assertThat(event.getThrowableProxy()).isNull();
            });
    }

    private void allowDispatch() {
        when(ledger.reserveHeld(KEY, "AI_EXTRACTION", null, RESERVE, "openai", MODEL)).thenReturn(
            new Reservation(true, null, null)
        );
        when(ledger.markDispatching(KEY)).thenReturn(true);
    }
}
