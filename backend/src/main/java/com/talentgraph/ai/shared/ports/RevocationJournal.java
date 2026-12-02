package com.talentgraph.ai.shared.ports;

import java.time.Instant;
import java.util.UUID;

/**
 * Authenticated append-only local revocation journal synchronized with PostgreSQL revocation_cursor.
 */
public interface RevocationJournal {

    enum ActionType {
        DELETE_PROFILE,
        DELETE_RESUME,
        OPT_OUT_PROFILE,
        SUPPRESS_JOB,
        DISABLE_ACCOUNT,
        DISABLE_COMPANY,
        REVOKE_MEMBERSHIP
    }

    enum TargetScope {
        PROFILE,
        RESUME,
        JOB,
        ACCOUNT,
        COMPANY,
        MEMBERSHIP
    }

    record AppendResult(long sequence, String macHex) {}

    /**
     * Appends and fsyncs a conservative revocation tombstone before SQL commit, updating revocation_cursor
     * inside the caller's active SQL transaction. Throws ApiException(TEMPORARILY_UNAVAILABLE) if append/fsync fails.
     */
    AppendResult appendAndAdvanceCursor(
            ActionType actionType,
            TargetScope targetScope,
            UUID targetId,
            String incarnationOrEpoch,
            Instant revokedAtUtc,
            UUID ownerAccountId);

    /**
     * Verifies journal integrity against the checkpoint and replays any unapplied suffix beyond revocation_cursor.
     * Leaves readiness closed if verification or replay fails.
     */
    boolean verifyAndReconcile();
}
