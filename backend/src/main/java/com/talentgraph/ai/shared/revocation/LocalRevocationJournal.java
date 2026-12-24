package com.talentgraph.ai.shared.revocation;

import static com.talentgraph.ai.shared.api.ApiErrorCode.TEMPORARILY_UNAVAILABLE;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.health.ReadinessIndicator;
import com.talentgraph.ai.shared.ports.DiscoveryCacheInvalidationPort;
import com.talentgraph.ai.shared.ports.RevocationJournal;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Append-only HMAC-SHA-256 chained local revocation journal (TG-008) synchronized with PostgreSQL
 * revocation_cursor. Acquires PostgreSQL FOR UPDATE before fileLock so concurrent committing
 * transactions serialize cleanly while any rollback-after-append fails closed immediately without
 * ever forking the HMAC chain.
 */
@Service
public class LocalRevocationJournal implements RevocationJournal, ReadinessIndicator {

    private static final int SCHEMA_VERSION = 1;
    private static final byte[] ZERO_MAC = new byte[32];
    private static final DateTimeFormatter UTC_SECONDS = DateTimeFormatter.ofPattern(
        "yyyy-MM-dd'T'HH:mm:ss'Z'"
    ).withZone(ZoneOffset.UTC);
    private static final Pattern HEX64 = Pattern.compile("^[0-9a-f]{64}$");
    private static final Pattern STRICT_UTC_SECONDS = Pattern.compile(
        "^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z$"
    );

    private final Path journalPath;
    private final Path checkpointPath;
    private final byte[] journalKey;
    private final byte[] ownerPseudonymKey;
    private final ObjectMapper json;
    private final ObjectProvider<JdbcTemplate> jdbcProvider;
    private final ObjectProvider<PlatformTransactionManager> txManagerProvider;

    private final Object fileLock = new Object();
    private final AtomicBoolean intact = new AtomicBoolean(true);
    private volatile long diskSequence = 0L;
    private volatile String diskMacHex = null;

    private final DiscoveryCacheInvalidationPort invalidation;

    public LocalRevocationJournal(
        DiscoveryCacheInvalidationPort invalidation,
        ObjectMapper json,
        Environment env,
        ObjectProvider<JdbcTemplate> jdbcProvider,
        ObjectProvider<PlatformTransactionManager> txManagerProvider
    ) {
        this.json = json;
        this.invalidation = invalidation;
        this.jdbcProvider = jdbcProvider;
        this.txManagerProvider = txManagerProvider;
        this.journalPath = Path.of(
            env.getProperty("app.revocation.journal-path", ".local-data/journal/revocations.log")
        )
            .toAbsolutePath()
            .normalize();
        this.checkpointPath = Path.of(
            env.getProperty("app.revocation.checkpoint-path", ".local-data/journal/checkpoint.json")
        )
            .toAbsolutePath()
            .normalize();
        this.journalKey = resolveKey(env, "app.revocation.journal-hmac-key");
        this.ownerPseudonymKey = resolveKey(env, "app.revocation.owner-pseudonym-hmac-key");
        if (MessageDigest.isEqual(this.journalKey, this.ownerPseudonymKey)) {
            throw new IllegalStateException(
                "app.revocation.journal-hmac-key and app.revocation.owner-pseudonym-hmac-key must be separate keys"
            );
        }
    }

    private static byte[] resolveKey(Environment env, String property) {
        String configured = env.getProperty(property);
        if (configured != null && !configured.isBlank()) {
            return configured.getBytes(StandardCharsets.UTF_8);
        }
        String[] active = env.getActiveProfiles();
        String[] profiles = active.length == 0 ? env.getDefaultProfiles() : active;
        if (
            profiles.length > 0 &&
            Arrays.stream(profiles).allMatch(java.util.Set.of("local", "test", "postgres-it")::contains)
        ) {
            byte[] ephemeral = new byte[32];
            new SecureRandom().nextBytes(ephemeral);
            return ephemeral;
        }
        throw new IllegalStateException("Missing " + property + " in non-local environment");
    }

    @org.springframework.core.annotation.Order(10)
    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        if (jdbcProvider.getIfAvailable() != null) {
            verifyAndReconcile();
        }
    }

    public enum Coverage {
        CURRENT,
        OLDER_SNAPSHOT,
        UNAVAILABLE,
    }

    public Coverage coverage(long sequence) {
        synchronized (fileLock) {
            if (!intact.get() || sequence > diskSequence || sequence < 0) return Coverage.UNAVAILABLE;
            // The durable append precedes SQL commit. Repeatable reads can still see the prior cursor.
            return sequence < diskSequence ? Coverage.OLDER_SNAPSHOT : Coverage.CURRENT;
        }
    }

    @Override
    public String name() {
        return "revocation_journal";
    }

    @Override
    public boolean isReady() {
        if (!intact.get()) {
            return false;
        }
        JdbcTemplate db = jdbcProvider.getIfAvailable();
        PlatformTransactionManager txManager = txManagerProvider.getIfAvailable();
        if (db == null || txManager == null) {
            return true;
        }
        try {
            // Brief FOR SHARE read (non-read-only tx required by PostgreSQL for FOR SHARE) waits for any
            // in-flight committing writer to finish so concurrent deletions never produce spurious 503s.
            TransactionTemplate tx = new TransactionTemplate(txManager);
            CursorRow cursor = tx.execute(status -> {
                var rows = db.query(
                    "SELECT last_sequence, last_mac_hex FROM revocation_cursor WHERE id = 1 FOR SHARE",
                    (rs, i) -> new CursorRow(rs.getLong("last_sequence"), rs.getString("last_mac_hex"))
                );
                return rows.isEmpty() ? null : rows.getFirst();
            });
            if (cursor == null || !intact.get()) {
                return false;
            }
            synchronized (fileLock) {
                if (!intact.get()) {
                    return false;
                }
                return cursorMatchesDisk(cursor);
            }
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public AppendResult appendAndAdvanceCursor(
        ActionType actionType,
        TargetScope targetScope,
        UUID targetId,
        String incarnationOrEpoch,
        Instant revokedAtUtc,
        UUID ownerAccountId
    ) {
        validateActionScope(actionType, targetScope);
        if (
            targetId == null ||
            incarnationOrEpoch == null ||
            incarnationOrEpoch.isBlank() ||
            revokedAtUtc == null
        ) {
            throw new IllegalArgumentException("Invalid revocation tombstone inputs");
        }
        JdbcTemplate db = jdbcProvider.getIfAvailable();
        if (db == null || !intact.get()) {
            throw new ApiException(TEMPORARILY_UNAVAILABLE, 5);
        }

        // Acquire DB row lock BEFORE JVM fileLock so PostgreSQL serializes writers cleanly without
        // blocking afterCompletion or holding a JVM monitor across a blocking DB wait (CRITICAL-1).
        var cursorRows = db.query(
            "SELECT last_sequence, last_mac_hex FROM revocation_cursor WHERE id = 1 FOR UPDATE",
            (rs, i) -> new CursorRow(rs.getLong("last_sequence"), rs.getString("last_mac_hex"))
        );
        if (cursorRows.isEmpty()) {
            intact.set(false);
            throw new ApiException(TEMPORARILY_UNAVAILABLE, 5);
        }
        CursorRow cursor = cursorRows.getFirst();

        long nextSeq;
        String nextMacHex;
        synchronized (fileLock) {
            if (!intact.get() || !cursorMatchesDisk(cursor)) {
                // Prior rollback-after-append leaves diskSequence > cursor.sequence(); fail closed without forking!
                intact.set(false);
                throw new ApiException(TEMPORARILY_UNAVAILABLE, 5);
            }
            nextSeq = cursor.sequence() + 1L;
            byte[] prevMac = cursor.macHex() == null ? ZERO_MAC : HexFormat.of().parseHex(cursor.macHex());
            String timestamp = UTC_SECONDS.format(revokedAtUtc.truncatedTo(ChronoUnit.SECONDS));
            String ownerHash = ownerAccountId == null ? null : computeOwnerHash(ownerAccountId);
            String canonical = encodeCanonicalArray(
                nextSeq,
                actionType,
                targetScope,
                targetId,
                incarnationOrEpoch,
                timestamp,
                ownerHash
            );
            nextMacHex = computeRecordMacHex(prevMac, canonical.getBytes(StandardCharsets.UTF_8));

            try {
                ensureDirectory(journalPath.getParent());
                ensureDirectory(checkpointPath.getParent());
                appendFsyncLine(nextMacHex + " " + canonical + "\n");
                writeCheckpointFsync(nextSeq, nextMacHex);
                // Record durable disk head immediately so any subsequent committed tx sees exact continuity
                // and any rolled-back tx is caught by cursorMatchesDisk() even before afterCompletion runs.
                diskSequence = nextSeq;
                diskMacHex = nextMacHex;
            } catch (IOException failure) {
                intact.set(false);
                throw new ApiException(TEMPORARILY_UNAVAILABLE, 5);
            }
        }

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) {
                            intact.set(false);
                        }
                    }
                }
            );
        }

        db.update(
            """
            UPDATE revocation_cursor
            SET last_sequence = ?, last_mac_hex = ?, updated_at = clock_timestamp()
            WHERE id = 1
            """,
            nextSeq,
            nextMacHex
        );
        return new AppendResult(nextSeq, nextMacHex);
    }

    @Override
    public boolean verifyAndReconcile() {
        JdbcTemplate db = jdbcProvider.getIfAvailable();
        PlatformTransactionManager txManager = txManagerProvider.getIfAvailable();

        List<ParsedEntry> entries;
        long journalSeq;
        String journalMac;
        synchronized (fileLock) {
            try {
                entries = readAndVerifyJournal();
                journalSeq = entries.isEmpty() ? 0L : entries.getLast().sequence();
                journalMac = entries.isEmpty() ? null : entries.getLast().macHex();
                if (!verifyCheckpoint(journalSeq, journalMac)) {
                    intact.set(false);
                    return false;
                }
                diskSequence = journalSeq;
                diskMacHex = journalMac;
                if (db == null || txManager == null) {
                    intact.set(true);
                    return true;
                }
            } catch (Exception failure) {
                intact.set(false);
                return false;
            }
        }

        try {
            // Read current DB cursor first without holding fileLock across DB transactions.
            TransactionTemplate tx = new TransactionTemplate(txManager);
            CursorRow initialCursor = tx.execute(status -> {
                var rows = db.query(
                    "SELECT last_sequence, last_mac_hex FROM revocation_cursor WHERE id = 1",
                    (rs, i) -> new CursorRow(rs.getLong("last_sequence"), rs.getString("last_mac_hex"))
                );
                return rows.isEmpty() ? null : rows.getFirst();
            });
            if (initialCursor == null || initialCursor.sequence() > journalSeq) {
                intact.set(false);
                return false;
            }
            if (initialCursor.sequence() > 0L) {
                ParsedEntry atCursor = entries.get((int) (initialCursor.sequence() - 1L));
                if (
                    initialCursor.macHex() == null ||
                    !MessageDigest.isEqual(
                        atCursor.macHex().getBytes(StandardCharsets.US_ASCII),
                        initialCursor.macHex().getBytes(StandardCharsets.US_ASCII)
                    )
                ) {
                    intact.set(false);
                    return false;
                }
            } else if (initialCursor.macHex() != null) {
                intact.set(false);
                return false;
            }

            // Replay each unapplied entry in its own transaction obeying canonical domain -> revocation_cursor order!
            for (long seq = initialCursor.sequence() + 1L; seq <= journalSeq; seq++) {
                final ParsedEntry entry = entries.get((int) (seq - 1L));
                Boolean applied = tx.execute(status -> {
                    replayEntry(db, entry);
                    var rows = db.query(
                        "SELECT last_sequence, last_mac_hex FROM revocation_cursor WHERE id = 1 FOR UPDATE",
                        (rs, i) -> new CursorRow(rs.getLong("last_sequence"), rs.getString("last_mac_hex"))
                    );
                    if (rows.isEmpty()) {
                        return Boolean.FALSE;
                    }
                    CursorRow cur = rows.getFirst();
                    if (cur.sequence() >= entry.sequence()) {
                        return Boolean.TRUE; // Already applied by concurrent reconciler.
                    }
                    if (cur.sequence() != entry.sequence() - 1L) {
                        return Boolean.FALSE;
                    }
                    db.update(
                        """
                        UPDATE revocation_cursor
                        SET last_sequence = ?, last_mac_hex = ?, updated_at = clock_timestamp()
                        WHERE id = 1
                        """,
                        entry.sequence(),
                        entry.macHex()
                    );
                    return Boolean.TRUE;
                });
                if (!Boolean.TRUE.equals(applied)) {
                    intact.set(false);
                    return false;
                }
            }

            // A crash can lose post-commit invalidations even when no tombstones need replay.
            invalidation.replay();
            synchronized (fileLock) {
                if (diskSequence == journalSeq) {
                    intact.set(true);
                    return true;
                }
                return false;
            }
        } catch (Exception failure) {
            intact.set(false);
            return false;
        }
    }

    /**
     * Resets local test journal files when running isolated test fixtures against a freshly truncated database.
     * Package/test helper only — never exposed over HTTP.
     */
    public void resetForEmptyCursorTest() throws IOException {
        synchronized (fileLock) {
            Files.deleteIfExists(journalPath);
            Files.deleteIfExists(checkpointPath);
            diskSequence = 0L;
            diskMacHex = null;
            intact.set(true);
        }
    }

    public Path journalPath() {
        return journalPath;
    }

    public Path checkpointPath() {
        return checkpointPath;
    }

    private boolean cursorMatchesDisk(CursorRow cursor) {
        if (cursor.sequence() != diskSequence) {
            return false;
        }
        if (cursor.sequence() == 0L) {
            return cursor.macHex() == null && diskMacHex == null;
        }
        return (
            diskMacHex != null &&
            cursor.macHex() != null &&
            MessageDigest.isEqual(
                diskMacHex.getBytes(StandardCharsets.US_ASCII),
                cursor.macHex().getBytes(StandardCharsets.US_ASCII)
            )
        );
    }

    private void replayEntry(JdbcTemplate db, ParsedEntry entry) {
        OffsetDateTime revokedTs = OffsetDateTime.ofInstant(entry.revokedAt(), ZoneOffset.UTC);
        switch (entry.actionType()) {
            case DELETE_PROFILE -> {
                // Canonical TG-005 order: profile -> application(id ASC) -> resume(id ASC) -> processing_job -> cleanup -> search_document.
                var owners = db.queryForList(
                    "SELECT account_id FROM profile WHERE id = ? FOR UPDATE",
                    UUID.class,
                    entry.targetId()
                );
                if (owners.isEmpty()) {
                    return; // Already purged; denial satisfied without touching any replacement profile.
                }
                UUID ownerAccountId = owners.getFirst();
                db.update(
                    """
                    UPDATE profile
                    SET revoked_at = COALESCE(revoked_at, ?), discovery_opt_in = FALSE, updated_at = clock_timestamp()
                    WHERE id = ?
                    """,
                    revokedTs,
                    entry.targetId()
                );
                var appIds = db.queryForList(
                    "SELECT id FROM application WHERE profile_id = ? ORDER BY id ASC FOR UPDATE",
                    UUID.class,
                    entry.targetId()
                );
                for (UUID appId : appIds) {
                    db.update(
                        "UPDATE application SET subject_revoked = TRUE, updated_at = clock_timestamp() WHERE id = ?",
                        appId
                    );
                }
                var resumeRows = db.query(
                    "SELECT id, object_key FROM resume WHERE profile_id = ? ORDER BY id ASC FOR UPDATE",
                    (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2) },
                    entry.targetId()
                );
                List<String> objectKeys = new ArrayList<>();
                for (Object[] row : resumeRows) {
                    UUID resumeId = (UUID) row[0];
                    objectKeys.add((String) row[1]);
                    db.update(
                        "UPDATE resume SET revoked_at = COALESCE(revoked_at, ?) WHERE id = ?",
                        revokedTs,
                        resumeId
                    );
                }
                if (!resumeRows.isEmpty()) {
                    db.update(
                        """
                        UPDATE processing_job
                        SET state = 'CANCELLED', generation = generation + 1,
                            lease_until = NULL, next_attempt_at = NULL, updated_at = clock_timestamp()
                        WHERE resume_id IN (SELECT id FROM resume WHERE profile_id = ?)
                          AND state IN ('PENDING', 'PROCESSING')
                        """,
                        entry.targetId()
                    );
                    db.update(
                        """
                        UPDATE cv_screening_result
                        SET stage2_eligible = FALSE, human_review_required = FALSE, updated_at = clock_timestamp()
                        WHERE profile_id = ?
                        """,
                        entry.targetId()
                    );
                }
                String receiptsJson = encodeCleanupReceiptsJson(objectKeys);
                db.update(
                    """
                    INSERT INTO cleanup(id, owner_account_id, target_id, target_scope, profile_id, resume_id,
                                        state, generation, next_attempt_at, step_receipts, requested_at, updated_at)
                    VALUES (?, ?, ?, 'PROFILE', ?, NULL, 'PENDING', 0, clock_timestamp(),
                            ?::jsonb, ?, clock_timestamp())
                    ON CONFLICT (target_scope, target_id) DO NOTHING
                    """,
                    UUID.randomUUID(),
                    ownerAccountId,
                    entry.targetId(),
                    entry.targetId(),
                    receiptsJson,
                    revokedTs
                );
                db.update("DELETE FROM search_document WHERE profile_id = ?", entry.targetId());
            }
            case DELETE_RESUME -> {
                // Discover profile_id first, then lock profile -> resume -> processing_job -> profile_fact -> cleanup -> search_document.
                var discovered = db.queryForList(
                    "SELECT profile_id FROM resume WHERE id = ?",
                    UUID.class,
                    entry.targetId()
                );
                if (discovered.isEmpty()) {
                    return; // Already purged.
                }
                UUID profileId = discovered.getFirst();
                var owners = db.queryForList(
                    "SELECT account_id FROM profile WHERE id = ? FOR UPDATE",
                    UUID.class,
                    profileId
                );
                if (owners.isEmpty()) {
                    return;
                }
                UUID ownerAccountId = owners.getFirst();
                var resumeKeys = db.queryForList(
                    "SELECT object_key FROM resume WHERE id = ? AND profile_id = ? FOR UPDATE",
                    String.class,
                    entry.targetId(),
                    profileId
                );
                if (resumeKeys.isEmpty()) {
                    return;
                }
                String objectKey = resumeKeys.getFirst();
                db.update(
                    "UPDATE resume SET revoked_at = COALESCE(revoked_at, ?) WHERE id = ?",
                    revokedTs,
                    entry.targetId()
                );
                db.update(
                    """
                    UPDATE processing_job
                    SET state = 'CANCELLED', generation = generation + 1,
                        lease_until = NULL, next_attempt_at = NULL, updated_at = clock_timestamp()
                    WHERE resume_id = ? AND state IN ('PENDING', 'PROCESSING')
                    """,
                    entry.targetId()
                );
                db.update(
                    """
                    UPDATE cv_screening_result
                    SET stage2_eligible = FALSE, human_review_required = FALSE, updated_at = clock_timestamp()
                    WHERE profile_id = ? AND resume_id = ?
                    """,
                    profileId,
                    entry.targetId()
                );
                int deletedFacts = db.update(
                    """
                    DELETE FROM profile_fact
                    WHERE profile_id = ? AND provenance_kind = 'EXTRACTION_ACCEPTED'
                      AND extraction_id IN (SELECT id FROM processing_job WHERE resume_id = ?)
                    """,
                    profileId,
                    entry.targetId()
                );
                if (deletedFacts > 0) {
                    db.update(
                        "UPDATE profile SET revision = revision + 1, updated_at = clock_timestamp() WHERE id = ?",
                        profileId
                    );
                }
                String receiptsJson = encodeCleanupReceiptsJson(List.of(objectKey));
                db.update(
                    """
                    INSERT INTO cleanup(id, owner_account_id, target_id, target_scope, profile_id, resume_id,
                                        state, generation, next_attempt_at, step_receipts, requested_at, updated_at)
                    VALUES (?, ?, ?, 'RESUME', ?, ?, 'PENDING', 0, clock_timestamp(),
                            ?::jsonb, ?, clock_timestamp())
                    ON CONFLICT (target_scope, target_id) DO NOTHING
                    """,
                    UUID.randomUUID(),
                    ownerAccountId,
                    entry.targetId(),
                    profileId,
                    entry.targetId(),
                    receiptsJson,
                    revokedTs
                );
                db.update("DELETE FROM search_document WHERE profile_id = ?", profileId);
            }
            case OPT_OUT_PROFILE -> {
                db.update(
                    "UPDATE profile SET discovery_opt_in = FALSE, updated_at = clock_timestamp() WHERE id = ?",
                    entry.targetId()
                );
                db.update("DELETE FROM search_document WHERE profile_id = ?", entry.targetId());
            }
            case SUPPRESS_JOB -> {
                db.update(
                    """
                    UPDATE job
                    SET cleared_content_revision = NULL,
                        state = CASE WHEN state = 'PUBLISHED' THEN 'DRAFT' ELSE state END,
                        updated_at = clock_timestamp()
                    WHERE id = ?
                    """,
                    entry.targetId()
                );
                db.update("DELETE FROM search_document WHERE job_id = ?", entry.targetId());
            }
            case DISABLE_ACCOUNT -> {
                long floor = Long.parseLong(entry.incarnationOrEpoch());
                db.update(
                    """
                    UPDATE account
                    SET enabled = FALSE, session_epoch = GREATEST(session_epoch, ?), updated_at = clock_timestamp()
                    WHERE id = ?
                    """,
                    floor,
                    entry.targetId()
                );
                db.update(
                    """
                    DELETE FROM search_document
                    WHERE profile_id IN (SELECT id FROM profile WHERE account_id = ?)
                    """,
                    entry.targetId()
                );
            }
            case DISABLE_COMPANY -> {
                db.update(
                    "UPDATE company SET enabled = FALSE, updated_at = clock_timestamp() WHERE id = ?",
                    entry.targetId()
                );
                var jobIds = db.queryForList(
                    "SELECT id FROM job WHERE company_id = ? ORDER BY id ASC FOR UPDATE",
                    UUID.class,
                    entry.targetId()
                );
                for (UUID jobId : jobIds) {
                    db.update("DELETE FROM search_document WHERE job_id = ?", jobId);
                }
            }
            case REVOKE_MEMBERSHIP -> {
                String[] parts = entry.incarnationOrEpoch().split(":", 2);
                if (parts.length != 2) {
                    throw new IllegalStateException("Malformed REVOKE_MEMBERSHIP incarnation");
                }
                UUID companyId = UUID.fromString(parts[0]);
                UUID accountId = UUID.fromString(parts[1]);
                invalidation.membership(companyId, accountId);
                db.update(
                    "UPDATE membership SET active = FALSE, updated_at = clock_timestamp() WHERE company_id = ? AND account_id = ?",
                    companyId,
                    accountId
                );
            }
        }
    }

    private static void validateActionScope(ActionType action, TargetScope scope) {
        boolean valid = switch (action) {
            case DELETE_PROFILE, OPT_OUT_PROFILE -> scope == TargetScope.PROFILE;
            case DELETE_RESUME -> scope == TargetScope.RESUME;
            case SUPPRESS_JOB -> scope == TargetScope.JOB;
            case DISABLE_ACCOUNT -> scope == TargetScope.ACCOUNT;
            case DISABLE_COMPANY -> scope == TargetScope.COMPANY;
            case REVOKE_MEMBERSHIP -> scope == TargetScope.MEMBERSHIP;
        };
        if (!valid) {
            throw new IllegalStateException("Invalid action/scope pair: " + action + "/" + scope);
        }
    }

    private String encodeCleanupReceiptsJson(List<String> objectKeys) {
        try {
            return json.writeValueAsString(
                Map.of(
                    "SOURCE",
                    "PENDING",
                    "DERIVED",
                    "PENDING",
                    "PROJECTIONS",
                    "DONE",
                    "objectKeys",
                    objectKeys
                )
            );
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private List<ParsedEntry> readAndVerifyJournal() throws IOException {
        if (!Files.exists(journalPath)) {
            return List.of();
        }
        List<String> lines = Files.readAllLines(journalPath, StandardCharsets.UTF_8);
        List<ParsedEntry> out = new ArrayList<>(lines.size());
        byte[] prevMac = ZERO_MAC;
        long expectedSeq = 1L;
        for (String line : lines) {
            int sep = line.indexOf(' ');
            if (sep != 64 || line.length() <= 66) {
                throw new IllegalStateException("Corrupt journal line framing");
            }
            String macHex = line.substring(0, 64);
            String canonical = line.substring(65);
            if (!HEX64.matcher(macHex).matches()) {
                throw new IllegalStateException("Malformed journal MAC");
            }
            String expectedMacHex = computeRecordMacHex(prevMac, canonical.getBytes(StandardCharsets.UTF_8));
            if (
                !MessageDigest.isEqual(
                    expectedMacHex.getBytes(StandardCharsets.US_ASCII),
                    macHex.getBytes(StandardCharsets.US_ASCII)
                )
            ) {
                throw new IllegalStateException("Journal MAC mismatch at sequence " + expectedSeq);
            }
            JsonNode arr = json.readTree(canonical);
            if (!arr.isArray() || arr.size() != 8) {
                throw new IllegalStateException("Invalid journal payload structure");
            }
            if (!arr.get(0).isIntegralNumber() || arr.get(0).intValue() != SCHEMA_VERSION) {
                throw new IllegalStateException("Unsupported journal schema version");
            }
            if (!arr.get(1).isIntegralNumber() || arr.get(1).longValue() != expectedSeq) {
                throw new IllegalStateException("Non-contiguous journal sequence");
            }
            ActionType action = ActionType.valueOf(arr.get(2).textValue());
            TargetScope scope = TargetScope.valueOf(arr.get(3).textValue());
            validateActionScope(action, scope);
            UUID targetId = UUID.fromString(arr.get(4).textValue());
            JsonNode incNode = arr.get(5);
            String incarnation = incNode.isIntegralNumber()
                ? Long.toString(incNode.longValue())
                : (incNode.isTextual() ? incNode.textValue() : null);
            if (incarnation == null || incarnation.isBlank()) {
                throw new IllegalStateException("Invalid journal incarnation");
            }
            String rawTs = arr.get(6).textValue();
            if (rawTs == null || !STRICT_UTC_SECONDS.matcher(rawTs).matches()) {
                throw new IllegalStateException("Invalid journal UTC timestamp format");
            }
            Instant revokedAt = Instant.parse(rawTs);
            JsonNode ownerNode = arr.get(7);
            if (
                !ownerNode.isNull() &&
                (!ownerNode.isTextual() || !HEX64.matcher(ownerNode.textValue()).matches())
            ) {
                throw new IllegalStateException("Invalid journal owner hash");
            }
            out.add(new ParsedEntry(expectedSeq, macHex, action, scope, targetId, incarnation, revokedAt));
            prevMac = HexFormat.of().parseHex(macHex);
            expectedSeq++;
        }
        return out;
    }

    private boolean verifyCheckpoint(long journalSeq, String journalMac) throws IOException {
        if (!Files.exists(checkpointPath)) {
            return journalSeq == 0L;
        }
        JsonNode cp = json.readTree(Files.readString(checkpointPath, StandardCharsets.UTF_8));
        if (
            !cp.isObject() ||
            !cp.path("sequence").isIntegralNumber() ||
            !cp.path("macHex").isTextual() ||
            !cp.path("checkpointMac").isTextual()
        ) {
            return false;
        }
        long cpSeq = cp.get("sequence").longValue();
        String cpMac = cp.get("macHex").textValue();
        String cpAuth = cp.get("checkpointMac").textValue();
        String expectedAuth = computeCheckpointMac(cpSeq, cpMac);
        if (
            !MessageDigest.isEqual(
                expectedAuth.getBytes(StandardCharsets.US_ASCII),
                cpAuth.getBytes(StandardCharsets.US_ASCII)
            )
        ) {
            return false;
        }
        return (
            cpSeq == journalSeq &&
            journalMac != null &&
            MessageDigest.isEqual(
                journalMac.getBytes(StandardCharsets.US_ASCII),
                cpMac.getBytes(StandardCharsets.US_ASCII)
            )
        );
    }

    private void appendFsyncLine(String line) throws IOException {
        byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
        try (
            FileChannel ch = FileChannel.open(
                journalPath,
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE,
                StandardOpenOption.APPEND
            )
        ) {
            ByteBuffer buf = ByteBuffer.wrap(bytes);
            while (buf.hasRemaining()) {
                ch.write(buf);
            }
            ch.force(true);
        }
        restrictFilePermissions(journalPath);
    }

    private void writeCheckpointFsync(long sequence, String macHex) throws IOException {
        String payload = json.writeValueAsString(
            Map.of(
                "sequence",
                sequence,
                "macHex",
                macHex,
                "checkpointMac",
                computeCheckpointMac(sequence, macHex)
            )
        );
        Path tmp = checkpointPath.resolveSibling(checkpointPath.getFileName() + ".tmp");
        try (
            FileChannel ch = FileChannel.open(
                tmp,
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING
            )
        ) {
            ByteBuffer buf = ByteBuffer.wrap(payload.getBytes(StandardCharsets.UTF_8));
            while (buf.hasRemaining()) {
                ch.write(buf);
            }
            ch.force(true);
        }
        restrictFilePermissions(tmp);
        try {
            Files.move(
                tmp,
                checkpointPath,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            );
        } catch (IOException atomicUnsupported) {
            Files.move(tmp, checkpointPath, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private String encodeCanonicalArray(
        long sequence,
        ActionType actionType,
        TargetScope targetScope,
        UUID targetId,
        String incarnationOrEpoch,
        String timestampUtc,
        String ownerHashOrNull
    ) {
        if (incarnationOrEpoch == null || incarnationOrEpoch.isBlank()) {
            throw new IllegalArgumentException("Blank incarnation");
        }
        try {
            Object inc = incarnationOrEpoch.matches("^(0|[1-9][0-9]*)$")
                ? Long.parseLong(incarnationOrEpoch)
                : incarnationOrEpoch;
            return json.writeValueAsString(
                Arrays.asList(
                    SCHEMA_VERSION,
                    sequence,
                    actionType.name(),
                    targetScope.name(),
                    targetId.toString(),
                    inc,
                    timestampUtc,
                    ownerHashOrNull
                )
            );
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private String computeRecordMacHex(byte[] prevMac32, byte[] canonicalUtf8) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(journalKey, "HmacSHA256"));
            mac.update(prevMac32);
            mac.update(canonicalUtf8);
            return HexFormat.of().formatHex(mac.doFinal());
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private String computeCheckpointMac(long sequence, String macHex) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(journalKey, "HmacSHA256"));
            mac.update(
                ("tg-journal-checkpoint-v1:" + sequence + ":" + macHex).getBytes(StandardCharsets.US_ASCII)
            );
            return HexFormat.of().formatHex(mac.doFinal());
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private String computeOwnerHash(UUID ownerAccountId) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(ownerPseudonymKey, "HmacSHA256"));
            mac.update(("tg-owner-v1:" + ownerAccountId).getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(mac.doFinal());
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void ensureDirectory(Path dir) throws IOException {
        if (dir == null) {
            return;
        }
        Files.createDirectories(dir);
        try {
            Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
        } catch (UnsupportedOperationException ignored) {
            // Windows NTFS ACLs apply locally; Linux containers enforce 0700.
        }
    }

    private static void restrictFilePermissions(Path file) {
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException ignored) {
            // Best-effort POSIX 0600 on Linux/Docker.
        }
    }

    private record CursorRow(long sequence, String macHex) {}

    private record ParsedEntry(
        long sequence,
        String macHex,
        ActionType actionType,
        TargetScope targetScope,
        UUID targetId,
        String incarnationOrEpoch,
        Instant revokedAt
    ) {}
}
