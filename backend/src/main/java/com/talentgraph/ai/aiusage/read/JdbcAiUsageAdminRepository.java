package com.talentgraph.ai.aiusage.read;

import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAiUsageAdminRepository {

    static final String OPAQUE_KEY = "[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}:[1-9][0-9]{0,9}";

    private static final String TOTALS_SQL = """
        COALESCE(SUM(COALESCE(ce.actual_settled, ce.reserved_max)) FILTER (WHERE ce.state = 'SETTLED'), 0) AS settled,
        COALESCE(SUM(ce.reserved_max) FILTER (WHERE ce.state IN ('HELD', 'DISPATCHING', 'UNCERTAIN')), 0) AS holds
        """;

    private static final String BUDGET_SQL =
        """
            SELECT p.cap_usd, p.execution_gate_enabled, p.reconciled,
            """ +
        TOTALS_SQL +
        """
            FROM project_budget p LEFT JOIN cost_entry ce ON ce.project_id = p.id
            WHERE p.id = 1 GROUP BY p.id
            """;

    private static final String ENVELOPES_SQL =
        """
            SELECT e.id, e.purpose, e.authorized_ceiling,
            """ +
        TOTALS_SQL +
        """
            FROM budget_envelope e LEFT JOIN cost_entry ce ON ce.project_id = e.project_id AND ce.envelope_id = e.id
            WHERE e.project_id = 1 GROUP BY e.id ORDER BY e.purpose ASC, e.id ASC
            """;

    private static final String ENTRIES_SQL = """
        SELECT kind, envelope_id, created_at, operation_key, state, LEFT(provider, 201) AS provider,
            CASE WHEN jsonb_typeof(model_usage_json->'modelVersion') = 'string'
                THEN LEFT(model_usage_json->>'modelVersion', 201) END AS model_version,
            CASE WHEN jsonb_typeof(model_usage_json->'inputTokens') = 'number'
                THEN LEFT(model_usage_json->>'inputTokens', 11) END AS input_tokens,
            CASE WHEN jsonb_typeof(model_usage_json->'outputTokens') = 'number'
                THEN LEFT(model_usage_json->>'outputTokens', 11) END AS output_tokens,
            reserved_max, actual_settled
        FROM cost_entry
        WHERE project_id = 1 AND kind IN ('AI_EXTRACTION', 'AI_EMBEDDING', 'NON_AI_IMPORT')
          AND CASE WHEN operation_key ~ ? THEN split_part(operation_key, ':', 2)::bigint <= 2147483647 ELSE FALSE END
          AND (CAST(? AS timestamptz) IS NULL OR created_at < ? OR (created_at = ? AND operation_key > ?))
        ORDER BY created_at DESC, operation_key ASC
        LIMIT ?
        """;

    record BudgetRow(
        BigDecimal cap,
        boolean enabled,
        boolean reconciled,
        BigDecimal settled,
        BigDecimal holds
    ) {}

    record EnvelopeRow(UUID id, String purpose, BigDecimal ceiling, BigDecimal settled, BigDecimal holds) {}

    record EntryKey(Instant occurredAt, String operationKey) {}

    record EntryRow(
        String kind,
        UUID envelopeId,
        EntryKey key,
        String state,
        String provider,
        String modelVersion,
        String inputTokens,
        String outputTokens,
        BigDecimal reservedMax,
        BigDecimal actualSettled
    ) {}

    private final ObjectProvider<JdbcTemplate> jdbcProvider;

    JdbcAiUsageAdminRepository(ObjectProvider<JdbcTemplate> jdbcProvider) {
        this.jdbcProvider = jdbcProvider;
    }

    BudgetRow budget() {
        var rows = jdbc().query(BUDGET_SQL, (rs, index) ->
            new BudgetRow(
                rs.getBigDecimal("cap_usd"),
                rs.getBoolean("execution_gate_enabled"),
                rs.getBoolean("reconciled"),
                rs.getBigDecimal("settled"),
                rs.getBigDecimal("holds")
            )
        );
        return rows.stream().findFirst().orElseThrow(JdbcAiUsageAdminRepository::unavailable);
    }

    List<EnvelopeRow> envelopes() {
        return jdbc().query(ENVELOPES_SQL, (rs, index) ->
            new EnvelopeRow(
                rs.getObject("id", UUID.class),
                rs.getString("purpose"),
                rs.getBigDecimal("authorized_ceiling"),
                rs.getBigDecimal("settled"),
                rs.getBigDecimal("holds")
            )
        );
    }

    List<EntryRow> entries(EntryKey after, int limit) {
        OffsetDateTime time = after == null ? null : after.occurredAt().atOffset(ZoneOffset.UTC);
        String key = after == null ? null : after.operationKey();
        return jdbc().query(
            ENTRIES_SQL,
            (rs, index) -> entry(rs),
            "^" + OPAQUE_KEY + "$",
            time,
            time,
            time,
            key,
            limit
        );
    }

    private static EntryRow entry(ResultSet row) throws SQLException {
        return new EntryRow(
            row.getString("kind"),
            row.getObject("envelope_id", UUID.class),
            new EntryKey(
                row.getObject("created_at", OffsetDateTime.class).toInstant(),
                row.getString("operation_key")
            ),
            row.getString("state"),
            row.getString("provider"),
            row.getString("model_version"),
            row.getString("input_tokens"),
            row.getString("output_tokens"),
            row.getBigDecimal("reserved_max"),
            row.getBigDecimal("actual_settled")
        );
    }

    private JdbcTemplate jdbc() {
        JdbcTemplate jdbc = jdbcProvider.getIfAvailable();
        if (jdbc == null) throw unavailable();
        return jdbc;
    }

    private static ApiException unavailable() {
        return new ApiException(ApiErrorCode.TEMPORARILY_UNAVAILABLE, 5);
    }
}
