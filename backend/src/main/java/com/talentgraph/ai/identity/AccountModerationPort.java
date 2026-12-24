package com.talentgraph.ai.identity;

import static com.talentgraph.ai.shared.api.ApiErrorCode.*;

import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.ports.DiscoveryCacheInvalidationPort;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountModerationPort {

    private static final long ADMIN_POPULATION_ADVISORY_LOCK = 840016L;

    public record AccountSnapshot(UUID accountId, ActorRole role, boolean enabled, long sessionEpoch) {}

    private final JdbcTemplate db;

    private final DiscoveryCacheInvalidationPort invalidation;

    public AccountModerationPort(DiscoveryCacheInvalidationPort invalidation, @Lazy JdbcTemplate db) {
        this.db = db;
        this.invalidation = invalidation;
    }

    private AccountSnapshot mapRow(ResultSet rs, int index) throws SQLException {
        return new AccountSnapshot(
            rs.getObject("id", UUID.class),
            ActorRole.valueOf(rs.getString("role")),
            rs.getBoolean("enabled"),
            rs.getLong("session_epoch")
        );
    }

    /**
     * Re-verifies caller account and session authority under TG-005 canonical locks (account -> session)
     * using clock_timestamp() after lock acquisition.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireLiveUnderLock(AuthenticatedPrincipal principal, boolean exclusiveAccountLock) {
        String lockClause = exclusiveAccountLock ? "FOR UPDATE" : "FOR SHARE";
        var acctRows = db.query(
            "SELECT id, role, enabled, session_epoch FROM account WHERE id = ? " + lockClause,
            this::mapRow,
            principal.accountId()
        );
        verifyLiveActorAndSession(principal, acctRows.isEmpty() ? null : acctRows.getFirst());
    }

    /**
     * Locks caller account and an optional subject candidate account in deterministic unsigned PostgreSQL UUID order
     * (TG-005), re-verifies caller account and session liveness, and returns whether the subject is an enabled CANDIDATE.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean requireLiveAndCheckCandidateEnabled(AuthenticatedPrincipal actor, UUID subjectAccountId) {
        if (subjectAccountId == null) {
            requireLiveUnderLock(actor, false);
            return false;
        }
        AccountSnapshot actorRow;
        AccountSnapshot subjectRow;
        if (actor.accountId().equals(subjectAccountId)) {
            var rows = lockAccount(actor.accountId(), false);
            actorRow = rows.isEmpty() ? null : rows.getFirst();
            subjectRow = actorRow;
        } else if (compareUnsigned(actor.accountId(), subjectAccountId) < 0) {
            var aRows = lockAccount(actor.accountId(), false);
            var sRows = lockAccount(subjectAccountId, false);
            actorRow = aRows.isEmpty() ? null : aRows.getFirst();
            subjectRow = sRows.isEmpty() ? null : sRows.getFirst();
        } else {
            var sRows = lockAccount(subjectAccountId, false);
            var aRows = lockAccount(actor.accountId(), false);
            actorRow = aRows.isEmpty() ? null : aRows.getFirst();
            subjectRow = sRows.isEmpty() ? null : sRows.getFirst();
        }
        verifyLiveActorAndSession(actor, actorRow);
        return subjectRow != null && subjectRow.enabled() && subjectRow.role() == ActorRole.CANDIDATE;
    }

    private void verifyLiveActorAndSession(AuthenticatedPrincipal principal, AccountSnapshot account) {
        if (
            account == null ||
            !account.enabled() ||
            account.role() != principal.role() ||
            account.sessionEpoch() != principal.epoch()
        ) {
            throw new ApiException(UNAUTHENTICATED, null);
        }
        var liveSessions = db.queryForList(
            """
            SELECT id FROM session
            WHERE id = ? AND account_id = ? AND revoked_at IS NULL
              AND epoch_at_issue = ? AND expires_at > clock_timestamp()
            FOR SHARE
            """,
            UUID.class,
            principal.sessionId(),
            principal.accountId(),
            account.sessionEpoch()
        );
        if (liveSessions.isEmpty()) {
            throw new ApiException(UNAUTHENTICATED, null);
        }
    }

    public List<AccountSnapshot> listAccounts(UUID afterId, int fetchLimit) {
        if (afterId == null) {
            return db.query(
                """
                SELECT id, role, enabled, session_epoch
                FROM account
                ORDER BY id ASC
                LIMIT ?
                """,
                this::mapRow,
                fetchLimit
            );
        }
        return db.query(
            """
            SELECT id, role, enabled, session_epoch
            FROM account
            WHERE id > ?
            ORDER BY id ASC
            LIMIT ?
            """,
            this::mapRow,
            afterId,
            fetchLimit
        );
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public AccountSnapshot toggleEnabled(
        AuthenticatedPrincipal actor,
        UUID targetAccountId,
        boolean enabled,
        long expectedSessionEpoch
    ) {
        // Shared transaction advisory lock serializes every enabled-admin population change.
        db.execute("SELECT pg_advisory_xact_lock(" + ADMIN_POPULATION_ADVISORY_LOCK + ")");

        // Lock actor and target account rows in deterministic UUID order (TG-005), then actor session.
        AccountSnapshot actorRow;
        AccountSnapshot targetRow;
        if (actor.accountId().equals(targetAccountId)) {
            var rows = lockAccount(targetAccountId, true);
            actorRow = rows.isEmpty() ? null : rows.getFirst();
            targetRow = actorRow;
        } else if (compareUnsigned(actor.accountId(), targetAccountId) < 0) {
            var aRows = lockAccount(actor.accountId(), false);
            var tRows = lockAccount(targetAccountId, true);
            actorRow = aRows.isEmpty() ? null : aRows.getFirst();
            targetRow = tRows.isEmpty() ? null : tRows.getFirst();
        } else {
            var tRows = lockAccount(targetAccountId, true);
            var aRows = lockAccount(actor.accountId(), false);
            actorRow = aRows.isEmpty() ? null : aRows.getFirst();
            targetRow = tRows.isEmpty() ? null : tRows.getFirst();
        }

        // Verify caller authority under locks before checking target existence/epoch/state.
        verifyLiveActorAndSession(actor, actorRow);

        if (targetRow == null) {
            throw new ApiException(NOT_FOUND, null);
        }
        if (targetRow.sessionEpoch() != expectedSessionEpoch) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        if (targetRow.enabled() == enabled) {
            throw new ApiException(INVALID_STATE, null);
        }
        if (targetRow.role() == ActorRole.ADMIN && targetRow.enabled() && !enabled) {
            Long enabledAdmins = db.queryForObject(
                "SELECT count(*) FROM account WHERE enabled = TRUE AND role = 'ADMIN'",
                Long.class
            );
            if (enabledAdmins == null || enabledAdmins <= 1L) {
                throw new ApiException(INVALID_STATE, null);
            }
        }
        long nextEpoch = targetRow.sessionEpoch() + 1L;
        int updated = db.update(
            """
            UPDATE account
            SET enabled = ?, session_epoch = ?, updated_at = clock_timestamp()
            WHERE id = ? AND session_epoch = ?
            """,
            enabled,
            nextEpoch,
            targetAccountId,
            expectedSessionEpoch
        );
        if (updated != 1) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        invalidation.account(targetAccountId);
        return new AccountSnapshot(targetAccountId, targetRow.role(), enabled, nextEpoch);
    }

    private List<AccountSnapshot> lockAccount(UUID id, boolean exclusive) {
        String lockClause = exclusive ? "FOR UPDATE" : "FOR SHARE";
        return db.query(
            "SELECT id, role, enabled, session_epoch FROM account WHERE id = ? " + lockClause,
            this::mapRow,
            id
        );
    }

    private static int compareUnsigned(UUID a, UUID b) {
        int msb = Long.compareUnsigned(a.getMostSignificantBits(), b.getMostSignificantBits());
        return msb != 0
            ? msb
            : Long.compareUnsigned(a.getLeastSignificantBits(), b.getLeastSignificantBits());
    }
}
