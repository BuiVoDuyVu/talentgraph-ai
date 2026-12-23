package com.talentgraph.ai.resumes;

import com.talentgraph.ai.resumes.parsing.OwnerDuplicateDetector;
import com.talentgraph.ai.resumes.parsing.ParserProperties;
import com.talentgraph.ai.resumes.parsing.SafeDocumentParser;
import com.talentgraph.ai.resumes.parsing.Stage1CvQualityGate;
import com.talentgraph.ai.resumes.parsing.Stage1ScreeningEvaluator;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.sql.Array;
import java.sql.PreparedStatement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Durable PostgreSQL-backed resume processing & Stage 1 CV Quality Gate worker (FR-08, TG-007, ADR-014).
 * Uses short FOR UPDATE SKIP LOCKED claim/reclaim transactions, DB-clock 120s leases, exact TG-007
 * SHA-256 deterministic backoff (5s / 10s + 0..1000ms), zero SQL locks across file I/O or parsing,
 * and canonical TG-005 lock ordering + generation/lease fencing at publication.
 */
@Service
public class ProcessingJobWorker {

    private static final Set<String> VALID_SAFE_REASONS = Set.of(
        "SCAN_ONLY_UNSUPPORTED",
        "CORRUPT_ARCHIVE",
        "OVERSIZED",
        "UNSAFE_CONTENT",
        "INVALID_EXTRACTION",
        "ATTEMPTS_EXHAUSTED"
    );

    public enum PublishStatus {
        PUBLISHED,
        RETRY_SCHEDULED,
        FENCED_ABORTED,
    }

    public record ClaimedJob(
        UUID jobId,
        UUID resumeId,
        UUID profileId,
        String objectKey,
        String mediaType,
        String contentDigest,
        long sourceRevision,
        int processingVersion,
        long generation,
        int attempts,
        boolean preApprovedForStage2
    ) {}

    private final JdbcTemplate db;
    private final ObjectProvider<PlatformTransactionManager> txManagerProvider;
    private final LocalPrivateObjectStore objectStore;
    private final SafeDocumentParser parser;
    private final OwnerDuplicateDetector duplicateDetector;
    private final Stage1CvQualityGate qualityGate;
    private final Stage1ScreeningEvaluator evaluator;
    private final ObjectProvider<Stage2ExtractionHook> stage2HookProvider;
    private final ProcessingJobProperties props;
    private final ParserProperties parserProps;

    public ProcessingJobWorker(
        @Lazy JdbcTemplate db,
        ObjectProvider<PlatformTransactionManager> txManagerProvider,
        LocalPrivateObjectStore objectStore,
        SafeDocumentParser parser,
        OwnerDuplicateDetector duplicateDetector,
        Stage1CvQualityGate qualityGate,
        Stage1ScreeningEvaluator evaluator,
        ObjectProvider<Stage2ExtractionHook> stage2HookProvider,
        ProcessingJobProperties props,
        ParserProperties parserProps
    ) {
        this.db = db;
        this.txManagerProvider = txManagerProvider;
        this.objectStore = objectStore;
        this.parser = parser;
        this.duplicateDetector = duplicateDetector;
        this.qualityGate = qualityGate;
        this.evaluator = evaluator;
        this.stage2HookProvider = stage2HookProvider;
        this.props = props;
        this.parserProps = parserProps;
    }

    /**
     * Exact TG-007 deterministic retry backoff:
     * Attempt 1 -> 5000ms, Attempt 2 -> 10000ms, plus 0..1000ms derived from the first two unsigned
     * SHA-256 bytes of (jobId + ":" + failedAttempt) modulo 1001.
     */
    public static long computeBackoffMs(UUID jobId, int failedAttempt) {
        if (jobId == null) {
            throw new IllegalArgumentException("jobId must not be null");
        }
        if (failedAttempt <= 0) {
            throw new IllegalArgumentException("failedAttempt must be >= 1");
        }
        long baseMs = failedAttempt == 1 ? 5_000L : 10_000L;
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] digest = sha.digest(
                (jobId.toString() + ":" + failedAttempt).getBytes(StandardCharsets.UTF_8)
            );
            int firstTwoUnsigned = ((digest[0] & 0xFF) << 8) | (digest[1] & 0xFF);
            long jitterMs = firstTwoUnsigned % 1001;
            return baseMs + jitterMs;
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /**
     * One bounded polling sweep: reclaims expired leases & revoked pending jobs, then claims and
     * processes up to batchSize due jobs sequentially (bounded concurrency matching parser slots).
     */
    public int pollOnce() {
        PlatformTransactionManager txManager = txManagerProvider.getIfAvailable();
        if (txManager == null) {
            return 0;
        }
        reclaimExpiredLeases();
        int processed = 0;
        for (int i = 0; i < props.batchSize(); i++) {
            ClaimedJob claimed = claimNextDueJob();
            if (claimed == null) {
                break;
            }
            try {
                executeClaimedJob(claimed);
            } catch (RuntimeException ignored) {
                // Isolate single-job transient failures so subsequent due jobs in the batch still execute;
                // bounded DB-clock lease expiry guarantees safe reclaim and retry of the failed claim.
            }
            processed++;
        }
        return processed;
    }

    /**
     * Reclaims expired PROCESSING leases (lease_until <= clock_timestamp()) and cancels stray PENDING
     * jobs on revoked resumes/profiles in two separate short transactions, strictly updating all
     * processing_job rows (id ASC) before cv_screening_result rows (processing_job_id ASC) (MEDIUM-3).
     */
    public int reclaimExpiredLeases() {
        PlatformTransactionManager txManager = txManagerProvider.getIfAvailable();
        if (txManager == null) {
            return 0;
        }
        TransactionTemplate tx = new TransactionTemplate(txManager);

        // Transaction 1: cancel any PENDING jobs whose resume or profile has been revoked.
        Integer cancelledRevoked = tx.execute(status -> {
            var revokedPending = db.query(
                """
                SELECT pj.id, r.profile_id
                FROM processing_job pj
                JOIN resume r ON r.id = pj.resume_id
                JOIN profile p ON p.id = r.profile_id
                WHERE pj.state = 'PENDING'
                  AND (r.revoked_at IS NOT NULL OR p.revoked_at IS NOT NULL)
                ORDER BY pj.id ASC
                FOR UPDATE OF pj SKIP LOCKED
                LIMIT ?
                """,
                (rs, i) ->
                    new JobProfileRef(rs.getObject("id", UUID.class), rs.getObject("profile_id", UUID.class)),
                props.batchSize() * 4
            );
            if (revokedPending.isEmpty()) {
                return 0;
            }
            List<JobProfileRef> sorted = new ArrayList<>(revokedPending);
            sorted.sort(Comparator.comparing(JobProfileRef::jobId, ProcessingJobWorker::compareUuidUnsigned));
            for (JobProfileRef ref : sorted) {
                db.update(
                    """
                    UPDATE processing_job
                    SET state = 'CANCELLED', generation = generation + 1,
                        lease_until = NULL, next_attempt_at = NULL, updated_at = clock_timestamp()
                    WHERE id = ?
                    """,
                    ref.jobId()
                );
            }
            for (JobProfileRef ref : sorted) {
                db.update(
                    """
                    UPDATE cv_screening_result
                    SET stage2_eligible = FALSE, human_review_required = FALSE, updated_at = clock_timestamp()
                    WHERE processing_job_id = ? AND profile_id = ?
                    """,
                    ref.jobId(),
                    ref.profileId()
                );
            }
            return sorted.size();
        });

        // Transaction 2: reclaim expired PROCESSING leases (table-by-table processing_job -> cv_screening_result in id ASC order).
        Integer reclaimedExpired = tx.execute(status -> {
            var expired = db.query(
                """
                SELECT pj.id, pj.attempts, r.profile_id,
                       (r.revoked_at IS NOT NULL OR p.revoked_at IS NOT NULL) AS revoked,
                       s.review_decision
                FROM processing_job pj
                JOIN resume r ON r.id = pj.resume_id
                JOIN profile p ON p.id = r.profile_id
                LEFT JOIN cv_screening_result s
                  ON s.processing_job_id = pj.id AND s.profile_id = r.profile_id
                WHERE pj.state = 'PROCESSING'
                  AND pj.lease_until <= clock_timestamp()
                ORDER BY pj.id ASC
                FOR UPDATE OF pj SKIP LOCKED
                LIMIT ?
                """,
                (rs, i) ->
                    new ExpiredJobRow(
                        rs.getObject("id", UUID.class),
                        rs.getInt("attempts"),
                        rs.getObject("profile_id", UUID.class),
                        rs.getBoolean("revoked"),
                        rs.getString("review_decision")
                    ),
                props.batchSize() * 4
            );
            if (expired.isEmpty()) {
                return 0;
            }
            List<ExpiredJobRow> sorted = new ArrayList<>(expired);
            sorted.sort(Comparator.comparing(ExpiredJobRow::jobId, ProcessingJobWorker::compareUuidUnsigned));
            // Pass 1: update all processing_job rows first in id ASC order.
            for (ExpiredJobRow row : sorted) {
                if (row.revoked()) {
                    db.update(
                        """
                        UPDATE processing_job
                        SET state = 'CANCELLED', generation = generation + 1,
                            lease_until = NULL, next_attempt_at = NULL, updated_at = clock_timestamp()
                        WHERE id = ?
                        """,
                        row.jobId()
                    );
                } else if (row.attempts() >= props.maxAttempts()) {
                    db.update(
                        """
                        UPDATE processing_job
                        SET state = 'FAILED', safe_reason = 'ATTEMPTS_EXHAUSTED',
                            generation = generation + 1, lease_until = NULL, next_attempt_at = NULL,
                            updated_at = clock_timestamp()
                        WHERE id = ?
                        """,
                        row.jobId()
                    );
                } else {
                    long backoffMs = computeBackoffMs(row.jobId(), Math.max(1, row.attempts()));
                    db.update(
                        """
                        UPDATE processing_job
                        SET state = 'PENDING', generation = generation + 1,
                            lease_until = NULL,
                            next_attempt_at = clock_timestamp() + (? * INTERVAL '1 millisecond'),
                            updated_at = clock_timestamp()
                        WHERE id = ?
                        """,
                        backoffMs,
                        row.jobId()
                    );
                }
            }
            // Pass 2: update all cv_screening_result rows in processing_job_id ASC order.
            for (ExpiredJobRow row : sorted) {
                if (row.revoked()) {
                    db.update(
                        """
                        UPDATE cv_screening_result
                        SET stage2_eligible = FALSE, human_review_required = FALSE, updated_at = clock_timestamp()
                        WHERE processing_job_id = ? AND profile_id = ?
                        """,
                        row.jobId(),
                        row.profileId()
                    );
                } else if (row.attempts() >= props.maxAttempts()) {
                    updateScreeningExhausted(
                        row.jobId(),
                        row.profileId(),
                        "TRANSIENT_PARSER_TIMEOUT",
                        "Processing did not finish after maximum bounded retries; please upload a clean text-based PDF or DOCX resume."
                    );
                } else if (!"APPROVE_FOR_STAGE2".equals(row.reviewDecision())) {
                    updateScreeningTransientRetry(
                        row.jobId(),
                        row.profileId(),
                        "TRANSIENT_PARSER_TIMEOUT",
                        "Previous processing lease expired before completion; bounded automatic retry scheduled."
                    );
                }
            }
            return sorted.size();
        });
        return (
            (cancelledRevoked == null ? 0 : cancelledRevoked) +
            (reclaimedExpired == null ? 0 : reclaimedExpired)
        );
    }

    /**
     * Claims at most one due PENDING job in a short transaction with FOR UPDATE OF pj SKIP LOCKED,
     * incrementing generation and attempts and establishing a DB-clock lease_until.
     */
    public ClaimedJob claimNextDueJob() {
        return claim(null, null);
    }

    public enum ClaimState {
        CLAIMED,
        NOT_DUE_YET,
        IN_FLIGHT_OR_LOCKED,
        ALREADY_TERMINAL,
        REVOKED_OR_MISSING,
    }

    public record ClaimOutcome(ClaimState state, ClaimedJob job, int attempts, long remainingDelayMs) {}

    public ClaimOutcome claimJobById(UUID jobId) {
        return claimJobById(jobId, null);
    }

    public ClaimOutcome claimJobById(UUID jobId, Integer version) {
        java.util.Objects.requireNonNull(jobId);
        ClaimedJob job = claim(jobId, version);
        if (job != null) {
            return new ClaimOutcome(ClaimState.CLAIMED, job, job.attempts(), 0);
        }
        return inspectMiss(jobId, version);
    }

    public boolean attemptsExhausted(UUID id) {
        return Boolean.TRUE.equals(
            db.queryForObject(
                """
                SELECT EXISTS (SELECT 1 FROM processing_job
                    WHERE id = ? AND state = 'FAILED' AND safe_reason = 'ATTEMPTS_EXHAUSTED')
                """,
                Boolean.class,
                id
            )
        );
    }

    private ClaimOutcome inspectMiss(UUID id, Integer version) {
        var rows = db.query(
            """
            SELECT pj.state, pj.attempts,
                   CEIL(EXTRACT(EPOCH FROM (pj.next_attempt_at - clock_timestamp())) * 1000) AS delay_ms
            FROM processing_job pj
            JOIN resume r ON r.id = pj.resume_id
            JOIN profile p ON p.id = r.profile_id
            WHERE pj.id = ? AND pj.processing_version = COALESCE(?, pj.processing_version)
              AND r.revoked_at IS NULL AND p.revoked_at IS NULL
            """,
            (rs, i) -> classifyMiss(rs.getString("state"), rs.getInt("attempts"), rs.getLong("delay_ms")),
            id,
            version
        );
        return rows.isEmpty() ? new ClaimOutcome(ClaimState.REVOKED_OR_MISSING, null, 0, 0) : rows.getFirst();
    }

    ClaimOutcome classifyMiss(String state, int attempts, long delay) {
        if ("PENDING".equals(state) && attempts < props.maxAttempts() && delay > 0) {
            return new ClaimOutcome(ClaimState.NOT_DUE_YET, null, attempts, delay);
        }
        boolean busy =
            "PROCESSING".equals(state) || ("PENDING".equals(state) && attempts < props.maxAttempts());
        return new ClaimOutcome(
            busy ? ClaimState.IN_FLIGHT_OR_LOCKED : ClaimState.ALREADY_TERMINAL,
            null,
            attempts,
            0
        );
    }

    private static final String DUE_JOB = """
        SELECT pj.id, pj.resume_id, r.profile_id, r.object_key, r.media_type,
               r.content_digest, r.source_revision, pj.processing_version,
               pj.generation, pj.attempts,
               (s.review_decision = 'APPROVE_FOR_STAGE2' AND s.screening_status = 'VALID') AS pre_approved
        FROM processing_job pj
        JOIN resume r ON r.id = pj.resume_id
        JOIN profile p ON p.id = r.profile_id
        LEFT JOIN cv_screening_result s
          ON s.processing_job_id = pj.id AND s.profile_id = r.profile_id
        WHERE pj.state = 'PENDING'
          AND pj.id = COALESCE(?, pj.id)
          AND pj.processing_version = COALESCE(?, pj.processing_version)
          AND pj.attempts < ?
          AND (pj.next_attempt_at IS NULL OR pj.next_attempt_at <= clock_timestamp())
          AND r.revoked_at IS NULL
          AND p.revoked_at IS NULL
        ORDER BY pj.next_attempt_at ASC NULLS FIRST, pj.created_at ASC, pj.id ASC
        FOR UPDATE OF pj SKIP LOCKED
        LIMIT 1
        """;

    private ClaimedJob claim(UUID jobId, Integer version) {
        PlatformTransactionManager manager = txManagerProvider.getIfAvailable();
        if (manager == null) {
            return null;
        }
        return new TransactionTemplate(manager).execute(status -> {
            var rows = db.query(DUE_JOB, this::mapClaim, jobId, version, props.maxAttempts());
            return rows.isEmpty() ? null : startLease(rows.getFirst());
        });
    }

    private ClaimedJob mapClaim(java.sql.ResultSet rs, int index) throws java.sql.SQLException {
        return new ClaimedJob(
            rs.getObject("id", UUID.class),
            rs.getObject("resume_id", UUID.class),
            rs.getObject("profile_id", UUID.class),
            rs.getString("object_key"),
            rs.getString("media_type"),
            rs.getString("content_digest"),
            rs.getLong("source_revision"),
            rs.getInt("processing_version"),
            rs.getLong("generation"),
            rs.getInt("attempts"),
            rs.getBoolean("pre_approved")
        );
    }

    private ClaimedJob startLease(ClaimedJob row) {
        var updated = db.query(
            """
            UPDATE processing_job
            SET state = 'PROCESSING',
                generation = generation + 1,
                attempts = attempts + 1,
                lease_until = clock_timestamp() + make_interval(secs => ?),
                next_attempt_at = NULL,
                updated_at = clock_timestamp()
            WHERE id = ?
            RETURNING generation, attempts
            """,
            (rs, i) -> new long[] { rs.getLong("generation"), rs.getInt("attempts") },
            props.leaseSeconds(),
            row.jobId()
        );
        if (updated.isEmpty()) {
            return null;
        }
        return withLease(row, updated.getFirst()[0], (int) updated.getFirst()[1]);
    }

    private ClaimedJob withLease(ClaimedJob row, long newGen, int newAttempts) {
        return new ClaimedJob(
            row.jobId(),
            row.resumeId(),
            row.profileId(),
            row.objectKey(),
            row.mediaType(),
            row.contentDigest(),
            row.sourceRevision(),
            row.processingVersion(),
            newGen,
            newAttempts,
            row.preApprovedForStage2()
        );
    }

    /**
     * Runs parsing, Stage 1 CV Quality Gate, and optional Stage 2 extraction strictly OUTSIDE SQL locks,
     * then commits the outcome under canonical TG-005 locks and generation/lease fencing.
     */
    public PublishStatus executeClaimedJob(ClaimedJob claimed) {
        Path filePath = objectStore.committedFilePath(claimed.objectKey());
        Stage1ScreeningEvaluator.Stage1Evaluation evaluation;
        if (claimed.preApprovedForStage2()) {
            // Preserve Admin's HUMAN_APPROVED_FOR_STAGE2 decision while still verifying binary readability.
            SafeDocumentParser.ParseResult parsed = parser.parseFile(filePath, claimed.mediaType());
            Stage1CvQualityGate.ScreeningDecision syntheticDecision;
            if (!parsed.success()) {
                syntheticDecision = qualityGate.evaluate(parsed, null);
            } else {
                syntheticDecision = new Stage1CvQualityGate.ScreeningDecision(
                    "VALID",
                    List.of("HUMAN_APPROVED_FOR_STAGE2"),
                    "Approved by human reviewer for Stage 2 processing.",
                    null,
                    "HIGH",
                    parserProps.ruleVersion(),
                    parsed.durationMs(),
                    false,
                    false,
                    true,
                    parsed.normalizedTextSha256(),
                    parsed.simhash64(),
                    null
                );
            }
            evaluation = new Stage1ScreeningEvaluator.Stage1Evaluation(parsed, null, syntheticDecision);
        } else {
            evaluation = evaluator.evaluateFile(
                claimed.profileId(),
                claimed.resumeId(),
                claimed.mediaType(),
                claimed.contentDigest(),
                filePath
            );
        }

        Stage2ExtractionHook.Stage2Result stage2Result =
            Stage2ExtractionHook.Stage2Result.stage1OnlyPassThrough();
        if (evaluation.decision().stage2Eligible() && evaluation.parseResult().success()) {
            Stage2ExtractionHook hook = stage2HookProvider.getIfAvailable();
            if (hook != null) {
                stage2Result = hook.execute(
                    new Stage2ExtractionHook.Stage2Input(
                        claimed.jobId(),
                        claimed.profileId(),
                        claimed.resumeId(),
                        claimed.sourceRevision(),
                        claimed.processingVersion(),
                        claimed.generation(),
                        claimed.attempts(),
                        evaluation.parseResult()
                    )
                );
            }
        }
        return publishOutcomeUnderLock(claimed, evaluation, stage2Result);
    }

    /**
     * Publishes evaluation & optional Stage 2 output strictly under canonical TG-005 lock order:
     * profile (FOR SHARE) -> resume (FOR SHARE) -> processing_job (FOR UPDATE) -> cv_screening_result (FOR UPDATE).
     * Aborts cleanly with zero writes if cancelled, revoked, source_revision changed, generation stale, or lease expired.
     */
    public PublishStatus publishOutcomeUnderLock(
        ClaimedJob claimed,
        Stage1ScreeningEvaluator.Stage1Evaluation evaluation,
        Stage2ExtractionHook.Stage2Result stage2Result
    ) {
        PlatformTransactionManager txManager = txManagerProvider.getIfAvailable();
        if (txManager == null) {
            return PublishStatus.FENCED_ABORTED;
        }
        TransactionTemplate tx = new TransactionTemplate(txManager);
        PublishStatus result = tx.execute(status -> {
            // 0. Per-profile publish advisory lock (distinct namespace, before any domain row lock) serializes
            // concurrent same-profile duplicate checks & publication across workers (HIGH-3).
            db.queryForObject(
                "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                Object.class,
                "tg-stage1-publish:" + claimed.profileId()
            );

            // 1. Lock profile FOR SHARE (serializes cleanly with DELETE /profile & DELETE /resume FOR UPDATE).
            var profileRows = db.queryForList(
                "SELECT id FROM profile WHERE id = ? AND revoked_at IS NULL FOR SHARE",
                UUID.class,
                claimed.profileId()
            );
            if (profileRows.isEmpty()) {
                return PublishStatus.FENCED_ABORTED;
            }

            // 2. Lock resume FOR SHARE and verify unrevoked + matching immutable source_revision.
            var resumeRows = db.query(
                """
                SELECT id, source_revision
                FROM resume
                WHERE id = ? AND profile_id = ? AND revoked_at IS NULL
                FOR SHARE
                """,
                (rs, i) -> rs.getLong("source_revision"),
                claimed.resumeId(),
                claimed.profileId()
            );
            if (resumeRows.isEmpty() || resumeRows.getFirst() != claimed.sourceRevision()) {
                return PublishStatus.FENCED_ABORTED;
            }

            // 3. Lock processing_job FOR UPDATE and verify PROCESSING, exact generation, and live DB-clock lease.
            var jobRows = db.query(
                """
                SELECT state, generation, attempts, (lease_until > clock_timestamp()) AS lease_live
                FROM processing_job
                WHERE id = ? AND resume_id = ?
                FOR UPDATE
                """,
                (rs, i) ->
                    new JobFenceState(
                        rs.getString("state"),
                        rs.getLong("generation"),
                        rs.getInt("attempts"),
                        rs.getBoolean("lease_live")
                    ),
                claimed.jobId(),
                claimed.resumeId()
            );
            if (jobRows.isEmpty()) {
                return PublishStatus.FENCED_ABORTED;
            }
            JobFenceState fence = jobRows.getFirst();
            if (
                !"PROCESSING".equals(fence.state()) ||
                fence.generation() != claimed.generation() ||
                !fence.leaseLive()
            ) {
                return PublishStatus.FENCED_ABORTED;
            }

            // 4. Lock cv_screening_result FOR UPDATE in TG-005 order.
            var screeningRows = db.query(
                """
                SELECT processing_job_id, review_decision
                FROM cv_screening_result
                WHERE processing_job_id = ? AND profile_id = ?
                FOR UPDATE
                """,
                (rs, i) -> rs.getString("review_decision"),
                claimed.jobId(),
                claimed.profileId()
            );
            if (screeningRows.isEmpty()) {
                return PublishStatus.FENCED_ABORTED;
            }
            String existingReviewDecision = screeningRows.getFirst();

            Stage1CvQualityGate.ScreeningDecision decision = evaluation.decision();
            boolean originallyStage2Eligible = decision.stage2Eligible();
            // Always verify same-profile duplicate parity under the serialized publish lock (HIGH-3):
            // (a) guards against mid-flight duplicate-target deletion or non-VALID latest version;
            // (b) prevents two concurrent workers for identical uploads from both committing VALID.
            if (!claimed.preApprovedForStage2() && evaluation.parseResult().success()) {
                boolean mustRefreshDuplicate = decision.duplicateOfResumeId() == null;
                if (decision.duplicateOfResumeId() != null) {
                    Integer liveValidTarget = db.queryForObject(
                        """
                        SELECT count(*)
                        FROM resume r
                        JOIN processing_job pj ON pj.resume_id = r.id
                        JOIN cv_screening_result s ON s.processing_job_id = pj.id AND s.profile_id = r.profile_id
                        WHERE r.id = ?
                          AND r.profile_id = ?
                          AND r.revoked_at IS NULL
                          AND s.screening_status = 'VALID'
                          AND NOT EXISTS (
                              SELECT 1 FROM processing_job pj2
                              WHERE pj2.resume_id = pj.resume_id
                                AND pj2.processing_version > pj.processing_version
                          )
                        """,
                        Integer.class,
                        decision.duplicateOfResumeId(),
                        claimed.profileId()
                    );
                    mustRefreshDuplicate = liveValidTarget == null || liveValidTarget == 0;
                }
                if (mustRefreshDuplicate) {
                    OwnerDuplicateDetector.DuplicateMatch refreshed = duplicateDetector.findOwnerDuplicate(
                        claimed.profileId(),
                        claimed.resumeId(),
                        claimed.contentDigest(),
                        evaluation.parseResult().normalizedTextSha256(),
                        evaluation.parseResult().simhash64()
                    );
                    decision = qualityGate.evaluate(evaluation.parseResult(), refreshed);
                }
                // If duplicate-target revocation flipped DUPLICATE -> VALID while an active Stage 2 hook exists,
                // never commit COMPLETED without executing Stage 2: re-enqueue immediately without consuming an attempt.
                if (
                    !originallyStage2Eligible &&
                    decision.stage2Eligible() &&
                    stage2HookProvider.getIfAvailable() != null
                ) {
                    db.update(
                        """
                        UPDATE processing_job
                        SET state = 'PENDING',
                            generation = generation + 1,
                            attempts = GREATEST(0, attempts - 1),
                            lease_until = NULL,
                            next_attempt_at = clock_timestamp(),
                            updated_at = clock_timestamp()
                        WHERE id = ?
                        """,
                        claimed.jobId()
                    );
                    return PublishStatus.RETRY_SCHEDULED;
                }
            }

            // Determine retryable transient failure (from Stage 1 parser/I/O OR Stage 2 hook).
            boolean stage1Retryable = decision.retryEligible();
            boolean stage2Failed = decision.stage2Eligible() && !stage2Result.success();
            boolean retryableFailure = stage1Retryable || (stage2Failed && stage2Result.retryEligible());

            if (retryableFailure) {
                String reasonCode = stage1Retryable
                    ? (decision.reasonCodes().isEmpty()
                            ? "TRANSIENT_PARSER_TIMEOUT"
                            : decision.reasonCodes().getFirst())
                    : "TRANSIENT_PARSER_TIMEOUT";
                if (fence.attempts() >= props.maxAttempts()) {
                    db.update(
                        """
                        UPDATE processing_job
                        SET state = 'FAILED', safe_reason = 'ATTEMPTS_EXHAUSTED',
                            generation = generation + 1,
                            lease_until = NULL, next_attempt_at = NULL, updated_at = clock_timestamp()
                        WHERE id = ?
                        """,
                        claimed.jobId()
                    );
                    updateScreeningExhausted(
                        claimed.jobId(),
                        claimed.profileId(),
                        reasonCode,
                        "Processing did not finish after maximum bounded retries; please upload a clean text-based PDF or DOCX resume."
                    );
                    return PublishStatus.PUBLISHED;
                }
                long backoffMs = computeBackoffMs(claimed.jobId(), fence.attempts());
                db.update(
                    """
                    UPDATE processing_job
                    SET state = 'PENDING',
                        generation = generation + 1,
                        lease_until = NULL,
                        next_attempt_at = clock_timestamp() + (? * INTERVAL '1 millisecond'),
                        updated_at = clock_timestamp()
                    WHERE id = ?
                    """,
                    backoffMs,
                    claimed.jobId()
                );
                if (!"APPROVE_FOR_STAGE2".equals(existingReviewDecision)) {
                    updateScreeningTransientRetry(
                        claimed.jobId(),
                        claimed.profileId(),
                        reasonCode,
                        decision.evidenceSummary()
                    );
                }
                return PublishStatus.RETRY_SCHEDULED;
            }

            // Stage 2 non-retryable failure (e.g., INVALID_EXTRACTION in TG-027).
            if (stage2Failed) {
                String safeReason = sanitizeSafeReason(
                    stage2Result.safeFailureReason(),
                    "INVALID_EXTRACTION"
                );
                db.update(
                    """
                    UPDATE processing_job
                    SET state = 'FAILED', safe_reason = ?,
                        lease_until = NULL, next_attempt_at = NULL, updated_at = clock_timestamp()
                    WHERE id = ?
                    """,
                    safeReason,
                    claimed.jobId()
                );
                if (!"APPROVE_FOR_STAGE2".equals(existingReviewDecision)) {
                    persistScreeningResult(claimed.jobId(), claimed.profileId(), decision);
                }
                return PublishStatus.PUBLISHED;
            }

            // Stage 1 VALID -> COMPLETED (and persist Stage 2 extraction payload if provided by TG-027).
            if (decision.stage2Eligible()) {
                if (!"APPROVE_FOR_STAGE2".equals(existingReviewDecision)) {
                    persistScreeningResult(claimed.jobId(), claimed.profileId(), decision);
                } else {
                    // Keep Admin's review_* & VALID flags intact; refresh duration/hashes if available.
                    db.update(
                        """
                        UPDATE cv_screening_result
                        SET processing_duration_ms = COALESCE(?, processing_duration_ms),
                            normalized_text_sha256 = COALESCE(?, normalized_text_sha256),
                            simhash64 = COALESCE(?, simhash64),
                            updated_at = clock_timestamp()
                        WHERE processing_job_id = ? AND profile_id = ?
                        """,
                        decision.processingDurationMs(),
                        decision.normalizedTextSha256(),
                        decision.simhash64(),
                        claimed.jobId(),
                        claimed.profileId()
                    );
                }
                if (stage2Result.extractionPayloadJson() != null) {
                    db.update(
                        """
                        INSERT INTO extraction(processing_job_id, source_revision, schema_version,
                                               prompt_version, model_version, taxonomy_version, payload_json)
                        VALUES (?, ?, ?, ?, ?, ?, ?::jsonb)
                        ON CONFLICT (processing_job_id) DO NOTHING
                        """,
                        claimed.jobId(),
                        claimed.sourceRevision(),
                        stage2Result.schemaVersion(),
                        stage2Result.promptVersion(),
                        stage2Result.modelVersion(),
                        stage2Result.taxonomyVersion(),
                        stage2Result.extractionPayloadJson()
                    );
                }
                db.update(
                    """
                    UPDATE processing_job
                    SET state = 'COMPLETED', safe_reason = NULL,
                        lease_until = NULL, next_attempt_at = NULL, updated_at = clock_timestamp()
                    WHERE id = ?
                    """,
                    claimed.jobId()
                );
                return PublishStatus.PUBLISHED;
            }

            // Exact same-owner duplicate -> COMPLETED without invoking Stage 2 AI (USD 0 saved).
            if ("DUPLICATE".equals(decision.screeningStatus())) {
                persistScreeningResult(claimed.jobId(), claimed.profileId(), decision);
                db.update(
                    """
                    UPDATE processing_job
                    SET state = 'COMPLETED', safe_reason = NULL,
                        lease_until = NULL, next_attempt_at = NULL, updated_at = clock_timestamp()
                    WHERE id = ?
                    """,
                    claimed.jobId()
                );
                return PublishStatus.PUBLISHED;
            }

            // Terminal Stage 1 non-eligible outcomes (INVALID_FILE, QUARANTINED, SUSPECTED_SPAM, NEEDS_REVIEW, PROCESSING_FAILED).
            persistScreeningResult(claimed.jobId(), claimed.profileId(), decision);
            String safeReason = mapTerminalSafeReason(evaluation.parseResult(), decision);
            db.update(
                """
                UPDATE processing_job
                SET state = 'FAILED', safe_reason = ?,
                    lease_until = NULL, next_attempt_at = NULL, updated_at = clock_timestamp()
                WHERE id = ?
                """,
                safeReason,
                claimed.jobId()
            );
            return PublishStatus.PUBLISHED;
        });
        return result == null ? PublishStatus.FENCED_ABORTED : result;
    }

    private void persistScreeningResult(
        UUID jobId,
        UUID profileId,
        Stage1CvQualityGate.ScreeningDecision decision
    ) {
        db.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                """
                UPDATE cv_screening_result
                SET screening_status = ?,
                    reason_codes = ?,
                    evidence_summary = ?,
                    quality_score = ?,
                    confidence_level = ?,
                    rule_version = ?,
                    processing_duration_ms = ?,
                    retry_eligible = ?,
                    human_review_required = ?,
                    stage2_eligible = ?,
                    normalized_text_sha256 = ?,
                    simhash64 = ?,
                    duplicate_of_resume_id = ?,
                    updated_at = clock_timestamp()
                WHERE processing_job_id = ? AND profile_id = ?
                """
            );
            ps.setString(1, decision.screeningStatus());
            Array codesArray = con.createArrayOf(
                "text",
                decision.reasonCodes() == null ? new String[0] : decision.reasonCodes().toArray(String[]::new)
            );
            ps.setArray(2, codesArray);
            ps.setString(3, truncateSummary(decision.evidenceSummary()));
            if (decision.qualityScore() == null) {
                ps.setNull(4, Types.SMALLINT);
            } else {
                ps.setShort(4, decision.qualityScore().shortValue());
            }
            ps.setString(5, decision.confidenceLevel());
            ps.setString(6, decision.ruleVersion());
            if (decision.processingDurationMs() == null) {
                ps.setNull(7, Types.INTEGER);
            } else {
                ps.setInt(7, decision.processingDurationMs());
            }
            ps.setBoolean(8, decision.retryEligible());
            ps.setBoolean(9, decision.humanReviewRequired());
            ps.setBoolean(10, decision.stage2Eligible());
            if (decision.normalizedTextSha256() == null) {
                ps.setNull(11, Types.CHAR);
            } else {
                ps.setString(11, decision.normalizedTextSha256());
            }
            if (decision.simhash64() == null) {
                ps.setNull(12, Types.BIGINT);
            } else {
                ps.setLong(12, decision.simhash64());
            }
            if (decision.duplicateOfResumeId() == null) {
                ps.setNull(13, Types.OTHER);
            } else {
                ps.setObject(13, decision.duplicateOfResumeId());
            }
            ps.setObject(14, jobId);
            ps.setObject(15, profileId);
            return ps;
        });
    }

    private void updateScreeningTransientRetry(
        UUID jobId,
        UUID profileId,
        String reasonCode,
        String summary
    ) {
        db.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                """
                UPDATE cv_screening_result
                SET screening_status = 'PROCESSING_FAILED',
                    reason_codes = ?,
                    evidence_summary = ?,
                    retry_eligible = TRUE,
                    human_review_required = FALSE,
                    stage2_eligible = FALSE,
                    updated_at = clock_timestamp()
                WHERE processing_job_id = ? AND profile_id = ?
                """
            );
            ps.setArray(1, con.createArrayOf("text", new String[] { reasonCode }));
            ps.setString(2, truncateSummary(summary));
            ps.setObject(3, jobId);
            ps.setObject(4, profileId);
            return ps;
        });
    }

    private void updateScreeningExhausted(UUID jobId, UUID profileId, String reasonCode, String summary) {
        db.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                """
                UPDATE cv_screening_result
                SET screening_status = 'PROCESSING_FAILED',
                    reason_codes = ?,
                    evidence_summary = ?,
                    retry_eligible = FALSE,
                    human_review_required = FALSE,
                    stage2_eligible = FALSE,
                    updated_at = clock_timestamp()
                WHERE processing_job_id = ? AND profile_id = ?
                """
            );
            ps.setArray(1, con.createArrayOf("text", new String[] { reasonCode }));
            ps.setString(2, truncateSummary(summary));
            ps.setObject(3, jobId);
            ps.setObject(4, profileId);
            return ps;
        });
    }

    private static String mapTerminalSafeReason(
        SafeDocumentParser.ParseResult parseResult,
        Stage1CvQualityGate.ScreeningDecision decision
    ) {
        if (!parseResult.success() && parseResult.safeReason() != null) {
            return sanitizeSafeReason(parseResult.safeReason(), "INVALID_EXTRACTION");
        }
        String status = decision.screeningStatus();
        if ("QUARANTINED".equals(status) || "SUSPECTED_SPAM".equals(status)) {
            return "UNSAFE_CONTENT";
        }
        if (decision.reasonCodes() != null && decision.reasonCodes().contains("PROMPT_INJECTION_SIGNAL")) {
            return "UNSAFE_CONTENT";
        }
        if ("PROCESSING_FAILED".equals(status)) {
            return "ATTEMPTS_EXHAUSTED";
        }
        return "INVALID_EXTRACTION";
    }

    private static String sanitizeSafeReason(String candidate, String fallback) {
        if (candidate != null && VALID_SAFE_REASONS.contains(candidate)) {
            return candidate;
        }
        return fallback;
    }

    private static String truncateSummary(String summary) {
        if (summary == null) {
            return "";
        }
        return summary.length() <= 500 ? summary : summary.substring(0, 500);
    }

    private static int compareUuidUnsigned(UUID a, UUID b) {
        int msb = Long.compareUnsigned(a.getMostSignificantBits(), b.getMostSignificantBits());
        return msb != 0
            ? msb
            : Long.compareUnsigned(a.getLeastSignificantBits(), b.getLeastSignificantBits());
    }

    private record JobProfileRef(UUID jobId, UUID profileId) {}

    private record ExpiredJobRow(
        UUID jobId,
        int attempts,
        UUID profileId,
        boolean revoked,
        String reviewDecision
    ) {}

    private record JobFenceState(String state, long generation, int attempts, boolean leaseLive) {}
}
