package com.talentgraph.ai.aiusage.ledger;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

final class AiUsageLedgerRepository {

    private static final String EXPOSURE = """
        SELECT COALESCE(SUM(CASE
            WHEN state = 'SETTLED' THEN COALESCE(actual_settled, reserved_max)
            WHEN state = 'RELEASED' THEN 0
            ELSE reserved_max
        END), 0)
        FROM cost_entry WHERE project_id = 1
        """;

    record Budget(BigDecimal cap, boolean reconciled, boolean gateEnabled) {}

    record Envelope(UUID id, BigDecimal ceiling) {}

    record Locator(UUID envelopeId) {}

    record Entry(UUID envelopeId, LedgerState state, BigDecimal reserved, String provider) {}

    private final JdbcTemplate jdbc;

    AiUsageLedgerRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Optional<Budget> lockBudget() {
        return jdbc
            .query("""
            SELECT cap_usd, reconciled, execution_gate_enabled
            FROM project_budget WHERE id = 1 FOR UPDATE
            """, (rs, n) -> new Budget(rs.getBigDecimal(1), rs.getBoolean(2), rs.getBoolean(3)))
            .stream()
            .findFirst();
    }

    Optional<Locator> locate(String key) {
        return jdbc
            .query(
                """
                SELECT envelope_id FROM cost_entry WHERE project_id = 1 AND operation_key = ?
                """,
                (rs, n) -> new Locator(rs.getObject(1, UUID.class)),
                key
            )
            .stream()
            .findFirst();
    }

    Optional<Envelope> lockEnvelope(UUID id) {
        return jdbc
            .query(
                """
                SELECT id, authorized_ceiling FROM budget_envelope WHERE project_id = 1 AND id = ? FOR UPDATE
                """,
                (rs, n) -> new Envelope(rs.getObject(1, UUID.class), rs.getBigDecimal(2)),
                id
            )
            .stream()
            .findFirst();
    }

    Optional<Entry> lockEntry(String key) {
        return jdbc
            .query(
                """
                SELECT envelope_id, state, reserved_max, provider
                FROM cost_entry WHERE project_id = 1 AND operation_key = ? FOR UPDATE
                """,
                (rs, n) ->
                    new Entry(
                        rs.getObject(1, UUID.class),
                        LedgerState.valueOf(rs.getString(2)),
                        rs.getBigDecimal(3),
                        rs.getString(4)
                    ),
                key
            )
            .stream()
            .findFirst();
    }

    BigDecimal exposure(UUID envelopeId) {
        return envelopeId == null
            ? jdbc.queryForObject(EXPOSURE, BigDecimal.class)
            : jdbc.queryForObject(EXPOSURE + " AND envelope_id = ?", BigDecimal.class, envelopeId);
    }

    void insertHeld(
        String key,
        String kind,
        UUID envelopeId,
        BigDecimal amount,
        String provider,
        String model
    ) {
        jdbc.update(
            """
            INSERT INTO cost_entry(id, project_id, envelope_id, operation_key, kind, state,
                reserved_max, provider, model_usage_json)
            VALUES (?, 1, ?, ?, ?, 'HELD', ?, ?, jsonb_build_object('modelVersion', CAST(? AS TEXT)))
            """,
            UUID.randomUUID(),
            envelopeId,
            key,
            kind,
            amount,
            provider,
            model
        );
    }

    void insertImport(String key, UUID envelopeId, BigDecimal actual, String provider, String billingRef) {
        jdbc.update(
            """
            INSERT INTO cost_entry(id, project_id, envelope_id, operation_key, kind, state,
                reserved_max, actual_settled, provider, billing_ref)
            VALUES (?, 1, ?, ?, 'NON_AI_IMPORT', 'SETTLED', ?, ?, ?, ?)
            """,
            UUID.randomUUID(),
            envelopeId,
            key,
            actual,
            actual,
            provider,
            billingRef
        );
    }

    boolean billingRefExists(String provider, String billingRef) {
        return (
            billingRef != null &&
            Boolean.TRUE.equals(
                jdbc.queryForObject(
                    """
                    SELECT EXISTS (SELECT 1 FROM cost_entry WHERE provider = ? AND billing_ref = ?)
                    """,
                    Boolean.class,
                    provider,
                    billingRef
                )
            )
        );
    }

    void transition(String key, LedgerState target) {
        jdbc.update(
            """
            UPDATE cost_entry SET state = ?, updated_at = CURRENT_TIMESTAMP
            WHERE project_id = 1 AND operation_key = ?
            """,
            target.name(),
            key
        );
    }

    void settle(
        String key,
        BigDecimal actual,
        String model,
        int inputTokens,
        int outputTokens,
        String billingRef
    ) {
        jdbc.update(
            """
            UPDATE cost_entry SET state = 'SETTLED', actual_settled = ?, billing_ref = ?,
                model_usage_json = jsonb_build_object(
                    'modelVersion', CAST(? AS TEXT), 'inputTokens', CAST(? AS INTEGER),
                    'outputTokens', CAST(? AS INTEGER)), updated_at = CURRENT_TIMESTAMP
            WHERE project_id = 1 AND operation_key = ?
            """,
            actual,
            billingRef,
            model,
            inputTokens,
            outputTokens,
            key
        );
    }

    void freeze() {
        jdbc.update(
            """
            UPDATE project_budget SET execution_gate_enabled = FALSE, updated_at = CURRENT_TIMESTAMP
            WHERE id = 1 AND execution_gate_enabled
            """
        );
    }
}
