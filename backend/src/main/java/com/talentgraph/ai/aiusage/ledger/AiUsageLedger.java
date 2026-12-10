package com.talentgraph.ai.aiusage.ledger;

import static com.talentgraph.ai.aiusage.config.AiBudgetProperties.BudgetAlertLevel.NONE;
import static com.talentgraph.ai.aiusage.ledger.LedgerState.DISPATCHING;
import static com.talentgraph.ai.aiusage.ledger.LedgerState.RELEASED;
import static com.talentgraph.ai.aiusage.ledger.LedgerState.SETTLED;
import static com.talentgraph.ai.aiusage.ledger.LedgerState.UNCERTAIN;

import com.talentgraph.ai.aiusage.config.AiBudgetProperties;
import com.talentgraph.ai.aiusage.config.AiBudgetProperties.BudgetAlertLevel;
import com.talentgraph.ai.aiusage.ledger.AiUsageLedgerRepository.Budget;
import com.talentgraph.ai.aiusage.ledger.AiUsageLedgerRepository.Entry;
import com.talentgraph.ai.aiusage.ledger.AiUsageLedgerRepository.Envelope;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AiUsageLedger {

    private static final Logger LOG = LoggerFactory.getLogger(AiUsageLedger.class);
    private static final String UNAVAILABLE = "BUDGET_GATE_UNAVAILABLE";
    private static final String INVALID = "INVALID_LEDGER_REQUEST";
    private static final String DUPLICATE = "DUPLICATE_OPERATION_KEY";

    public record Reservation(boolean allowed, String safeReason, String existingState) {}

    private record Hold(
        String key,
        String kind,
        UUID envelopeId,
        BigDecimal amount,
        String provider,
        String model
    ) {}

    private record Settlement(
        String key,
        BigDecimal actual,
        String model,
        int input,
        int output,
        String billingRef
    ) {}

    private record Admission(Reservation reservation, BudgetAlertLevel alert) {}

    private record Locked(Budget budget, Envelope envelope, Entry entry) {}

    private static final class UnavailableLedger extends IllegalStateException {

        private UnavailableLedger() {
            super(UNAVAILABLE);
        }
    }

    private final ObjectProvider<JdbcTemplate> jdbcProvider;
    private final ObjectProvider<PlatformTransactionManager> managerProvider;
    private final AiBudgetProperties properties;

    public AiUsageLedger(
        ObjectProvider<JdbcTemplate> jdbcProvider,
        ObjectProvider<PlatformTransactionManager> managerProvider,
        AiBudgetProperties properties
    ) {
        this.jdbcProvider = jdbcProvider;
        this.managerProvider = managerProvider;
        this.properties = properties;
    }

    public Reservation reserveHeld(
        String key,
        String kind,
        UUID envelopeId,
        BigDecimal reservedMax,
        String provider,
        String modelVersion
    ) {
        var hold = new Hold(key, kind, envelopeId, reservedMax, provider, modelVersion);
        if (!validHold(hold)) {
            return denied(INVALID, null).reservation();
        }
        try {
            Admission admission = transact(repo -> reserve(repo, hold));
            if (admission.alert() != NONE) {
                LOG.info("AI budget milestone operationKey={} alertLevel={}", key, admission.alert());
            }
            return admission.reservation();
        } catch (UnavailableLedger unavailable) {
            return denied(UNAVAILABLE, null).reservation();
        }
    }

    private Admission reserve(AiUsageLedgerRepository repo, Hold hold) {
        Locked locked = lock(repo, hold.key(), hold.envelopeId());
        if (locked.entry() != null) {
            return denied(DUPLICATE, locked.entry());
        }
        String barred = admissionDenial(locked, hold.envelopeId());
        if (barred != null) {
            return denied(barred, null);
        }
        BigDecimal cap = effectiveCap(locked.budget());
        BigDecimal exposure = repo.exposure(null);
        if (exposure.compareTo(cap) >= 0) {
            return denied("BUDGET_HARD_STOP_100", null);
        }
        BigDecimal headroom = LedgerBudget.headroom(cap, exposure);
        if (locked.envelope() != null) {
            var envelope = locked.envelope();
            headroom = headroom.min(LedgerBudget.headroom(envelope.ceiling(), repo.exposure(envelope.id())));
        }
        if (hold.amount().compareTo(headroom) > 0) {
            return denied("INSUFFICIENT_BUDGET_HEADROOM", null);
        }
        repo.insertHeld(
            hold.key(),
            hold.kind(),
            hold.envelopeId(),
            hold.amount(),
            hold.provider(),
            hold.model()
        );
        return new Admission(new Reservation(true, null, null), crossedAlert(cap, exposure, hold.amount()));
    }

    public boolean markDispatching(String key) {
        if (!LedgerInput.validOperationKey(key)) {
            return false;
        }
        try {
            return transact(repo -> beginDispatch(repo, key));
        } catch (UnavailableLedger unavailable) {
            return false;
        }
    }

    private boolean beginDispatch(AiUsageLedgerRepository repo, String key) {
        Locked locked = lock(repo, key, null);
        Entry entry = locked.entry();
        if (
            entry == null ||
            !entry.state().allows(DISPATCHING, false) ||
            admissionDenial(locked, entry.envelopeId()) != null
        ) {
            return false;
        }
        if (
            repo.exposure(null).compareTo(effectiveCap(locked.budget())) > 0 ||
            exceedsEnvelope(repo, locked.envelope())
        ) {
            return false;
        }
        repo.transition(key, DISPATCHING);
        return true;
    }

    public void settle(
        String key,
        BigDecimal actual,
        String modelVersion,
        int inputTokens,
        int outputTokens,
        String billingRef
    ) {
        settleVerified(
            new Settlement(key, actual, modelVersion, inputTokens, outputTokens, billingRef),
            false
        );
    }

    public void reconcileSettled(
        String key,
        BigDecimal actual,
        String modelVersion,
        int inputTokens,
        int outputTokens,
        String billingRef
    ) {
        settleVerified(
            new Settlement(key, actual, modelVersion, inputTokens, outputTokens, billingRef),
            true
        );
    }

    private void settleVerified(Settlement settlement, boolean reconciliation) {
        requireInput(
            LedgerInput.validOperationKey(settlement.key()) &&
                LedgerBudget.validAmount(settlement.actual()) &&
                LedgerInput.safeIdentifier(settlement.model()) &&
                validOptionalIdentifier(settlement.billingRef()) &&
                settlement.input() >= 0 &&
                settlement.output() >= 0
        );
        boolean frozen = transact(repo -> persistSettlement(repo, settlement, reconciliation));
        logFreeze(settlement.key(), frozen);
    }

    private boolean persistSettlement(
        AiUsageLedgerRepository repo,
        Settlement settlement,
        boolean reconciliation
    ) {
        Locked locked = lock(repo, settlement.key(), null);
        Entry entry = requireTransition(locked, SETTLED, reconciliation);
        requireUniqueBilling(repo, entry.provider(), settlement.billingRef());
        repo.settle(
            settlement.key(),
            settlement.actual(),
            settlement.model(),
            settlement.input(),
            settlement.output(),
            settlement.billingRef()
        );
        return freezeWhenRequired(repo, locked, settlement.actual(), entry.reserved());
    }

    /** The caller must have verified that the attempt cannot incur a future charge. */
    public void release(String key) {
        changeState(key, RELEASED, false);
    }

    public void markUncertain(String key) {
        changeState(key, UNCERTAIN, false);
    }

    public void markUncertainAndFreeze(String key) {
        requireInput(LedgerInput.validOperationKey(key));
        transact(repo -> {
            Entry entry = lock(repo, key, null).entry();
            if (entry != null && entry.state().allows(UNCERTAIN, false)) {
                repo.transition(key, UNCERTAIN);
            }
            repo.freeze();
            return true;
        });
        logFreeze(key, true);
    }

    /** The operator must have reconciled a confirmed zero-exposure outcome. */
    public void reconcileReleased(String key) {
        changeState(key, RELEASED, true);
    }

    private void changeState(String key, LedgerState state, boolean reconciliation) {
        requireInput(LedgerInput.validOperationKey(key));
        transact(repo -> {
            requireTransition(lock(repo, key, null), state, reconciliation);
            repo.transition(key, state);
            return true;
        });
    }

    public void recordNonAiImport(
        String key,
        UUID envelopeId,
        BigDecimal actualUsd,
        String provider,
        String billingRef
    ) {
        requireInput(
            LedgerInput.validOperationKey(key) &&
                LedgerBudget.validAmount(actualUsd) &&
                validOptionalIdentifier(provider) &&
                validOptionalIdentifier(billingRef) &&
                (billingRef == null || provider != null)
        );
        boolean frozen = transact(repo ->
            persistImport(repo, key, envelopeId, actualUsd, provider, billingRef)
        );
        logFreeze(key, frozen);
    }

    private boolean persistImport(
        AiUsageLedgerRepository repo,
        String key,
        UUID envelopeId,
        BigDecimal actualUsd,
        String provider,
        String billingRef
    ) {
        Locked locked = lock(repo, key, envelopeId);
        if (locked.entry() != null) {
            throw new IllegalStateException(DUPLICATE);
        }
        if (missingEnvelope(locked, envelopeId)) {
            throw new IllegalStateException("BUDGET_ENVELOPE_UNAVAILABLE");
        }
        requireUniqueBilling(repo, provider, billingRef);
        repo.insertImport(key, envelopeId, actualUsd, provider, billingRef);
        return freezeWhenRequired(repo, locked, actualUsd, actualUsd);
    }

    private boolean freezeWhenRequired(
        AiUsageLedgerRepository repo,
        Locked locked,
        BigDecimal actual,
        BigDecimal reserved
    ) {
        Envelope envelope = locked.envelope();
        boolean freeze =
            !LedgerBudget.validCap(locked.budget().cap()) ||
            LedgerBudget.requiresFreeze(
                actual,
                reserved,
                repo.exposure(null),
                effectiveCap(locked.budget()),
                envelope == null ? BigDecimal.ZERO : repo.exposure(envelope.id()),
                envelope == null ? null : envelope.ceiling()
            );
        if (freeze) {
            repo.freeze();
        }
        return freeze;
    }

    private Locked lock(AiUsageLedgerRepository repo, String key, UUID requestedEnvelope) {
        Budget budget = repo.lockBudget().orElseThrow(UnavailableLedger::new);
        // Under the project lock, the locator lets us lock the existing entry's envelope before its entry.
        var locator = repo.locate(key);
        UUID envelopeId = locator.isPresent() ? locator.get().envelopeId() : requestedEnvelope;
        Envelope envelope = envelopeId == null ? null : repo.lockEnvelope(envelopeId).orElse(null);
        Entry entry = repo.lockEntry(key).orElse(null);
        if (
            entry != null &&
            (!Objects.equals(entry.envelopeId(), envelopeId) ||
                (entry.envelopeId() != null && envelope == null))
        ) {
            throw new UnavailableLedger();
        }
        return new Locked(budget, envelope, entry);
    }

    private <T> T transact(Function<AiUsageLedgerRepository, T> action) {
        var jdbc = jdbcProvider.getIfAvailable();
        var manager = managerProvider.getIfAvailable();
        if (jdbc == null || manager == null) {
            throw new UnavailableLedger();
        }
        var transaction = new TransactionTemplate(manager);
        // A reservation and its dispatch transition must each commit before the gateway can send.
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        try {
            return transaction.execute(status -> action.apply(new AiUsageLedgerRepository(jdbc)));
        } catch (DataAccessException | TransactionException failure) {
            throw new UnavailableLedger();
        }
    }

    private static String admissionDenial(Locked locked, UUID envelopeId) {
        if (missingEnvelope(locked, envelopeId)) {
            return "BUDGET_ENVELOPE_UNAVAILABLE";
        }
        if (!locked.budget().reconciled()) {
            return "BUDGET_NOT_RECONCILED";
        }
        if (!locked.budget().gateEnabled()) {
            return "BUDGET_EXECUTION_GATE_DISABLED";
        }
        return LedgerBudget.validCap(locked.budget().cap()) ? null : "BUDGET_STATE_INVALID";
    }

    private static boolean missingEnvelope(Locked locked, UUID envelopeId) {
        return envelopeId != null && locked.envelope() == null;
    }

    private BigDecimal effectiveCap(Budget budget) {
        return properties.lifetimeCapUsd().min(budget.cap());
    }

    private static boolean exceedsEnvelope(AiUsageLedgerRepository repo, Envelope envelope) {
        return envelope != null && repo.exposure(envelope.id()).compareTo(envelope.ceiling()) > 0;
    }

    private static Entry requireTransition(Locked locked, LedgerState target, boolean reconciliation) {
        Entry entry = locked.entry();
        if (entry == null || !entry.state().allows(target, reconciliation)) {
            throw new IllegalStateException("INVALID_LEDGER_TRANSITION");
        }
        return entry;
    }

    private static void requireUniqueBilling(
        AiUsageLedgerRepository repo,
        String provider,
        String billingRef
    ) {
        if (repo.billingRefExists(provider, billingRef)) {
            throw new IllegalStateException("DUPLICATE_BILLING_REFERENCE");
        }
    }

    private static Admission denied(String reason, Entry entry) {
        return new Admission(
            new Reservation(false, reason, entry == null ? null : entry.state().name()),
            NONE
        );
    }

    private static BudgetAlertLevel crossedAlert(BigDecimal cap, BigDecimal exposure, BigDecimal amount) {
        var before = BudgetAlertLevel.forExposure(exposure, cap);
        var after = BudgetAlertLevel.forExposure(exposure.add(amount), cap);
        return after != before && after != BudgetAlertLevel.HARD_STOP_100 ? after : NONE;
    }

    private static boolean validHold(Hold hold) {
        return (
            LedgerInput.validOperationKey(hold.key()) &&
            ("AI_EXTRACTION".equals(hold.kind()) || "AI_EMBEDDING".equals(hold.kind())) &&
            LedgerBudget.validCap(hold.amount()) &&
            "openai".equals(hold.provider()) &&
            LedgerInput.safeIdentifier(hold.model())
        );
    }

    private static boolean validOptionalIdentifier(String value) {
        return value == null || LedgerInput.safeIdentifier(value);
    }

    private static void requireInput(boolean valid) {
        if (!valid) {
            throw new IllegalArgumentException(INVALID);
        }
    }

    private static void logFreeze(String key, boolean frozen) {
        if (frozen) {
            LOG.info("AI budget execution frozen operationKey={}", key);
        }
    }
}
