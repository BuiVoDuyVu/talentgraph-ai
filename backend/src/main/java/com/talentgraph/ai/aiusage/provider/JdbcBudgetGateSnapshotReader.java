package com.talentgraph.ai.aiusage.provider;

import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * PostgreSQL-backed reader for {@code project_budget} and aggregate {@code cost_entry} exposure.
 * Counts {@code HELD}, {@code DISPATCHING}, and {@code UNCERTAIN} at full {@code reserved_max}
 * and {@code SETTLED} at {@code COALESCE(actual_settled, reserved_max)}; {@code RELEASED} counts 0.
 * When no {@link JdbcTemplate} is configured (DB-less test slices), returns {@link Optional#empty()}
 * so paid dispatch fails closed.
 */
@Component
public class JdbcBudgetGateSnapshotReader implements BudgetGateSnapshotReader {

    private static final String SNAPSHOT_SQL = """
        SELECT
            pb.cap_usd,
            pb.reconciled,
            pb.execution_gate_enabled,
            COALESCE((
                SELECT SUM(
                    CASE
                        WHEN ce.state = 'SETTLED' THEN COALESCE(ce.actual_settled, ce.reserved_max)
                        WHEN ce.state = 'RELEASED' THEN 0
                        ELSE ce.reserved_max
                    END
                )
                FROM cost_entry ce
                WHERE ce.project_id = pb.id
            ), 0) AS total_exposure_usd
        FROM project_budget pb
        WHERE pb.id = 1
        """;

    private final ObjectProvider<JdbcTemplate> jdbcProvider;

    public JdbcBudgetGateSnapshotReader(ObjectProvider<JdbcTemplate> jdbcProvider) {
        this.jdbcProvider = jdbcProvider;
    }

    @Override
    public Optional<BudgetSnapshot> readSnapshot() {
        JdbcTemplate jdbc = jdbcProvider.getIfAvailable();
        if (jdbc == null) {
            return Optional.empty();
        }
        List<BudgetSnapshot> rows = jdbc.query(SNAPSHOT_SQL, (rs, rowNum) ->
            new BudgetSnapshot(
                rs.getBigDecimal("cap_usd"),
                rs.getBoolean("reconciled"),
                rs.getBoolean("execution_gate_enabled"),
                rs.getBigDecimal("total_exposure_usd")
            )
        );
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }
}
