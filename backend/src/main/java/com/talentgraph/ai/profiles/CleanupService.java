package com.talentgraph.ai.profiles;

import static com.talentgraph.ai.shared.api.ApiErrorCode.*;

import com.talentgraph.ai.identity.AccountModerationPort;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.profiles.CleanupModels.*;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.api.PageResponse;
import com.talentgraph.ai.shared.ports.ApplicationPurgePort;
import com.talentgraph.ai.shared.ports.DiscoveryCacheInvalidationPort;
import com.talentgraph.ai.shared.ports.ResumeLifecyclePort;
import com.talentgraph.ai.shared.ports.RevocationJournal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Owns FR-18 / UC-14 deletion admission, D1/D2 immediate revocation, durable revocation journal
 * recording, and owner-bound cleanup receipt queries.
 */
@Service
public class CleanupService {

    private final JdbcTemplate db;
    private final AccountModerationPort identityPort;
    private final ResumeLifecyclePort resumeLifecycle;
    private final ApplicationPurgePort applicationPurge;
    private final ProfileDiscoverySync discovery;
    private final RevocationJournal journal;
    private final CleanupProcessor processor;
    private final KeysetCursor cursors;
    private final Clock clock;

    private final DiscoveryCacheInvalidationPort invalidation;

    public CleanupService(
        DiscoveryCacheInvalidationPort invalidation,
        @Lazy JdbcTemplate db,
        AccountModerationPort identityPort,
        ResumeLifecyclePort resumeLifecycle,
        ApplicationPurgePort applicationPurge,
        ProfileDiscoverySync discovery,
        RevocationJournal journal,
        CleanupProcessor processor,
        KeysetCursor cursors,
        Clock clock
    ) {
        this.db = db;
        this.invalidation = invalidation;
        this.identityPort = identityPort;
        this.resumeLifecycle = resumeLifecycle;
        this.applicationPurge = applicationPurge;
        this.discovery = discovery;
        this.journal = journal;
        this.processor = processor;
        this.cursors = cursors;
        this.clock = clock;
    }

    @Transactional
    public DeletionOutcome requestResumeDeletion(AuthenticatedPrincipal principal, UUID resumeId) {
        // Lock account exclusively then session in TG-005 order to serialize with overlapping profile deletion.
        identityPort.requireLiveUnderLock(principal, true);
        UUID accountId = principal.accountId();

        // Check existing owner receipt FIRST (survives anchor purge and supports 202/200 idempotent replay).
        CleanupReceiptView existing = findOwnerReceipt(accountId, "RESUME", resumeId);
        if (existing != null) {
            boolean done = "COMPLETED".equals(existing.state());
            if (!done && ("PENDING".equals(existing.state()) || "FAILED".equals(existing.state()))) {
                scheduleAfterCommit(existing.cleanupId());
            }
            return new DeletionOutcome(existing, done);
        }

        var profileRows = db.queryForList(
            "SELECT id FROM profile WHERE account_id = ? AND revoked_at IS NULL FOR UPDATE",
            UUID.class,
            accountId
        );
        if (profileRows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        UUID profileId = profileRows.getFirst();

        // Lock and revoke resume + cancel PENDING/PROCESSING jobs.
        var revoked = resumeLifecycle.revokeResumeUnderLock(profileId, resumeId);
        if (revoked == null) {
            throw new ApiException(NOT_FOUND, null);
        }

        // D2: Immediately remove EXTRACTION_ACCEPTED facts derived from this resume; keep OWNER_AUTHORED facts.
        int deletedFacts = db.update(
            """
            DELETE FROM profile_fact
            WHERE profile_id = ? AND provenance_kind = 'EXTRACTION_ACCEPTED'
              AND extraction_id IN (SELECT id FROM processing_job WHERE resume_id = ?)
            """,
            profileId,
            resumeId
        );
        if (deletedFacts > 0) {
            db.update(
                "UPDATE profile SET revision = revision + 1, updated_at = clock_timestamp() WHERE id = ?",
                profileId
            );
        }

        UUID cleanupId = UUID.randomUUID();
        String initialReceipts = processor.encodeReceipts(
            new CleanupProcessor.ReceiptState("PENDING", "PENDING", "DONE", List.of(revoked.objectKey()))
        );
        Instant requestedAt = db
            .query(
                """
                INSERT INTO cleanup(id, owner_account_id, target_id, target_scope, profile_id, resume_id,
                                    state, generation, next_attempt_at, step_receipts, requested_at, updated_at)
                VALUES (?, ?, ?, 'RESUME', ?, ?, 'PENDING', 0, clock_timestamp(), ?::jsonb,
                        clock_timestamp(), clock_timestamp())
                RETURNING requested_at
                """,
                (rs, i) -> rs.getObject(1, OffsetDateTime.class).toInstant(),
                cleanupId,
                accountId,
                resumeId,
                profileId,
                resumeId,
                initialReceipts
            )
            .getFirst();

        // Refresh only the surviving eligible fields after the cleanup lock (TG-005 order).
        discovery.refreshAfterResumeDeletion(profileId);

        // Append & fsync conservative tombstone BEFORE SQL commit (advancing revocation_cursor atomically).
        invalidation.account(accountId);
        journal.appendAndAdvanceCursor(
            RevocationJournal.ActionType.DELETE_RESUME,
            RevocationJournal.TargetScope.RESUME,
            resumeId,
            "rev:" + revoked.sourceRevision(),
            clock.instant(),
            accountId
        );

        scheduleAfterCommit(cleanupId);
        return new DeletionOutcome(
            buildReceipt(
                cleanupId,
                "RESUME",
                resumeId,
                "PENDING",
                new CleanupProcessor.ReceiptState("PENDING", "PENDING", "DONE", List.of()),
                requestedAt,
                null
            ),
            false
        );
    }

    @Transactional
    public DeletionOutcome requestProfileDeletion(AuthenticatedPrincipal principal, UUID targetProfileId) {
        // Lock account exclusively then session in TG-005 order to serialize with profile recreation & resume cleanup.
        identityPort.requireLiveUnderLock(principal, true);
        UUID accountId = principal.accountId();

        // Check existing owner receipt for this exact targetProfileId FIRST (protects replacement profiles!).
        CleanupReceiptView existing = findOwnerReceipt(accountId, "PROFILE", targetProfileId);
        if (existing != null) {
            boolean done = "COMPLETED".equals(existing.state());
            if (!done && ("PENDING".equals(existing.state()) || "FAILED".equals(existing.state()))) {
                scheduleAfterCommit(existing.cleanupId());
            }
            return new DeletionOutcome(existing, done);
        }

        var profileRows = db.queryForList(
            "SELECT id FROM profile WHERE id = ? AND account_id = ? AND revoked_at IS NULL FOR UPDATE",
            UUID.class,
            targetProfileId,
            accountId
        );
        if (profileRows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }

        // Revoke profile visibility immediately.
        db.update(
            """
            UPDATE profile
            SET revoked_at = clock_timestamp(),
                discovery_opt_in = FALSE,
                updated_at = clock_timestamp()
            WHERE id = ?
            """,
            targetProfileId
        );

        // D1: Freeze all applications linked to this profile immediately before physical purge.
        applicationPurge.freezeApplicationsForProfile(targetProfileId);

        // Revoke all owned resumes & fence all processing jobs in deterministic order.
        var revokedResumes = resumeLifecycle.revokeAllForProfileUnderLock(targetProfileId);
        Set<String> allObjectKeys = new LinkedHashSet<>();
        for (var ref : revokedResumes) {
            if (ref.objectKey() != null && !ref.objectKey().isBlank()) {
                allObjectKeys.add(ref.objectKey());
            }
        }
        // Also collect any remaining objectKeys from unfinished child RESUME cleanups.
        var childReceipts = db.queryForList(
            """
            SELECT step_receipts::text FROM cleanup
            WHERE profile_id = ? AND target_scope = 'RESUME' AND state <> 'COMPLETED'
            ORDER BY id ASC
            FOR UPDATE
            """,
            String.class,
            targetProfileId
        );
        for (String raw : childReceipts) {
            allObjectKeys.addAll(processor.parseReceipts(raw).objectKeys());
        }

        UUID cleanupId = UUID.randomUUID();
        String initialReceipts = processor.encodeReceipts(
            new CleanupProcessor.ReceiptState("PENDING", "PENDING", "DONE", List.copyOf(allObjectKeys))
        );
        Instant requestedAt = db
            .query(
                """
                INSERT INTO cleanup(id, owner_account_id, target_id, target_scope, profile_id, resume_id,
                                    state, generation, next_attempt_at, step_receipts, requested_at, updated_at)
                VALUES (?, ?, ?, 'PROFILE', ?, NULL, 'PENDING', 0, clock_timestamp(), ?::jsonb,
                        clock_timestamp(), clock_timestamp())
                RETURNING requested_at
                """,
                (rs, i) -> rs.getObject(1, OffsetDateTime.class).toInstant(),
                cleanupId,
                accountId,
                targetProfileId,
                targetProfileId,
                initialReceipts
            )
            .getFirst();

        // Synchronously invalidate search_document / embedding.
        discovery.invalidate(targetProfileId);

        // Append & fsync conservative tombstone BEFORE SQL commit.
        invalidation.account(accountId);
        journal.appendAndAdvanceCursor(
            RevocationJournal.ActionType.DELETE_PROFILE,
            RevocationJournal.TargetScope.PROFILE,
            targetProfileId,
            targetProfileId.toString(),
            clock.instant(),
            accountId
        );

        scheduleAfterCommit(cleanupId);
        return new DeletionOutcome(
            buildReceipt(
                cleanupId,
                "PROFILE",
                targetProfileId,
                "PENDING",
                new CleanupProcessor.ReceiptState("PENDING", "PENDING", "DONE", List.of()),
                requestedAt,
                null
            ),
            false
        );
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<CleanupReceiptView> listCleanups(
        AuthenticatedPrincipal principal,
        String targetScope,
        UUID targetId,
        String cursor,
        Integer rawLimit
    ) {
        int limit = PageResponse.parseLimit(rawLimit);
        UUID accountId = principal.accountId();
        String scope = "account:" + accountId;
        String route = "/api/v1/cleanups";
        String filtersHash = KeysetCursor.sha256Hex(
            (targetScope == null ? "*" : targetScope) + "|" + (targetId == null ? "*" : targetId)
        );
        String sort = "id:asc";

        UUID afterId = null;
        if (cursor != null) {
            String decoded = cursors.decode(cursor, scope, route, filtersHash, sort, "v1");
            try {
                afterId = UUID.fromString(decoded);
            } catch (RuntimeException invalid) {
                throw new ApiException(INVALID_CURSOR, null);
            }
        }

        StringBuilder sql = new StringBuilder(
            """
            SELECT id, target_scope, target_id, state, step_receipts::text, requested_at, completed_at
            FROM cleanup
            WHERE owner_account_id = ?
            """
        );
        List<Object> params = new ArrayList<>();
        params.add(accountId);
        if (targetScope != null && targetId != null) {
            sql.append(" AND target_scope = ? AND target_id = ?");
            params.add(targetScope);
            params.add(targetId);
        }
        if (afterId != null) {
            sql.append(" AND id > ?");
            params.add(afterId);
        }
        sql.append(" ORDER BY id ASC LIMIT ?");
        params.add(limit + 1);

        var rows = db.query(sql.toString(), this::mapReceipt, params.toArray());
        boolean hasMore = rows.size() > limit;
        var items = hasMore ? rows.subList(0, limit) : rows;
        String nextCursor = hasMore
            ? cursors.encode(scope, route, filtersHash, sort, "v1", items.getLast().cleanupId().toString())
            : null;
        return new PageResponse<>(items, new PageResponse.PageMeta(limit, hasMore, nextCursor));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CleanupReceiptView getCleanup(AuthenticatedPrincipal principal, UUID cleanupId) {
        var rows = db.query(
            """
            SELECT id, target_scope, target_id, state, step_receipts::text, requested_at, completed_at
            FROM cleanup
            WHERE id = ? AND owner_account_id = ?
            """,
            this::mapReceipt,
            cleanupId,
            principal.accountId()
        );
        if (rows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        return rows.getFirst();
    }

    private CleanupReceiptView findOwnerReceipt(UUID accountId, String targetScope, UUID targetId) {
        var rows = db.query(
            """
            SELECT id, target_scope, target_id, state, step_receipts::text, requested_at, completed_at
            FROM cleanup
            WHERE owner_account_id = ? AND target_scope = ? AND target_id = ?
            """,
            this::mapReceipt,
            accountId,
            targetScope,
            targetId
        );
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private CleanupReceiptView mapReceipt(ResultSet rs, int index) throws SQLException {
        OffsetDateTime requested = rs.getObject("requested_at", OffsetDateTime.class);
        OffsetDateTime completed = rs.getObject("completed_at", OffsetDateTime.class);
        var state = processor.parseReceipts(rs.getString("step_receipts"));
        return buildReceipt(
            rs.getObject("id", UUID.class),
            rs.getString("target_scope"),
            rs.getObject("target_id", UUID.class),
            rs.getString("state"),
            state,
            requested.toInstant(),
            completed == null ? null : completed.toInstant()
        );
    }

    private static CleanupReceiptView buildReceipt(
        UUID cleanupId,
        String targetScope,
        UUID targetId,
        String state,
        CleanupProcessor.ReceiptState receipts,
        Instant requestedAt,
        Instant completedAt
    ) {
        // Strictly expose ONLY canonical step names & statuses — NEVER objectKeys or filenames.
        List<CleanupStepView> steps = List.of(
            new CleanupStepView("SOURCE", receipts.source()),
            new CleanupStepView("DERIVED", receipts.derived()),
            new CleanupStepView("PROJECTIONS", receipts.projections())
        );
        return new CleanupReceiptView(
            cleanupId,
            targetScope,
            targetId,
            state,
            steps,
            requestedAt,
            completedAt
        );
    }

    private void scheduleAfterCommit(UUID cleanupId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        processor.scheduleIfEnabled(cleanupId);
                    }
                }
            );
        }
    }
}
