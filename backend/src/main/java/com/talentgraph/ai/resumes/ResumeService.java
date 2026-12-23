package com.talentgraph.ai.resumes;

import static com.talentgraph.ai.shared.api.ApiErrorCode.*;

import com.talentgraph.ai.identity.AccountModerationPort;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.resumes.ResumeModels.*;
import com.talentgraph.ai.resumes.messaging.OutboxWriter;
import com.talentgraph.ai.resumes.messaging.ResumeProcessingJobCreatedEvent;
import com.talentgraph.ai.resumes.parsing.ParserProperties;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.api.PageResponse;
import com.talentgraph.ai.shared.ports.PrivateObjectStore;
import com.talentgraph.ai.shared.ports.ResumeLifecyclePort;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ResumeService implements ResumeLifecyclePort {

    private final OutboxWriter outbox;
    private final JdbcTemplate db;
    private final ObjectProvider<PlatformTransactionManager> txManagerProvider;
    private final AccountModerationPort identityPort;
    private final LocalPrivateObjectStore objectStore;
    private final UploadContentValidator contentValidator;
    private final SyntheticFixtureAdmissionVerifier fixtureVerifier;
    private final StorageProperties storageProps;
    private final ParserProperties parserProps;
    private final KeysetCursor cursors;
    private final Clock clock;
    private final Semaphore uploadSlots;

    public ResumeService(
        @Lazy JdbcTemplate db,
        ObjectProvider<PlatformTransactionManager> txManagerProvider,
        AccountModerationPort identityPort,
        LocalPrivateObjectStore objectStore,
        UploadContentValidator contentValidator,
        SyntheticFixtureAdmissionVerifier fixtureVerifier,
        StorageProperties storageProps,
        ParserProperties parserProps,
        KeysetCursor cursors,
        Clock clock,
        OutboxWriter outbox
    ) {
        this.outbox = outbox;
        this.db = db;
        this.txManagerProvider = txManagerProvider;
        this.identityPort = identityPort;
        this.objectStore = objectStore;
        this.contentValidator = contentValidator;
        this.fixtureVerifier = fixtureVerifier;
        this.storageProps = storageProps;
        this.parserProps = parserProps;
        this.cursors = cursors;
        this.clock = clock;
        this.uploadSlots = new Semaphore(storageProps.maxConcurrentUploads(), true);
    }

    public void acquireUploadSlot() {
        if (storageProps.publicDemoReadonly()) {
            throw new ApiException(ROLE_DENIED, null);
        }
        if (!uploadSlots.tryAcquire()) {
            throw new ApiException(TEMPORARILY_UNAVAILABLE, 5);
        }
    }

    public void releaseUploadSlot() {
        uploadSlots.release();
    }

    /**
     * Convenience entry point for programmatic callers that have not already acquired an upload slot.
     */
    public UploadOutcome uploadResume(AuthenticatedPrincipal principal, UUID requestKey, MultipartFile file) {
        acquireUploadSlot();
        try {
            return uploadResumeWithSlotHeld(principal, requestKey, file);
        } finally {
            releaseUploadSlot();
        }
    }

    /**
     * Streams, validates, verifies signed synthetic provenance, and atomically attaches a resume
     * plus initial PENDING processing job without holding SQL locks across I/O.
     */
    UploadOutcome uploadResumeWithSlotHeld(
        AuthenticatedPrincipal principal,
        UUID requestKey,
        MultipartFile file
    ) {
        if (storageProps.publicDemoReadonly()) {
            throw new ApiException(ROLE_DENIED, null);
        }
        PrivateObjectStore.StagedObject staged = null;
        final boolean[] promotedFlag = new boolean[] { false };
        boolean sqlCommitted = false;
        try {
            String mediaType = contentValidator.validateExtensionAndMediaType(
                file.getOriginalFilename(),
                file.getContentType()
            );

            try (InputStream stream = file.getInputStream()) {
                staged = objectStore.stageStream(stream, storageProps.maxUploadBytes());
            } catch (IOException io) {
                throw new ApiException(TEMPORARILY_UNAVAILABLE, 5);
            }

            try {
                contentValidator.validateStagedContent(
                    objectStore.stagedFilePath(staged.objectKey()),
                    mediaType,
                    staged.byteSize()
                );
            } catch (IOException io) {
                throw new ApiException(TEMPORARILY_UNAVAILABLE, 5);
            }

            fixtureVerifier.requireVerifiedFixture(mediaType, staged.byteSize(), staged.contentDigest());

            PlatformTransactionManager txManager = txManagerProvider.getIfAvailable();
            if (txManager == null) {
                throw new ApiException(TEMPORARILY_UNAVAILABLE, 5);
            }
            TransactionTemplate tx = new TransactionTemplate(txManager);
            final PrivateObjectStore.StagedObject stagedFinal = staged;

            UploadOutcome outcome = tx.execute(status ->
                attachUnderLock(principal, requestKey, mediaType, stagedFinal, promotedFlag)
            );
            sqlCommitted = outcome != null && outcome.created();
            return outcome;
        } finally {
            // Inspect promotedFlag[0] directly so SQL INSERT/COMMIT failures never orphan promoted objects (HIGH-2).
            if (staged != null && !sqlCommitted) {
                if (promotedFlag[0]) {
                    try {
                        objectStore.deleteCommitted(staged.objectKey());
                    } catch (IOException ignored) {
                        // Best-effort cleanup of promoted file on SQL rollback.
                    }
                } else {
                    objectStore.discardStaged(staged.objectKey());
                }
            }
        }
    }

    private UploadOutcome attachUnderLock(
        AuthenticatedPrincipal principal,
        UUID requestKey,
        String mediaType,
        PrivateObjectStore.StagedObject staged,
        boolean[] promotedFlag
    ) {
        // TG-005 / TG-008: acquire transaction-scoped advisory lock on staging locator BEFORE any domain row lock.
        db.queryForObject(
            "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
            Object.class,
            staged.objectKey()
        );
        Boolean withinDeadline = db.queryForObject(
            "SELECT clock_timestamp() <= ?",
            Boolean.class,
            OffsetDateTime.ofInstant(staged.stagingDeadline(), ZoneOffset.UTC)
        );
        if (!Boolean.TRUE.equals(withinDeadline)) {
            throw new ApiException(TEMPORARILY_UNAVAILABLE, 5);
        }

        // Canonical TG-005 lock order: account (FOR SHARE) -> session (FOR SHARE) -> profile (FOR UPDATE).
        identityPort.requireLiveUnderLock(principal, false);
        UUID profileId = lockLiveProfileId(principal.accountId());

        // Check existing (profile_id, request_key) under profile lock.
        var existingRows = db.query(
            """
            SELECT id, content_digest, byte_size, media_type, uploaded_at, revoked_at
            FROM resume
            WHERE profile_id = ? AND request_key = ?
            FOR UPDATE
            """,
            (rs, i) ->
                new ExistingResumeRow(
                    rs.getObject("id", UUID.class),
                    rs.getString("content_digest"),
                    rs.getInt("byte_size"),
                    rs.getString("media_type"),
                    rs.getObject("uploaded_at", OffsetDateTime.class).toInstant(),
                    rs.getTimestamp("revoked_at") != null
                ),
            profileId,
            requestKey
        );

        if (!existingRows.isEmpty()) {
            ExistingResumeRow existing = existingRows.getFirst();
            if (existing.revoked()) {
                throw new ApiException(NOT_FOUND, null);
            }
            boolean digestMatches =
                existing.contentDigest() != null &&
                MessageDigest.isEqual(
                    existing.contentDigest().getBytes(StandardCharsets.US_ASCII),
                    staged.contentDigest().getBytes(StandardCharsets.US_ASCII)
                );
            if (!digestMatches) {
                throw new ApiException(INTENT_CONFLICT, null);
            }
            var job = findLatestProcessingJob(existing.id());
            return new UploadOutcome(
                new ResumeView(
                    existing.id(),
                    existing.uploadedAt(),
                    existing.byteSize(),
                    job.jobId(),
                    existing.mediaType(),
                    job.state(),
                    job.screeningStatus()
                ),
                false
            );
        }

        try {
            objectStore.promoteToCommitted(staged.objectKey());
            promotedFlag[0] = true;
        } catch (IOException io) {
            throw new ApiException(TEMPORARILY_UNAVAILABLE, 5);
        }

        UUID resumeId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        Instant uploadedAt = db
            .query(
                """
                INSERT INTO resume(id, profile_id, request_key, object_key, content_digest,
                                   source_revision, media_type, byte_size, uploaded_at)
                VALUES (?, ?, ?, ?, ?, 0, ?, ?, clock_timestamp())
                RETURNING uploaded_at
                """,
                (rs, i) -> rs.getObject(1, OffsetDateTime.class).toInstant(),
                resumeId,
                profileId,
                requestKey,
                staged.objectKey(),
                staged.contentDigest(),
                mediaType,
                staged.byteSize()
            )
            .getFirst();

        db.update(
            """
            INSERT INTO processing_job(id, resume_id, processing_version, state, generation,
                                       attempts, lease_until, next_attempt_at, safe_reason,
                                       created_at, updated_at)
            VALUES (?, ?, 1, 'PENDING', 0, 0, NULL, clock_timestamp(), NULL,
                    clock_timestamp(), clock_timestamp())
            """,
            jobId,
            resumeId
        );

        db.update(
            """
            INSERT INTO cv_screening_result(processing_job_id, profile_id, resume_id,
                                            screening_status, reason_codes, evidence_summary,
                                            confidence_level, rule_version,
                                            retry_eligible, human_review_required, stage2_eligible,
                                            created_at, updated_at)
            VALUES (?, ?, ?, 'PENDING_SCREENING', '{}'::text[],
                    'Queued for local Stage 1 CV Quality Gate screening.',
                    'LOW', ?, FALSE, FALSE, FALSE,
                    clock_timestamp(), clock_timestamp())
            """,
            jobId,
            profileId,
            resumeId,
            parserProps.ruleVersion()
        );

        outbox.enqueue(ResumeProcessingJobCreatedEvent.upload(jobId));
        return new UploadOutcome(
            new ResumeView(
                resumeId,
                uploadedAt,
                staged.byteSize(),
                jobId,
                mediaType,
                "PENDING",
                "PENDING_SCREENING"
            ),
            true
        );
    }

    /**
     * Reaps expired unattached staging files using the same locator advisory lock and READ COMMITTED
     * committed-reference check (TG-005 / TG-008). Deletes bytes outside SQL.
     */
    public int reapExpiredStaging() {
        Instant cutoff = clock.instant().minusSeconds(storageProps.stagingTtlSeconds());
        List<String> candidates = objectStore.listExpiredStagingKeys(cutoff);
        PlatformTransactionManager txManager = txManagerProvider.getIfAvailable();
        if (candidates.isEmpty() || txManager == null) {
            return 0;
        }
        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        int deleted = 0;
        for (String objectKey : candidates) {
            Boolean unreferenced = tx.execute(status -> {
                db.queryForObject(
                    "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                    Object.class,
                    objectKey
                );
                Integer refs = db.queryForObject(
                    "SELECT count(*) FROM resume WHERE object_key = ?",
                    Integer.class,
                    objectKey
                );
                return refs == null || refs == 0;
            });
            if (Boolean.TRUE.equals(unreferenced)) {
                objectStore.discardStaged(objectKey);
                deleted++;
            }
        }
        return deleted;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<ResumeView> listResumes(
        AuthenticatedPrincipal principal,
        String cursor,
        Integer rawLimit
    ) {
        int limit = PageResponse.parseLimit(rawLimit);
        UUID profileId = requireLiveProfileIdRead(principal.accountId());
        String scope = "account:" + principal.accountId() + ":profile:" + profileId;
        String route = "/api/v1/resumes";
        String filtersHash = KeysetCursor.sha256Hex("none");
        String sort = "uploadedAt:desc,id:asc";

        Instant afterUploaded = null;
        UUID afterId = null;
        if (cursor != null) {
            String decoded = cursors.decode(cursor, scope, route, filtersHash, sort, "v1");
            String[] parts = decoded.split("\\|", 2);
            if (parts.length != 2) {
                throw new ApiException(INVALID_CURSOR, null);
            }
            try {
                afterUploaded = Instant.parse(parts[0]);
                afterId = UUID.fromString(parts[1]);
            } catch (RuntimeException invalid) {
                throw new ApiException(INVALID_CURSOR, null);
            }
        }

        StringBuilder sql = new StringBuilder(
            """
            SELECT r.id, r.uploaded_at, r.byte_size, r.media_type,
                   pj.id AS job_id, pj.state AS job_state,
                   s.screening_status
            FROM resume r
            JOIN LATERAL (
                SELECT id, state FROM processing_job
                WHERE resume_id = r.id
                ORDER BY processing_version DESC
                LIMIT 1
            ) pj ON TRUE
            LEFT JOIN cv_screening_result s
              ON s.processing_job_id = pj.id AND s.profile_id = r.profile_id
            WHERE r.profile_id = ? AND r.revoked_at IS NULL
            """
        );
        List<Object> params = new ArrayList<>();
        params.add(profileId);
        if (afterUploaded != null) {
            OffsetDateTime ts = OffsetDateTime.ofInstant(afterUploaded, ZoneOffset.UTC);
            sql.append(" AND (r.uploaded_at < ? OR (r.uploaded_at = ? AND r.id > ?))");
            params.add(ts);
            params.add(ts);
            params.add(afterId);
        }
        sql.append(" ORDER BY r.uploaded_at DESC, r.id ASC LIMIT ?");
        params.add(limit + 1);

        var rows = db.query(
            sql.toString(),
            (rs, i) ->
                new ResumeView(
                    rs.getObject("id", UUID.class),
                    rs.getObject("uploaded_at", OffsetDateTime.class).toInstant(),
                    rs.getInt("byte_size"),
                    rs.getObject("job_id", UUID.class),
                    rs.getString("media_type"),
                    rs.getString("job_state"),
                    rs.getString("screening_status")
                ),
            params.toArray()
        );

        boolean hasMore = rows.size() > limit;
        var items = hasMore ? rows.subList(0, limit) : rows;
        String nextCursor = hasMore
            ? cursors.encode(
                scope,
                route,
                filtersHash,
                sort,
                "v1",
                items.getLast().uploadedAt().toString() + "|" + items.getLast().resumeId()
            )
            : null;
        return new PageResponse<>(items, new PageResponse.PageMeta(limit, hasMore, nextCursor));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ResumeView getResume(AuthenticatedPrincipal principal, UUID resumeId) {
        UUID profileId = requireLiveProfileIdRead(principal.accountId());
        var rows = db.query(
            """
            SELECT r.id, r.uploaded_at, r.byte_size, r.media_type,
                   pj.id AS job_id, pj.state AS job_state,
                   s.screening_status
            FROM resume r
            JOIN LATERAL (
                SELECT id, state FROM processing_job
                WHERE resume_id = r.id
                ORDER BY processing_version DESC
                LIMIT 1
            ) pj ON TRUE
            LEFT JOIN cv_screening_result s
              ON s.processing_job_id = pj.id AND s.profile_id = r.profile_id
            WHERE r.id = ? AND r.profile_id = ? AND r.revoked_at IS NULL
            """,
            (rs, i) ->
                new ResumeView(
                    rs.getObject("id", UUID.class),
                    rs.getObject("uploaded_at", OffsetDateTime.class).toInstant(),
                    rs.getInt("byte_size"),
                    rs.getObject("job_id", UUID.class),
                    rs.getString("media_type"),
                    rs.getString("job_state"),
                    rs.getString("screening_status")
                ),
            resumeId,
            profileId
        );
        if (rows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        return rows.getFirst();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ProcessingView getProcessingJob(AuthenticatedPrincipal principal, UUID jobId) {
        UUID profileId = requireLiveProfileIdRead(principal.accountId());
        var rows = db.query(
            """
            SELECT pj.id, pj.resume_id, pj.state, pj.attempts, pj.safe_reason
            FROM processing_job pj
            JOIN resume r ON r.id = pj.resume_id
            WHERE pj.id = ? AND r.profile_id = ? AND r.revoked_at IS NULL
            """,
            (rs, i) ->
                new ProcessingView(
                    rs.getObject("id", UUID.class),
                    rs.getObject("resume_id", UUID.class),
                    rs.getString("state"),
                    rs.getInt("attempts"),
                    rs.getString("safe_reason")
                ),
            jobId,
            profileId
        );
        if (rows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        return rows.getFirst();
    }

    // ---- ResumeLifecyclePort (invoked inside Profiles cleanup transactions) ----

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public RevokedResumeRef revokeResumeUnderLock(UUID profileId, UUID resumeId) {
        var rows = db.query(
            """
            SELECT id, object_key, source_revision
            FROM resume
            WHERE id = ? AND profile_id = ?
            FOR UPDATE
            """,
            (rs, i) ->
                new RevokedResumeRef(
                    rs.getObject("id", UUID.class),
                    rs.getString("object_key"),
                    rs.getLong("source_revision")
                ),
            resumeId,
            profileId
        );
        if (rows.isEmpty()) {
            return null;
        }
        RevokedResumeRef ref = rows.getFirst();
        db.update(
            "UPDATE resume SET revoked_at = COALESCE(revoked_at, clock_timestamp()) WHERE id = ?",
            resumeId
        );
        cancelActiveJobs(profileId, resumeId);
        return ref;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<RevokedResumeRef> revokeAllForProfileUnderLock(UUID profileId) {
        // Strict table-by-table TG-005 lock order: resume (id ASC) -> processing_job (id ASC) -> cv_screening_result (processing_job_id ASC).
        var refs = db.query(
            """
            SELECT id, object_key, source_revision
            FROM resume
            WHERE profile_id = ?
            ORDER BY id ASC
            FOR UPDATE
            """,
            (rs, i) ->
                new RevokedResumeRef(
                    rs.getObject("id", UUID.class),
                    rs.getString("object_key"),
                    rs.getLong("source_revision")
                ),
            profileId
        );
        if (refs.isEmpty()) {
            return refs;
        }
        for (RevokedResumeRef ref : refs) {
            db.update(
                "UPDATE resume SET revoked_at = COALESCE(revoked_at, clock_timestamp()) WHERE id = ?",
                ref.resumeId()
            );
        }
        var activeJobIds = db.queryForList(
            """
            SELECT pj.id
            FROM processing_job pj
            JOIN resume r ON r.id = pj.resume_id
            WHERE r.profile_id = ? AND pj.state IN ('PENDING', 'PROCESSING')
            ORDER BY pj.id ASC
            FOR UPDATE OF pj
            """,
            UUID.class,
            profileId
        );
        for (UUID jobId : activeJobIds) {
            db.update(
                """
                UPDATE processing_job
                SET state = 'CANCELLED', generation = generation + 1,
                    lease_until = NULL, next_attempt_at = NULL, updated_at = clock_timestamp()
                WHERE id = ?
                """,
                jobId
            );
        }
        var screeningJobIds = db.queryForList(
            """
            SELECT processing_job_id
            FROM cv_screening_result
            WHERE profile_id = ?
            ORDER BY processing_job_id ASC
            FOR UPDATE
            """,
            UUID.class,
            profileId
        );
        for (UUID sJobId : screeningJobIds) {
            db.update(
                """
                UPDATE cv_screening_result
                SET stage2_eligible = FALSE, human_review_required = FALSE, updated_at = clock_timestamp()
                WHERE processing_job_id = ? AND profile_id = ?
                """,
                sJobId,
                profileId
            );
        }
        return refs;
    }

    private void prelockProfileJobsAndScreening(UUID profileId) {
        db.queryForList(
            """
            SELECT pj.id FROM processing_job pj
            JOIN resume r ON r.id = pj.resume_id
            WHERE r.profile_id = ?
            ORDER BY pj.id ASC
            FOR UPDATE OF pj
            """,
            UUID.class,
            profileId
        );
        db.queryForList(
            """
            SELECT processing_job_id FROM cv_screening_result
            WHERE profile_id = ?
            ORDER BY processing_job_id ASC
            FOR UPDATE
            """,
            UUID.class,
            profileId
        );
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void prelockDerivedForProfile(UUID profileId) {
        // Take each table across the entire profile before the next to avoid cross-resume lock inversions.
        prelockProfileJobsAndScreening(profileId);
        db.queryForList(
            """
            SELECT e.processing_job_id FROM extraction e
            JOIN processing_job pj ON pj.id = e.processing_job_id
            JOIN resume r ON r.id = pj.resume_id
            WHERE r.profile_id = ?
            ORDER BY e.processing_job_id ASC
            FOR UPDATE OF e
            """,
            UUID.class,
            profileId
        );
        db.queryForList(
            """
            SELECT oe.id FROM outbox_event oe
            JOIN processing_job pj ON pj.id = oe.processing_job_id
            JOIN resume r ON r.id = pj.resume_id
            WHERE r.profile_id = ?
            ORDER BY oe.id ASC FOR UPDATE OF oe
            """,
            UUID.class,
            profileId
        );
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void purgeDerivedForProfile(UUID profileId) {
        db.update(
            """
            UPDATE cv_screening_result
            SET duplicate_of_resume_id = NULL, updated_at = clock_timestamp()
            WHERE profile_id = ? AND duplicate_of_resume_id IS NOT NULL
            """,
            profileId
        );
        db.update("DELETE FROM cv_screening_result WHERE profile_id = ?", profileId);
        db.update(
            """
            DELETE FROM extraction
            WHERE processing_job_id IN (
                SELECT pj.id FROM processing_job pj
                JOIN resume r ON r.id = pj.resume_id
                WHERE r.profile_id = ?
            )
            """,
            profileId
        );
        db.update(
            """
            DELETE FROM outbox_event WHERE processing_job_id IN (
                SELECT pj.id FROM processing_job pj JOIN resume r ON r.id = pj.resume_id
                WHERE r.profile_id = ?
            )
            """,
            profileId
        );
        db.update(
            """
            DELETE FROM processing_job
            WHERE resume_id IN (SELECT id FROM resume WHERE profile_id = ?)
            """,
            profileId
        );
    }

    private void prelockResumeJobsAndScreening(UUID profileId, UUID resumeId) {
        db.queryForList(
            "SELECT id FROM processing_job WHERE resume_id = ? ORDER BY id ASC FOR UPDATE",
            UUID.class,
            resumeId
        );
        if (profileId != null) {
            db.queryForList(
                """
                SELECT processing_job_id FROM cv_screening_result
                WHERE profile_id = ? AND (resume_id = ? OR duplicate_of_resume_id = ?)
                ORDER BY processing_job_id ASC FOR UPDATE
                """,
                UUID.class,
                profileId,
                resumeId,
                resumeId
            );
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void prelockDerivedForResume(UUID profileId, UUID resumeId) {
        prelockResumeJobsAndScreening(profileId, resumeId);
        db.queryForList(
            """
            SELECT e.processing_job_id FROM extraction e
            JOIN processing_job pj ON pj.id = e.processing_job_id
            WHERE pj.resume_id = ?
            ORDER BY e.processing_job_id ASC
            FOR UPDATE OF e
            """,
            UUID.class,
            resumeId
        );
        db.queryForList(
            """
            SELECT oe.id FROM outbox_event oe
            JOIN processing_job pj ON pj.id = oe.processing_job_id
            WHERE pj.resume_id = ?
            ORDER BY oe.id ASC FOR UPDATE OF oe
            """,
            UUID.class,
            resumeId
        );
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void purgeDerivedForResume(UUID profileId, UUID resumeId) {
        if (profileId != null) {
            db.update(
                """
                UPDATE cv_screening_result
                SET duplicate_of_resume_id = NULL, updated_at = clock_timestamp()
                WHERE profile_id = ? AND duplicate_of_resume_id = ?
                """,
                profileId,
                resumeId
            );
            db.update(
                "DELETE FROM cv_screening_result WHERE profile_id = ? AND resume_id = ?",
                profileId,
                resumeId
            );
        }
        db.update(
            """
            DELETE FROM extraction
            WHERE processing_job_id IN (SELECT id FROM processing_job WHERE resume_id = ?)
            """,
            resumeId
        );
        db.update(
            """
            DELETE FROM outbox_event
            WHERE processing_job_id IN (SELECT id FROM processing_job WHERE resume_id = ?)
            """,
            resumeId
        );
        db.update("DELETE FROM processing_job WHERE resume_id = ?", resumeId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteResumeAnchor(UUID resumeId) {
        db.update("DELETE FROM resume WHERE id = ?", resumeId);
    }

    private void cancelActiveJobs(UUID profileId, UUID resumeId) {
        db.update(
            """
            UPDATE processing_job
            SET state = 'CANCELLED', generation = generation + 1,
                lease_until = NULL, next_attempt_at = NULL, updated_at = clock_timestamp()
            WHERE resume_id = ? AND state IN ('PENDING', 'PROCESSING')
            """,
            resumeId
        );
        db.update(
            """
            UPDATE cv_screening_result
            SET stage2_eligible = FALSE, human_review_required = FALSE, updated_at = clock_timestamp()
            WHERE profile_id = ? AND resume_id = ?
            """,
            profileId,
            resumeId
        );
    }

    private JobSummary findLatestProcessingJob(UUID resumeId) {
        var jobs = db.query(
            """
            SELECT pj.id, pj.state, s.screening_status
            FROM processing_job pj
            LEFT JOIN cv_screening_result s ON s.processing_job_id = pj.id
            WHERE pj.resume_id = ?
            ORDER BY pj.processing_version DESC
            LIMIT 1
            """,
            (rs, i) ->
                new JobSummary(
                    rs.getObject("id", UUID.class),
                    rs.getString("state"),
                    rs.getString("screening_status")
                ),
            resumeId
        );
        if (jobs.isEmpty()) {
            throw new ApiException(TEMPORARILY_UNAVAILABLE, 5);
        }
        return jobs.getFirst();
    }

    private UUID lockLiveProfileId(UUID accountId) {
        var rows = db.queryForList(
            """
            SELECT id FROM profile
            WHERE account_id = ? AND revoked_at IS NULL
            FOR UPDATE
            """,
            UUID.class,
            accountId
        );
        if (rows.isEmpty()) {
            throw new ApiException(INVALID_STATE, null);
        }
        return rows.getFirst();
    }

    private UUID requireLiveProfileIdRead(UUID accountId) {
        var rows = db.queryForList(
            """
            SELECT id FROM profile
            WHERE account_id = ? AND revoked_at IS NULL
            """,
            UUID.class,
            accountId
        );
        if (rows.isEmpty()) {
            throw new ApiException(INVALID_STATE, null);
        }
        return rows.getFirst();
    }

    private record ExistingResumeRow(
        UUID id,
        String contentDigest,
        int byteSize,
        String mediaType,
        Instant uploadedAt,
        boolean revoked
    ) {}

    private record JobSummary(UUID jobId, String state, String screeningStatus) {}
}
