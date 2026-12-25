package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.talentgraph.ai.aiusage.ledger.AiUsageLedger;
import com.talentgraph.ai.aiusage.ledger.AiUsageLedger.Reservation;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@Tag("postgres-it")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
class AiUsageLedgerPostgresIT {

    private static final String MODEL = "gpt-4o-mini";
    private static final int RACE_TIMEOUT_SECONDS = 15;

    @TempDir
    static Path tempRoot;

    @Autowired
    AiUsageLedger ledger;

    @Autowired
    JdbcTemplate jdbc;

    @DynamicPropertySource
    static void isolatedProps(DynamicPropertyRegistry registry) {
        registry.add("app.storage.local-root", () -> tempRoot.resolve("storage").toAbsolutePath().toString());
        registry.add("spring.servlet.multipart.location", () ->
            tempRoot.resolve("storage/multipart-tmp").toString()
        );
        registry.add("app.revocation.journal-path", () ->
            tempRoot.resolve("journal/revocations.log").toString()
        );
        registry.add("app.revocation.checkpoint-path", () ->
            tempRoot.resolve("journal/checkpoint.json").toString()
        );
        registry.add("app.cleanup.auto-execute-async", () -> "false");
        registry.add("app.cleanup.scheduler-enabled", () -> "false");
        registry.add("app.storage.reaper-enabled", () -> "false");
        registry.add("app.processing.scheduler-enabled", () -> "false");
    }

    @BeforeEach
    void openGateForSyntheticLedgerFixtures() {
        restoreBudget();
        jdbc.update(
            "UPDATE project_budget SET reconciled = TRUE, execution_gate_enabled = TRUE WHERE id = 1"
        );
    }

    @AfterEach
    void restoreBudget() {
        jdbc.update("DELETE FROM cost_entry WHERE project_id = 1");
        jdbc.update("DELETE FROM budget_envelope WHERE project_id = 1");
        jdbc.update(
            """
            UPDATE project_budget SET cap_usd = 20.000000, reconciled = FALSE, execution_gate_enabled = FALSE
            WHERE id = 1
            """
        );
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void onlyOneConcurrentHoldFitsTheProjectOrTighterEnvelope(boolean useEnvelope) throws Exception {
        UUID envelope = useEnvelope ? envelope("7.000000") : null;
        String amount = useEnvelope ? "4.000000" : "11.000000";
        var outcomes = raceHolds(envelope, amount);
        assertThat(outcomes)
            .filteredOn(outcome -> outcome.reservation().allowed())
            .hasSize(1);
        assertThat(outcomes)
            .filteredOn(outcome -> !outcome.reservation().allowed())
            .singleElement()
            .satisfies(outcome ->
                assertThat(outcome.reservation().safeReason()).isEqualTo("INSUFFICIENT_BUDGET_HEADROOM")
            );
        String winner = outcomes
            .stream()
            .filter(outcome -> outcome.reservation().allowed())
            .findFirst()
            .orElseThrow()
            .key();
        assertThat(readState(winner)).isEqualTo("HELD");
        assertThat(ledger.markDispatching(winner)).isTrue();
        assertThat(readState(winner)).isEqualTo("DISPATCHING");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cost_entry", Long.class)).isEqualTo(1L);
        assertThat(
            jdbc.queryForObject("SELECT SUM(reserved_max) FROM cost_entry", BigDecimal.class)
        ).isEqualByComparingTo(amount);
    }

    @Test
    void uncertainHoldConsumesHeadroomUntilReconciliation() {
        String first = dispatch("6.000000", null);
        ledger.markUncertain(first);
        assertThat(readState(first)).isEqualTo("UNCERTAIN");
        assertThat(hold(key(), null, "15.000000").safeReason()).isEqualTo("INSUFFICIENT_BUDGET_HEADROOM");
        assertThatIllegalStateException().isThrownBy(() -> ledger.release(first));
        ledger.reconcileSettled(first, new BigDecimal("3.000000"), MODEL, 18, 6, "synthetic-bill-one");
        assertSettlement(first, "3.000000", "synthetic-bill-one");
        String second = dispatch("15.000000", null);
        ledger.markUncertain(second);
        ledger.reconcileReleased(second);
        assertThat(readState(second)).isEqualTo("RELEASED");
        assertThat(
            jdbc.queryForObject(
                "SELECT actual_settled FROM cost_entry WHERE operation_key = ?",
                BigDecimal.class,
                second
            )
        ).isNull();
        assertThat(hold(key(), null, "17.000000").allowed()).isTrue();
        assertThatIllegalStateException().isThrownBy(() -> ledger.reconcileReleased(second));
    }

    @Test
    void duplicateOperationAndBillingReferencesNeverCountTwice() {
        String first = dispatch("4.000000", null);
        ledger.settle(first, new BigDecimal("1.000000"), MODEL, 18, 6, "synthetic-duplicate-bill");
        String second = dispatch("4.000000", null);
        assertThatIllegalStateException()
            .isThrownBy(() ->
                ledger.settle(second, new BigDecimal("1.000000"), MODEL, 18, 6, "synthetic-duplicate-bill")
            )
            .withMessage("DUPLICATE_BILLING_REFERENCE");
        assertThat(readState(second)).isEqualTo("DISPATCHING");
        assertThat(hold(first, UUID.randomUUID(), "1.000000")).isEqualTo(
            new Reservation(false, "DUPLICATE_OPERATION_KEY", "SETTLED")
        );
        assertThat(hold(second, null, "1.000000")).isEqualTo(
            new Reservation(false, "DUPLICATE_OPERATION_KEY", "DISPATCHING")
        );
        assertThat(
            jdbc.queryForObject("SELECT count(*) FROM cost_entry WHERE state = 'SETTLED'", Long.class)
        ).isEqualTo(1L);
    }

    @Test
    void recordsRealOverageAndFreezesPaidDispatch() {
        String key = dispatch("1.000000", null);
        ledger.settle(key, new BigDecimal("1.000001"), MODEL, 18, 6, "synthetic-overage-bill");
        assertSettlement(key, "1.000001", "synthetic-overage-bill");
        assertFrozen();
        assertThat(hold(key(), null, "1.000000").allowed()).isFalse();
    }

    @Test
    void frozenGatePreventsDispatchOfAnExistingHold() {
        String key = key();
        assertThat(hold(key, null, "1.000000").allowed()).isTrue();
        jdbc.update("UPDATE project_budget SET execution_gate_enabled = FALSE WHERE id = 1");
        assertThat(ledger.markDispatching(key)).isFalse();
        assertThat(readState(key)).isEqualTo("HELD");
    }

    @Test
    void settlementFreezesWhenARevisedEnvelopeCeilingIsExceeded() {
        UUID envelope = envelope("10.000000");
        String key = dispatch("8.000000", envelope);
        jdbc.update("UPDATE budget_envelope SET authorized_ceiling = 5.000000 WHERE id = ?", envelope);
        ledger.settle(key, new BigDecimal("8.000000"), MODEL, 18, 6, "synthetic-envelope-bill");
        assertSettlement(key, "8.000000", "synthetic-envelope-bill");
        assertFrozen();
    }

    @Test
    void importedCostsUseSameCapAndDeduplicateWithoutFurtherExposure() {
        String key = key();
        var amount = new BigDecimal("20.000000");
        ledger.recordNonAiImport(key, null, amount, "external", "synthetic-import-bill");
        assertThat(readState(key)).isEqualTo("SETTLED");
        assertThat(
            jdbc.queryForObject("SELECT kind FROM cost_entry WHERE operation_key = ?", String.class, key)
        ).isEqualTo("NON_AI_IMPORT");
        assertThat(
            jdbc.queryForObject(
                "SELECT actual_settled FROM cost_entry WHERE operation_key = ?",
                BigDecimal.class,
                key
            )
        ).isEqualByComparingTo(amount);
        assertFrozen();
        assertThatIllegalStateException()
            .isThrownBy(() ->
                ledger.recordNonAiImport(key, null, amount, "external", "synthetic-import-bill")
            )
            .withMessage("DUPLICATE_OPERATION_KEY");
        assertThatIllegalStateException()
            .isThrownBy(() ->
                ledger.recordNonAiImport(key(), null, amount, "external", "synthetic-import-bill")
            )
            .withMessage("DUPLICATE_BILLING_REFERENCE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cost_entry", Long.class)).isEqualTo(1L);
    }

    private record Attempt(String key, Reservation reservation) {}

    private List<Attempt> raceHolds(UUID envelope, String amount) throws Exception {
        var threads = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        var go = new CountDownLatch(1);
        try {
            var a = threads.submit(() -> raceAttempt(envelope, amount, ready, go));
            var b = threads.submit(() -> raceAttempt(envelope, amount, ready, go));
            assertThat(ready.await(RACE_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            return List.of(
                a.get(RACE_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                b.get(RACE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            );
        } finally {
            go.countDown();
            threads.shutdownNow();
        }
    }

    private Attempt raceAttempt(UUID envelope, String amount, CountDownLatch ready, CountDownLatch go)
        throws InterruptedException {
        String key = key();
        ready.countDown();
        if (!go.await(RACE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Race did not start");
        }
        return new Attempt(key, hold(key, envelope, amount));
    }

    private String dispatch(String amount, UUID envelope) {
        String key = key();
        assertThat(hold(key, envelope, amount).allowed()).isTrue();
        assertThat(ledger.markDispatching(key)).isTrue();
        return key;
    }

    private Reservation hold(String key, UUID envelope, String amount) {
        return ledger.reserveHeld(key, "AI_EXTRACTION", envelope, new BigDecimal(amount), "openai", MODEL);
    }

    private UUID envelope(String ceiling) {
        UUID id = UUID.randomUUID();
        jdbc.update(
            "INSERT INTO budget_envelope(id, purpose, authorized_ceiling) VALUES (?, ?, ?)",
            id,
            "ledger-concurrency-fixture",
            new BigDecimal(ceiling)
        );
        return id;
    }

    private String readState(String key) {
        return jdbc.queryForObject("SELECT state FROM cost_entry WHERE operation_key = ?", String.class, key);
    }

    private void assertSettlement(String key, String actual, String billingRef) {
        assertThat(readState(key)).isEqualTo("SETTLED");
        assertThat(
            jdbc.queryForObject(
                "SELECT actual_settled FROM cost_entry WHERE operation_key = ?",
                BigDecimal.class,
                key
            )
        ).isEqualByComparingTo(actual);
        assertThat(
            jdbc.queryForObject(
                "SELECT billing_ref FROM cost_entry WHERE operation_key = ?",
                String.class,
                key
            )
        ).isEqualTo(billingRef);
        assertThat(
            jdbc.queryForObject(
                """
                SELECT model_usage_json = '{"modelVersion":"gpt-4o-mini","inputTokens":18,"outputTokens":6}'::jsonb
                FROM cost_entry WHERE operation_key = ?
                """,
                Boolean.class,
                key
            )
        ).isTrue();
    }

    private void assertFrozen() {
        assertThat(
            jdbc.queryForObject(
                "SELECT execution_gate_enabled FROM project_budget WHERE id = 1",
                Boolean.class
            )
        ).isFalse();
    }

    private static String key() {
        return UUID.randomUUID() + ":1";
    }
}
