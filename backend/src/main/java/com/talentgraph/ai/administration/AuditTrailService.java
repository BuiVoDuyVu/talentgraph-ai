package com.talentgraph.ai.administration;

import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.api.PageResponse;
import com.talentgraph.ai.shared.ports.AuditEventRecorder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditTrailService implements AuditEventRecorder {

    public record AuditView(
        UUID auditId,
        String action,
        String targetKind,
        String targetToken,
        UUID correlationId,
        String reasonCode,
        Instant occurredAt
    ) {}

    private static final Set<String> EPHEMERAL_KEY_PROFILES = Set.of("local", "test", "postgres-it");

    private final JdbcTemplate db;
    private final KeysetCursor cursors;
    private final byte[] pseudonymKey;

    public AuditTrailService(@Lazy JdbcTemplate db, KeysetCursor cursors, Environment env) {
        this.db = db;
        this.cursors = cursors;
        this.pseudonymKey = resolveKey(env);
    }

    private static byte[] resolveKey(Environment env) {
        String configured = env.getProperty("app.audit.pseudonym-hmac-key", "");
        if (!configured.isBlank() && !configured.strip().startsWith("CHANGE_ME_LOCAL_")) {
            return configured.getBytes(StandardCharsets.UTF_8);
        }
        String[] active = env.getActiveProfiles();
        String[] effective = active.length > 0 ? active : env.getDefaultProfiles();
        if (effective.length == 0 || !Arrays.stream(effective).allMatch(EPHEMERAL_KEY_PROFILES::contains)) {
            throw new IllegalStateException("Missing app.audit.pseudonym-hmac-key in non-local environment");
        }
        byte[] ephemeral = new byte[32];
        new SecureRandom().nextBytes(ephemeral);
        return ephemeral;
    }

    public String opaqueToken(String domain, UUID id) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(pseudonymKey, "HmacSHA256"));
            byte[] raw = mac.doFinal(("tg-audit-v1:" + domain + ":" + id).getBytes(StandardCharsets.UTF_8));
            return domain.toLowerCase(java.util.Locale.ROOT) + "_" + HexFormat.of().formatHex(raw, 0, 12);
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /**
     * Appends one minimized audit event using plain INSERT (no RETURNING), matching talentgraph_app INSERT-only grants.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID recordEvent(
        String action,
        String reasonCode,
        UUID correlationId,
        UUID actorAccountId,
        String targetKind,
        UUID targetId
    ) {
        UUID auditId = UUID.randomUUID();
        String actorRef = opaqueToken("actor", actorAccountId);
        String targetToken = opaqueToken(targetKind, targetId);
        db.update(
            """
            INSERT INTO audit_event(id, action_type, reason_code, correlation_id,
                                    actor_ref, target_type, target_ref, metadata_json)
            VALUES (?, ?, ?, ?, ?, ?, ?, '{}'::jsonb)
            """,
            auditId,
            action,
            reasonCode,
            correlationId,
            actorRef,
            targetKind,
            targetToken
        );
        return auditId;
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditView> listRedacted(
        UUID adminAccountId,
        String action,
        String targetToken,
        Instant from,
        Instant to,
        String cursor,
        Integer rawLimit
    ) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw ApiException.invalidField("to");
        }
        int limit = PageResponse.parseLimit(rawLimit);
        String filtersHash = KeysetCursor.sha256Hex(
            (action == null ? "" : action) +
                "\n" +
                (targetToken == null ? "" : targetToken) +
                "\n" +
                (from == null ? "" : from.toString()) +
                "\n" +
                (to == null ? "" : to.toString())
        );
        String scope = "ADMIN:" + adminAccountId;
        String route = "/api/v1/admin/audit-events";
        String afterKey = cursors.decode(cursor, scope, route, filtersHash, "id:asc", "v1");
        UUID afterId = afterKey == null ? null : parseCursorUuid(afterKey);

        StringBuilder sql = new StringBuilder(
            """
            SELECT id, action_type, reason_code, occurred_at, correlation_id, target_type, target_ref
            FROM audit_event_redacted
            WHERE reason_code IS NOT NULL
            """
        );
        List<Object> params = new ArrayList<>();
        if (action != null) {
            sql.append(" AND action_type = ?");
            params.add(action);
        }
        if (targetToken != null) {
            sql.append(" AND target_ref = ?");
            params.add(targetToken);
        }
        if (from != null) {
            sql.append(" AND occurred_at >= ?");
            params.add(Timestamp.from(from));
        }
        if (to != null) {
            sql.append(" AND occurred_at < ?");
            params.add(Timestamp.from(to));
        }
        if (afterId != null) {
            sql.append(" AND id > ?");
            params.add(afterId);
        }
        sql.append(" ORDER BY id ASC LIMIT ?");
        params.add(limit + 1);

        var rows = db.query(sql.toString(), this::mapRow, params.toArray());
        boolean hasMore = rows.size() > limit;
        List<AuditView> pageItems = hasMore ? rows.subList(0, limit) : rows;
        String nextCursor = hasMore
            ? cursors.encode(
                scope,
                route,
                filtersHash,
                "id:asc",
                "v1",
                pageItems.getLast().auditId().toString()
            )
            : null;
        return new PageResponse<>(pageItems, new PageResponse.PageMeta(limit, hasMore, nextCursor));
    }

    private AuditView mapRow(ResultSet rs, int index) throws SQLException {
        return new AuditView(
            rs.getObject("id", UUID.class),
            rs.getString("action_type"),
            rs.getString("target_type"),
            rs.getString("target_ref"),
            rs.getObject("correlation_id", UUID.class),
            rs.getString("reason_code"),
            rs.getTimestamp("occurred_at").toInstant()
        );
    }

    private static UUID parseCursorUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException invalid) {
            throw new ApiException(com.talentgraph.ai.shared.api.ApiErrorCode.INVALID_CURSOR, null);
        }
    }
}
