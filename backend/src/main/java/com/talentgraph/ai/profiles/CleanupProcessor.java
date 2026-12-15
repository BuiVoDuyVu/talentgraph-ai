package com.talentgraph.ai.profiles;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.shared.ports.ApplicationPurgePort;
import com.talentgraph.ai.shared.ports.PrivateObjectStore;
import com.talentgraph.ai.shared.ports.ResumeLifecyclePort;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Executes durable cleanup receipts step-by-step (PROJECTIONS -> DERIVED -> SOURCE) under a
 * generation + clock_timestamp() lease fence in strict TG-005 canonical lock order without holding
 * SQL locks across object deletion.
 */
@Service
public class CleanupProcessor {

    private final JdbcTemplate db;
    private final ObjectProvider<PlatformTransactionManager> txManagerProvider;
    private final PrivateObjectStore objectStore;
    private final ResumeLifecyclePort resumeLifecycle;
    private final ApplicationPurgePort applicationPurge;
    private final ProfileDiscoverySync discovery;
    private final ObjectMapper json;
    private final boolean autoExecuteAsync;
    private final ExecutorService executor;

    public CleanupProcessor(
        @Lazy JdbcTemplate db,
        ObjectProvider<PlatformTransactionManager> txManagerProvider,
        PrivateObjectStore objectStore,
        ResumeLifecyclePort resumeLifecycle,
        ApplicationPurgePort applicationPurge,
        ProfileDiscoverySync discovery,
        ObjectMapper json,
        @Value("${app.cleanup.auto-execute-async:true}") boolean autoExecuteAsync
    ) {
        this.db = db;
        this.txManagerProvider = txManagerProvider;
        this.objectStore = objectStore;
        this.resumeLifecycle = resumeLifecycle;
        this.applicationPurge = applicationPurge;
        this.discovery = discovery;
        this.json = json;
        this.autoExecuteAsync = autoExecuteAsync;
        this.executor = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "tg-cleanup-worker");
            t.setDaemon(true);
            return t;
        });
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }

    public void scheduleIfEnabled(UUID cleanupId) {
        if (!autoExecuteAsync) {
            return;
        }
        executor.submit(() -> {
            try {
                processCleanup(cleanupId, false);
            } catch (RuntimeException ignored) {
                // Failed/interrupted cleanup remains durable in PostgreSQL for scheduled retry/recovery.
            }
        });
    }

    /**
     * Reclaims expired IN_PROGRESS cleanup leases back to FAILED so they can be retried under a fresh generation.
     */
    public int recoverExpiredLeases() {
        PlatformTransactionManager txManager = txManagerProvider.getIfAvailable();
        if (txManager == null) {
            return 0;
        }
        TransactionTemplate tx = new TransactionTemplate(txManager);
        Integer updated = tx.execute(status ->
            db.update(
                """
                UPDATE cleanup
                SET state = 'FAILED',
                    generation = generation + 1,
                    lease_until = NULL,
                    next_attempt_at = clock_timestamp(),
                    updated_at = clock_timestamp()
                WHERE state = 'IN_PROGRESS' AND lease_until <= clock_timestamp()
                """
            )
        );
        return updated == null ? 0 : updated;
    }

    /**
     * Polls and executes up to maxBatch due PENDING or FAILED cleanups (HIGH-4).
     */
    public int processDueCleanups(int maxBatch) {
        PlatformTransactionManager txManager = txManagerProvider.getIfAvailable();
        if (txManager == null || maxBatch < 1) {
            return 0;
        }
        List<UUID> dueIds = db.queryForList(
            """
            SELECT id FROM cleanup
            WHERE state IN ('PENDING', 'FAILED')
              AND (next_attempt_at IS NULL OR next_attempt_at <= clock_timestamp())
            ORDER BY next_attempt_at ASC NULLS FIRST, id ASC
            LIMIT ?
            """,
            UUID.class,
            maxBatch
        );
        int completed = 0;
        for (UUID id : dueIds) {
            if (processCleanup(id, false)) {
                completed++;
            }
        }
        return completed;
    }

    /**
     * Processes a single cleanup receipt if eligible. When forceImmediateRetry is true, ignores next_attempt_at
     * backoff (useful for deterministic retries and operator reconciliation).
     */
    public boolean processCleanup(UUID cleanupId, boolean forceImmediateRetry) {
        PlatformTransactionManager txManager = txManagerProvider.getIfAvailable();
        if (txManager == null) {
            return false;
        }
        TransactionTemplate tx = new TransactionTemplate(txManager);

        // Tx 1: Claim PENDING or FAILED cleanup with generation bump and 5-minute lease.
        ClaimedCleanup claimed = tx.execute(status -> claimCleanup(cleanupId, forceImmediateRetry));
        if (claimed == null) {
            return false;
        }

        // Tx 2: Execute DERIVED and PROJECTIONS steps idempotently in strict TG-005 lock order.
        ReceiptState afterDerived = tx.execute(status -> {
            ReceiptState result = runProjectionsAndDerived(claimed);
            if (result == null) {
                status.setRollbackOnly();
            }
            return result;
        });
        if (afterDerived == null) {
            return false; // Lost lease/generation fence.
        }

        // External I/O outside SQL: delete physical object bytes for SOURCE step.
        List<String> remainingKeys = new ArrayList<>();
        boolean sourceFailed = false;
        for (String objectKey : afterDerived.objectKeys()) {
            try {
                objectStore.deleteCommitted(objectKey);
            } catch (IOException | RuntimeException deleteFailure) {
                remainingKeys.add(objectKey);
                sourceFailed = true;
            }
        }

        if (sourceFailed) {
            // Tx 3a: Preserve PROJECTIONS=DONE and DERIVED=DONE, mark SOURCE=FAILED and cleanup FAILED (AC-18b).
            final List<String> failedKeys = List.copyOf(remainingKeys);
            tx.executeWithoutResult(status -> markSourceFailed(claimed, afterDerived, failedKeys));
            return false;
        }

        // Tx 3b: Finalize anchor detachment, delete resume/profile anchors, scrub locators, mark COMPLETED.
        Boolean finalized = tx.execute(status -> finalizeCompleted(claimed));
        return Boolean.TRUE.equals(finalized);
    }

    private ClaimedCleanup claimCleanup(UUID cleanupId, boolean forceImmediateRetry) {
        String dueClause = forceImmediateRetry
            ? ""
            : " AND (next_attempt_at IS NULL OR next_attempt_at <= clock_timestamp())";
        var rows = db.query(
            """
                SELECT id, target_scope, target_id, profile_id, resume_id, generation, step_receipts::text
                FROM cleanup
                WHERE id = ? AND state IN ('PENDING', 'FAILED')
                """ +
                dueClause +
                " FOR UPDATE SKIP LOCKED",
            (rs, i) ->
                new ClaimedCleanup(
                    rs.getObject("id", UUID.class),
                    rs.getString("target_scope"),
                    rs.getObject("target_id", UUID.class),
                    rs.getObject("profile_id", UUID.class),
                    rs.getObject("resume_id", UUID.class),
                    rs.getLong("generation") + 1L,
                    parseReceipts(rs.getString("step_receipts"))
                ),
            cleanupId
        );
        if (rows.isEmpty()) {
            return null;
        }
        ClaimedCleanup claimed = rows.getFirst();
        db.update(
            """
            UPDATE cleanup
            SET state = 'IN_PROGRESS',
                generation = ?,
                lease_until = clock_timestamp() + INTERVAL '5 minutes',
                updated_at = clock_timestamp()
            WHERE id = ?
            """,
            claimed.generation(),
            claimed.cleanupId()
        );
        return claimed;
    }

    private ReceiptState runProjectionsAndDerived(ClaimedCleanup claimed) {
        ReceiptState state = claimed.receipts();
        List<String> objectKeys = new ArrayList<>(state.objectKeys());
        UUID profileId = cleanupProfileId(claimed);

        // Strict TG-005 canonical lock order:
        // profile -> application -> stage_event -> resume -> processing_job -> extraction
        // -> profile_fact -> saved_job -> shortlist -> cleanup -> search_document.
        if (profileId != null) {
            db.queryForList("SELECT id FROM profile WHERE id = ? FOR UPDATE", UUID.class, profileId);
        }
        boolean derivedPending = !"DONE".equals(state.derived());
        if (derivedPending) {
            purgeDerived(claimed, profileId, objectKeys);
        }

        if (!lockLiveCleanup(claimed)) {
            return null;
        }
        // Journal replay may already have invalidated a projection before derived cleanup resumes.
        if (!"DONE".equals(state.projections()) || derivedPending) {
            syncProjection(claimed, profileId);
        }
        return recordDerivedSteps(claimed, state.source(), objectKeys);
    }

    private UUID cleanupProfileId(ClaimedCleanup claimed) {
        if ("PROFILE".equals(claimed.targetScope())) {
            return claimed.targetId();
        }
        if (claimed.profileId() != null) {
            return claimed.profileId();
        }
        // Find a missing receipt owner before taking the canonical profile -> resume locks.
        var owners = db.queryForList(
            "SELECT profile_id FROM resume WHERE id = ?",
            UUID.class,
            claimed.targetId()
        );
        return owners.isEmpty() ? null : owners.getFirst();
    }

    private void purgeDerived(ClaimedCleanup claimed, UUID profileId, List<String> objectKeys) {
        if ("PROFILE".equals(claimed.targetScope())) {
            purgeProfileDerived(profileId, objectKeys);
            return;
        }
        purgeResumeDerived(profileId, claimed.targetId(), objectKeys);
    }

    private void purgeProfileDerived(UUID profileId, List<String> objectKeys) {
        applicationPurge.detachApplicationsForProfile(profileId);
        var keys = db.queryForList(
            "SELECT object_key FROM resume WHERE profile_id = ? ORDER BY id ASC FOR UPDATE",
            String.class,
            profileId
        );
        keys.forEach(key -> addObjectKey(objectKeys, key));
        // Prelock each derived relation before deleting children in foreign-key order.
        resumeLifecycle.prelockDerivedForProfile(profileId);
        db.queryForList(
            "SELECT id FROM profile_fact WHERE profile_id = ? ORDER BY id ASC FOR UPDATE",
            UUID.class,
            profileId
        );
        db.update("DELETE FROM profile_fact WHERE profile_id = ?", profileId);
        resumeLifecycle.purgeDerivedForProfile(profileId);
        applicationPurge.deleteProfileRecruitmentLinks(profileId);
    }

    private void purgeResumeDerived(UUID profileId, UUID resumeId, List<String> objectKeys) {
        var keys = db.queryForList(
            "SELECT object_key FROM resume WHERE id = ? FOR UPDATE",
            String.class,
            resumeId
        );
        keys.forEach(key -> addObjectKey(objectKeys, key));
        resumeLifecycle.prelockDerivedForResume(profileId, resumeId);
        if (profileId != null) {
            deleteAcceptedResumeFacts(profileId, resumeId);
        }
        resumeLifecycle.purgeDerivedForResume(profileId, resumeId);
    }

    private static void addObjectKey(List<String> objectKeys, String key) {
        if (key != null && !objectKeys.contains(key)) {
            objectKeys.add(key);
        }
    }

    private void deleteAcceptedResumeFacts(UUID profileId, UUID resumeId) {
        db.queryForList(
            """
            SELECT id FROM profile_fact
            WHERE profile_id = ? AND provenance_kind = 'EXTRACTION_ACCEPTED'
              AND extraction_id IN (SELECT id FROM processing_job WHERE resume_id = ?)
            ORDER BY id ASC
            FOR UPDATE
            """,
            UUID.class,
            profileId,
            resumeId
        );
        int deleted = db.update(
            """
            DELETE FROM profile_fact
            WHERE profile_id = ? AND provenance_kind = 'EXTRACTION_ACCEPTED'
              AND extraction_id IN (SELECT id FROM processing_job WHERE resume_id = ?)
            """,
            profileId,
            resumeId
        );
        if (deleted > 0) {
            db.update(
                "UPDATE profile SET revision = revision + 1, updated_at = clock_timestamp() WHERE id = ?",
                profileId
            );
        }
    }

    private boolean lockLiveCleanup(ClaimedCleanup claimed) {
        var live = db.queryForList(
            """
            SELECT id FROM cleanup
            WHERE id = ? AND state = 'IN_PROGRESS' AND generation = ? AND lease_until > clock_timestamp()
            FOR UPDATE
            """,
            UUID.class,
            claimed.cleanupId(),
            claimed.generation()
        );
        return !live.isEmpty();
    }

    private void syncProjection(ClaimedCleanup claimed, UUID profileId) {
        if ("PROFILE".equals(claimed.targetScope())) {
            discovery.invalidate(claimed.targetId());
        } else if (profileId != null) {
            discovery.refreshAfterResumeDeletion(profileId);
        }
    }

    private ReceiptState recordDerivedSteps(ClaimedCleanup claimed, String source, List<String> objectKeys) {
        ReceiptState next = new ReceiptState(source, "DONE", "DONE", List.copyOf(objectKeys));
        db.update(
            """
            UPDATE cleanup
            SET step_receipts = ?::jsonb, updated_at = clock_timestamp()
            WHERE id = ?
            """,
            encodeReceipts(next),
            claimed.cleanupId()
        );
        return next;
    }

    private void markSourceFailed(ClaimedCleanup claimed, ReceiptState current, List<String> remainingKeys) {
        ReceiptState failed = new ReceiptState(
            "FAILED",
            current.derived(),
            current.projections(),
            remainingKeys
        );
        // Guard against stale/expired worker leases using clock_timestamp() (MEDIUM-1).
        db.update(
            """
            UPDATE cleanup
            SET state = 'FAILED',
                lease_until = NULL,
                next_attempt_at = clock_timestamp() + INTERVAL '30 seconds',
                step_receipts = ?::jsonb,
                updated_at = clock_timestamp()
            WHERE id = ? AND state = 'IN_PROGRESS' AND generation = ? AND lease_until > clock_timestamp()
            """,
            encodeReceipts(failed),
            claimed.cleanupId(),
            claimed.generation()
        );
    }

    private boolean finalizeCompleted(ClaimedCleanup claimed) {
        if ("PROFILE".equals(claimed.targetScope())) {
            // Canonical TG-005 order: profile -> resume -> cleanup.
            db.queryForList("SELECT id FROM profile WHERE id = ? FOR UPDATE", UUID.class, claimed.targetId());
            var resumeIds = db.queryForList(
                "SELECT id FROM resume WHERE profile_id = ? ORDER BY id ASC FOR UPDATE",
                UUID.class,
                claimed.targetId()
            );
            var lockedCleanups = db.queryForList(
                """
                SELECT id FROM cleanup
                WHERE profile_id = ? OR id = ?
                ORDER BY id ASC
                FOR UPDATE
                """,
                UUID.class,
                claimed.targetId(),
                claimed.cleanupId()
            );
            var live = db.queryForList(
                """
                SELECT id FROM cleanup
                WHERE id = ? AND state = 'IN_PROGRESS' AND generation = ? AND lease_until > clock_timestamp()
                """,
                UUID.class,
                claimed.cleanupId(),
                claimed.generation()
            );
            if (live.isEmpty()) {
                return false;
            }
            String doneJson = encodeReceipts(new ReceiptState("DONE", "DONE", "DONE", List.of()));
            for (UUID cid : lockedCleanups) {
                if (cid.equals(claimed.cleanupId())) {
                    continue;
                }
                db.update(
                    """
                    UPDATE cleanup
                    SET profile_id = NULL,
                        resume_id = NULL,
                        state = 'COMPLETED',
                        lease_until = NULL,
                        next_attempt_at = NULL,
                        completed_at = COALESCE(completed_at, clock_timestamp()),
                        step_receipts = CASE WHEN state = 'COMPLETED' THEN step_receipts ELSE ?::jsonb END,
                        updated_at = clock_timestamp()
                    WHERE id = ?
                    """,
                    doneJson,
                    cid
                );
            }
            db.update(
                "UPDATE cleanup SET profile_id = NULL, resume_id = NULL WHERE id = ?",
                claimed.cleanupId()
            );
            for (UUID rid : resumeIds) {
                resumeLifecycle.deleteResumeAnchor(rid);
            }
            db.update("DELETE FROM profile WHERE id = ?", claimed.targetId());
            db.update(
                """
                UPDATE cleanup
                SET state = 'COMPLETED',
                    lease_until = NULL,
                    next_attempt_at = NULL,
                    completed_at = clock_timestamp(),
                    step_receipts = ?::jsonb,
                    updated_at = clock_timestamp()
                WHERE id = ?
                """,
                doneJson,
                claimed.cleanupId()
            );
            return true;
        } else {
            // RESUME cleanup: profile (FOR SHARE if present) -> resume (FOR UPDATE) -> cleanup (FOR UPDATE).
            if (claimed.profileId() != null) {
                db.queryForList(
                    "SELECT id FROM profile WHERE id = ? FOR SHARE",
                    UUID.class,
                    claimed.profileId()
                );
            }
            var resumePresent = db.queryForList(
                "SELECT id FROM resume WHERE id = ? FOR UPDATE",
                UUID.class,
                claimed.targetId()
            );
            var live = db.queryForList(
                """
                SELECT id FROM cleanup
                WHERE id = ? AND state = 'IN_PROGRESS' AND generation = ? AND lease_until > clock_timestamp()
                FOR UPDATE
                """,
                UUID.class,
                claimed.cleanupId(),
                claimed.generation()
            );
            if (live.isEmpty()) {
                return false;
            }
            String doneJson = encodeReceipts(new ReceiptState("DONE", "DONE", "DONE", List.of()));
            db.update(
                "UPDATE cleanup SET resume_id = NULL, profile_id = NULL WHERE id = ?",
                claimed.cleanupId()
            );
            if (!resumePresent.isEmpty()) {
                resumeLifecycle.deleteResumeAnchor(claimed.targetId());
            }
            db.update(
                """
                UPDATE cleanup
                SET state = 'COMPLETED',
                    lease_until = NULL,
                    next_attempt_at = NULL,
                    completed_at = clock_timestamp(),
                    step_receipts = ?::jsonb,
                    updated_at = clock_timestamp()
                WHERE id = ?
                """,
                doneJson,
                claimed.cleanupId()
            );
            return true;
        }
    }

    ReceiptState parseReceipts(String rawJson) {
        try {
            JsonNode node = rawJson == null ? json.createObjectNode() : json.readTree(rawJson);
            String source = stepStatus(node.path("SOURCE").textValue());
            String derived = stepStatus(node.path("DERIVED").textValue());
            String projections = stepStatus(node.path("PROJECTIONS").textValue());
            List<String> keys = new ArrayList<>();
            JsonNode arr = node.path("objectKeys");
            if (arr.isArray()) {
                for (JsonNode item : arr) {
                    if (item.isTextual() && !item.textValue().isBlank()) {
                        keys.add(item.textValue());
                    }
                }
            }
            return new ReceiptState(source, derived, projections, keys);
        } catch (Exception fallback) {
            return new ReceiptState("PENDING", "PENDING", "PENDING", List.of());
        }
    }

    String encodeReceipts(ReceiptState state) {
        try {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("SOURCE", state.source());
            out.put("DERIVED", state.derived());
            out.put("PROJECTIONS", state.projections());
            if (!state.objectKeys().isEmpty()) {
                out.put("objectKeys", state.objectKeys());
            }
            return json.writeValueAsString(out);
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String stepStatus(String raw) {
        if ("DONE".equals(raw) || "FAILED".equals(raw)) {
            return raw;
        }
        return "PENDING";
    }

    record ReceiptState(String source, String derived, String projections, List<String> objectKeys) {}

    private record ClaimedCleanup(
        UUID cleanupId,
        String targetScope,
        UUID targetId,
        UUID profileId,
        UUID resumeId,
        long generation,
        ReceiptState receipts
    ) {}
}
