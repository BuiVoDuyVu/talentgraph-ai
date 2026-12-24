package com.talentgraph.ai.identity;

import static com.talentgraph.ai.shared.api.ApiErrorCode.*;

import com.talentgraph.ai.identity.AccessTokens.Role;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.ports.DiscoveryCacheInvalidationPort;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminPopulationGuard {

    private final JdbcTemplate db;
    private final Passwords passwords;
    private final DiscoveryCacheInvalidationPort invalidation;

    AdminPopulationGuard(
        DiscoveryCacheInvalidationPort invalidation,
        @Lazy JdbcTemplate db,
        Passwords passwords
    ) {
        this.invalidation = invalidation;
        this.db = db;
        this.passwords = passwords;
    }

    private void serialize() {
        db.execute("SELECT pg_advisory_xact_lock(840016)");
    }

    @Transactional
    public UUID provision(String login, String password, String roleName) {
        var role = Role.valueOf(roleName);
        var name = Passwords.login(login);
        Passwords.validate(password, 12);
        String digest = passwords.hash(password);
        serialize();
        var id = UUID.randomUUID();
        db.update(
            "INSERT INTO account(id,login,password_digest,role) VALUES (?,?,?,?)",
            id,
            name,
            digest,
            role.name()
        );
        return id;
    }

    @Transactional
    public UUID change(UUID id, String roleName, boolean enabled, String reason) {
        if (
            reason == null ||
            !(enabled
                    ? java.util.Set.of("ACCESS_RESTORED", "POLICY_VIOLATION")
                    : java.util.Set.of("POLICY_VIOLATION", "SYNTHETIC_CHECK_FAILED")).contains(reason)
        ) throw Passwords.invalid();
        var next = Role.valueOf(roleName);
        serialize();
        var rows = db.queryForList("SELECT role,enabled FROM account WHERE id=? FOR UPDATE", id);
        if (rows.isEmpty()) throw new ApiException(NOT_FOUND, null);
        var old = rows.getFirst();
        boolean oldEnabled = Boolean.TRUE.equals(old.get("enabled"));
        if (!oldEnabled && enabled && !"ACCESS_RESTORED".equals(reason)) throw Passwords.invalid();
        if (
            "ADMIN".equals(old.get("role")) &&
            oldEnabled &&
            (!enabled || next != Role.ADMIN) &&
            db.queryForObject("SELECT count(*) FROM account WHERE enabled AND role='ADMIN'", Long.class) == 1L
        ) throw new ApiException(INVALID_STATE, null);
        int changed = db.update(
            """
            UPDATE account SET role=?,enabled=?,session_epoch=session_epoch+1,updated_at=clock_timestamp()
            WHERE id=? AND (role<>? OR enabled<>?)
            """,
            next.name(),
            enabled,
            id,
            next.name(),
            enabled
        );
        if (changed == 0) throw new ApiException(INVALID_STATE, null);
        invalidation.account(id);
        UUID auditId = UUID.randomUUID();
        db.update(
            """
            INSERT INTO audit_event(id,action_type,reason_code,correlation_id,target_type,target_ref)
            VALUES (?,'OFFLINE_ACCOUNT_CHANGE',?,?,'ACCOUNT',?)
            """,
            auditId,
            reason,
            UUID.randomUUID(),
            UUID.randomUUID().toString()
        );
        return auditId;
    }
}
