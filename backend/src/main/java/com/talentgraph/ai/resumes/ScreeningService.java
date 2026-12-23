package com.talentgraph.ai.resumes;

import static com.talentgraph.ai.shared.api.ApiErrorCode.*;

import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.resumes.ResumeModels.ScreeningView;
import com.talentgraph.ai.resumes.messaging.ResumeProcessingJobCreatedEvent;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.api.PageResponse;
import com.talentgraph.ai.shared.ports.AuditEventRecorder;
import com.talentgraph.ai.shared.ports.ProfileScreeningSummaryPort;
import com.talentgraph.ai.shared.ports.ScreeningAdminPort;
import java.sql.Array;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owns Stage 1 CV screening self-inspection (Candidate), admin telemetry & human review queue
 * (via ScreeningAdminPort), and aggregate per-profile screening classification (via ProfileScreeningSummaryPort).
 * Strictly obeys A2 (zero raw CV downloads/paths), ADR-014 (no application.stage mutation), and ADR-016
 * (strict same-profile duplicate visibility only).
 */
@Service
public class ScreeningService implements ScreeningAdminPort, ProfileScreeningSummaryPort {

    private static final List<String> ORDERED_STATUSES = List.of(
        "PENDING_SCREENING",
        "VALID",
        "INVALID_FILE",
        "QUARANTINED",
        "DUPLICATE",
        "SUSPECTED_SPAM",
        "NEEDS_REVIEW",
        "PROCESSING_FAILED"
    );

    private static final Set<String> APPROVABLE_STATUSES = Set.of("NEEDS_REVIEW", "SUSPECTED_SPAM");
    private static final Set<String> NON_ELIGIBLE_CONFIRMABLE_STATUSES = Set.of(
        "NEEDS_REVIEW",
        "SUSPECTED_SPAM",
        "QUARANTINED",
        "INVALID_FILE",
        "PROCESSING_FAILED"
    );

    private static final String LATEST_JOB_FILTER = """
        AND NOT EXISTS (
            SELECT 1
            FROM processing_job pj_newer
            WHERE pj_newer.resume_id = pj.resume_id
              AND pj_newer.processing_version > pj.processing_version
        )
        """;

    private final ApplicationEventPublisher events;
    private final JdbcTemplate db;
    private final KeysetCursor cursors;
    private final AuditEventRecorder auditRecorder;

    public ScreeningService(
        @Lazy JdbcTemplate db,
        KeysetCursor cursors,
        AuditEventRecorder auditRecorder,
        ApplicationEventPublisher events
    ) {
        this.events = events;
        this.db = db;
        this.cursors = cursors;
        this.auditRecorder = auditRecorder;
    }

    /**
     * Candidate self-inspection: GET /api/v1/resumes/{resumeId}/screening.
     * Exposes duplicateOfResumeId ONLY when the duplicate target belongs to the same profile and is non-revoked.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ScreeningView getCandidateScreening(AuthenticatedPrincipal principal, UUID resumeId) {
        var profileRows = db.queryForList(
            """
            SELECT id FROM profile
            WHERE account_id = ? AND revoked_at IS NULL
            """,
            UUID.class,
            principal.accountId()
        );
        if (profileRows.isEmpty()) {
            throw new ApiException(INVALID_STATE, null);
        }
        UUID profileId = profileRows.getFirst();

        var rows = db.query(
            """
            SELECT r.id AS resume_id,
                   pj.id AS processing_job_id,
                   s.screening_status,
                   s.reason_codes,
                   s.evidence_summary,
                   s.quality_score,
                   s.confidence_level,
                   s.rule_version,
                   s.processing_duration_ms,
                   s.retry_eligible,
                   s.human_review_required,
                   s.stage2_eligible,
                   dup.id AS live_duplicate_of_resume_id,
                   s.reviewed_at,
                   s.updated_at
            FROM resume r
            JOIN LATERAL (
                SELECT id FROM processing_job
                WHERE resume_id = r.id
                ORDER BY processing_version DESC
                LIMIT 1
            ) pj ON TRUE
            JOIN cv_screening_result s
              ON s.processing_job_id = pj.id AND s.profile_id = r.profile_id
            LEFT JOIN resume dup
              ON dup.id = s.duplicate_of_resume_id
             AND dup.profile_id = r.profile_id
             AND dup.revoked_at IS NULL
            WHERE r.id = ? AND r.profile_id = ? AND r.revoked_at IS NULL
            """,
            (rs, i) ->
                new ScreeningView(
                    rs.getObject("resume_id", UUID.class),
                    rs.getObject("processing_job_id", UUID.class),
                    rs.getString("screening_status"),
                    readTextArray(rs, "reason_codes"),
                    rs.getString("evidence_summary"),
                    readNullableInteger(rs, "quality_score"),
                    rs.getString("confidence_level"),
                    rs.getString("rule_version"),
                    readNullableInteger(rs, "processing_duration_ms"),
                    rs.getBoolean("retry_eligible"),
                    rs.getBoolean("human_review_required"),
                    rs.getBoolean("stage2_eligible"),
                    rs.getObject("live_duplicate_of_resume_id", UUID.class),
                    readNullableInstant(rs, "reviewed_at"),
                    rs.getObject("updated_at", OffsetDateTime.class).toInstant()
                ),
            resumeId,
            profileId
        );

        if (rows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        return rows.getFirst();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ScreeningSummary getScreeningSummary() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String status : ORDERED_STATUSES) {
            counts.put(status, 0);
        }
        db.query("""
            SELECT s.screening_status, COUNT(*)::int AS cnt
            FROM cv_screening_result s
            JOIN processing_job pj ON pj.id = s.processing_job_id
            JOIN resume r ON r.id = s.resume_id AND r.profile_id = s.profile_id
            JOIN profile p ON p.id = r.profile_id
            WHERE r.revoked_at IS NULL
              AND p.revoked_at IS NULL
            """ +
            LATEST_JOB_FILTER +
            """
            GROUP BY s.screening_status
            """, rs -> {
            String st = rs.getString("screening_status");
            if (counts.containsKey(st)) {
                counts.put(st, rs.getInt("cnt"));
            }
        });

        var agg = db.query("""
                SELECT
                    COUNT(*) FILTER (WHERE s.human_review_required = TRUE AND s.review_decision IS NULL)::int AS pending_review,
                    COUNT(*) FILTER (WHERE s.screening_status IN (
                        'INVALID_FILE', 'QUARANTINED', 'DUPLICATE', 'SUSPECTED_SPAM', 'NEEDS_REVIEW', 'PROCESSING_FAILED'
                    ))::int AS blocked_or_reused,
                    COUNT(*) FILTER (WHERE s.stage2_eligible = TRUE)::int AS stage2_eligible,
                    ROUND(PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY s.processing_duration_ms))::int AS median_ms
                FROM cv_screening_result s
                JOIN processing_job pj ON pj.id = s.processing_job_id
                JOIN resume r ON r.id = s.resume_id AND r.profile_id = s.profile_id
                JOIN profile p ON p.id = r.profile_id
                WHERE r.revoked_at IS NULL
                  AND p.revoked_at IS NULL
                """ +
                LATEST_JOB_FILTER, (rs, i) -> new SummaryAgg(rs.getInt("pending_review"), rs.getInt("blocked_or_reused"), rs.getInt("stage2_eligible"), readNullableInteger(rs, "median_ms"))).getFirst();

        return new ScreeningSummary(
            Collections.unmodifiableMap(counts),
            agg.pendingReview(),
            agg.blockedOrReused(),
            agg.stage2Eligible(),
            agg.medianMs()
        );
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<ScreeningReviewItem> listReviewQueue(
        UUID adminAccountId,
        String statusFilter,
        String cursor,
        Integer rawLimit
    ) {
        int limit = PageResponse.parseLimit(rawLimit);
        if (statusFilter != null && !SCREENING_STATUSES.contains(statusFilter)) {
            throw ApiException.invalidField("status");
        }
        String scope = "ADMIN:" + adminAccountId;
        String route = "/api/v1/admin/screening/review-queue";
        String filtersHash = KeysetCursor.sha256Hex(statusFilter == null ? "" : statusFilter);
        String sort = "updatedAt:desc,jobId:asc";

        Instant afterUpdated = null;
        UUID afterJobId = null;
        if (cursor != null) {
            String decoded = cursors.decode(cursor, scope, route, filtersHash, sort, "v1");
            String[] parts = decoded.split("\\|", 2);
            if (parts.length != 2) {
                throw new ApiException(INVALID_CURSOR, null);
            }
            try {
                afterUpdated = Instant.parse(parts[0]);
                afterJobId = UUID.fromString(parts[1]);
            } catch (RuntimeException invalid) {
                throw new ApiException(INVALID_CURSOR, null);
            }
        }

        StringBuilder sql = new StringBuilder(
            """
            SELECT s.resume_id,
                   s.processing_job_id,
                   s.profile_id,
                   s.screening_status,
                   s.reason_codes,
                   s.evidence_summary,
                   s.quality_score,
                   s.confidence_level,
                   s.rule_version,
                   s.human_review_required,
                   s.stage2_eligible,
                   s.review_decision,
                   s.review_reason_code,
                   s.reviewed_at,
                   s.updated_at
            FROM cv_screening_result s
            JOIN processing_job pj ON pj.id = s.processing_job_id
            JOIN resume r ON r.id = s.resume_id AND r.profile_id = s.profile_id
            JOIN profile p ON p.id = r.profile_id
            WHERE r.revoked_at IS NULL
              AND p.revoked_at IS NULL
              AND s.human_review_required = TRUE
              AND s.review_decision IS NULL
            """
        )
            .append(LATEST_JOB_FILTER);

        List<Object> params = new ArrayList<>();
        if (statusFilter != null) {
            sql.append(" AND s.screening_status = ?");
            params.add(statusFilter);
        }
        if (afterUpdated != null) {
            OffsetDateTime ts = OffsetDateTime.ofInstant(afterUpdated, ZoneOffset.UTC);
            sql.append(" AND (s.updated_at < ? OR (s.updated_at = ? AND s.processing_job_id > ?))");
            params.add(ts);
            params.add(ts);
            params.add(afterJobId);
        }
        sql.append(" ORDER BY s.updated_at DESC, s.processing_job_id ASC LIMIT ?");
        params.add(limit + 1);

        var rows = db.query(sql.toString(), this::mapReviewItem, params.toArray());
        boolean hasMore = rows.size() > limit;
        List<ScreeningReviewItem> items = hasMore ? rows.subList(0, limit) : rows;
        String nextCursor = hasMore
            ? cursors.encode(
                scope,
                route,
                filtersHash,
                sort,
                "v1",
                items.getLast().updatedAt().toString() + "|" + items.getLast().processingJobId()
            )
            : null;
        return new PageResponse<>(items, new PageResponse.PageMeta(limit, hasMore, nextCursor));
    }

    /**
     * Executes inside AdministrationService's transaction AFTER account & session locks are held.
     * Acquires profile (FOR SHARE) -> resume (FOR NO KEY UPDATE) -> processing_job (FOR UPDATE) -> cv_screening_result (FOR UPDATE)
     * in strict TG-005 order, applies human review decision, and records an atomic audit_event.
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public ScreeningReviewItem decideScreeningUnderLock(
        UUID adminAccountId,
        UUID resumeId,
        UUID expectedProcessingJobId,
        String decision,
        String reasonCode,
        UUID correlationId
    ) {
        if (!SCREENING_DECISIONS.contains(decision)) {
            throw ApiException.invalidField("decision");
        }
        if ("APPROVE_FOR_STAGE2".equals(decision) && !APPROVE_REASON_CODES.contains(reasonCode)) {
            throw ApiException.invalidField("reasonCode");
        }
        if ("CONFIRM_NON_ELIGIBLE".equals(decision) && !NON_ELIGIBLE_CONFIRMABLE_REASON(reasonCode)) {
            throw ApiException.invalidField("reasonCode");
        }

        // Pre-read profile_id so we lock profile -> resume -> processing_job -> cv_screening_result in TG-005 order.
        var profileIds = db.queryForList("SELECT profile_id FROM resume WHERE id = ?", UUID.class, resumeId);
        if (profileIds.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        UUID profileId = profileIds.getFirst();

        var liveProfile = db.queryForList(
            "SELECT id FROM profile WHERE id = ? AND revoked_at IS NULL FOR SHARE",
            UUID.class,
            profileId
        );
        if (liveProfile.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }

        var liveResume = db.queryForList(
            "SELECT id FROM resume WHERE id = ? AND profile_id = ? AND revoked_at IS NULL FOR NO KEY UPDATE",
            UUID.class,
            resumeId,
            profileId
        );
        if (liveResume.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }

        var latestJobs = db.query(
            """
            SELECT id, processing_version, state
            FROM processing_job
            WHERE resume_id = ?
            ORDER BY processing_version DESC
            LIMIT 1
            FOR UPDATE
            """,
            (rs, i) ->
                new LatestJobRow(
                    rs.getObject("id", UUID.class),
                    rs.getInt("processing_version"),
                    rs.getString("state")
                ),
            resumeId
        );
        if (latestJobs.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        LatestJobRow latestJob = latestJobs.getFirst();
        if (!latestJob.jobId().equals(expectedProcessingJobId)) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        if (
            "PENDING".equals(latestJob.state()) ||
            "PROCESSING".equals(latestJob.state()) ||
            "CANCELLED".equals(latestJob.state())
        ) {
            throw new ApiException(INVALID_STATE, null);
        }

        var screeningRows = db.query(
            """
            SELECT screening_status, reason_codes, quality_score, confidence_level,
                   rule_version, normalized_text_sha256, simhash64, duplicate_of_resume_id,
                   review_decision
            FROM cv_screening_result
            WHERE processing_job_id = ? AND profile_id = ?
            FOR UPDATE
            """,
            (rs, i) ->
                new LockedScreeningRow(
                    rs.getString("screening_status"),
                    readTextArray(rs, "reason_codes"),
                    readNullableInteger(rs, "quality_score"),
                    rs.getString("confidence_level"),
                    rs.getString("rule_version"),
                    rs.getString("normalized_text_sha256"),
                    readNullableLong(rs, "simhash64"),
                    rs.getObject("duplicate_of_resume_id", UUID.class),
                    rs.getString("review_decision")
                ),
            latestJob.jobId(),
            profileId
        );
        if (screeningRows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        LockedScreeningRow current = screeningRows.getFirst();
        if (current.reviewDecision() != null) {
            throw new ApiException(INVALID_STATE, null);
        }

        Instant reviewedAt = db.queryForObject("SELECT clock_timestamp()", OffsetDateTime.class).toInstant();
        OffsetDateTime reviewedTs = OffsetDateTime.ofInstant(reviewedAt, ZoneOffset.UTC);

        if ("APPROVE_FOR_STAGE2".equals(decision)) {
            // Security invariant: never allow active-content QUARANTINED or unparsed/corrupt/scan-only
            // INVALID_FILE / PROCESSING_FAILED resumes to bypass into Stage 2!
            if (
                !APPROVABLE_STATUSES.contains(current.screeningStatus()) ||
                current.normalizedTextSha256() == null
            ) {
                throw new ApiException(INVALID_STATE, null);
            }

            List<String> updatedReasons = appendReasonCode(
                current.reasonCodes(),
                "HUMAN_APPROVED_FOR_STAGE2"
            );
            String summary =
                "Approved by human reviewer for Stage 2 processing; bounded processing job re-enqueued.";

            updateReviewedRow(
                latestJob.jobId(),
                profileId,
                "VALID",
                updatedReasons,
                summary,
                false,
                true,
                "APPROVE_FOR_STAGE2",
                reasonCode,
                adminAccountId,
                reviewedTs
            );

            UUID nextJobId = UUID.randomUUID();
            int nextVersion = latestJob.processingVersion() + 1;
            db.update(
                """
                INSERT INTO processing_job(id, resume_id, processing_version, state, generation,
                                           attempts, lease_until, next_attempt_at, safe_reason,
                                           created_at, updated_at)
                VALUES (?, ?, ?, 'PENDING', 0, 0, NULL, ?, NULL, ?, ?)
                """,
                nextJobId,
                resumeId,
                nextVersion,
                reviewedTs,
                reviewedTs,
                reviewedTs
            );

            UUID safeDupRef = resolveLiveSameProfileDuplicate(profileId, current.duplicateOfResumeId());
            insertApprovedNextScreeningRow(
                nextJobId,
                profileId,
                resumeId,
                updatedReasons,
                summary,
                current,
                safeDupRef,
                adminAccountId,
                reasonCode,
                reviewedTs
            );

            auditRecorder.recordEvent(
                "SCREENING_REVIEW_DECISION",
                reasonCode,
                correlationId,
                adminAccountId,
                "RESUME",
                resumeId
            );

            events.publishEvent(
                new ResumeProcessingJobCreatedEvent(nextJobId, nextVersion, correlationId.toString())
            );
            return new ScreeningReviewItem(
                resumeId,
                nextJobId,
                auditRecorder.opaqueToken("profile", profileId),
                "VALID",
                updatedReasons,
                summary,
                current.qualityScore(),
                current.confidenceLevel(),
                current.ruleVersion(),
                false,
                true,
                "APPROVE_FOR_STAGE2",
                reasonCode,
                reviewedAt,
                reviewedAt
            );
        }

        // CONFIRM_NON_ELIGIBLE: retains non-eligible status and prompts candidate resubmission (never mutates application.stage).
        if (!NON_ELIGIBLE_CONFIRMABLE_STATUSES.contains(current.screeningStatus())) {
            throw new ApiException(INVALID_STATE, null);
        }
        List<String> updatedReasons = appendReasonCode(current.reasonCodes(), "HUMAN_CONFIRMED_NON_ELIGIBLE");
        String summary =
            "Human reviewer confirmed document is not eligible for Stage 2 extraction. Please upload a revised clean text-based PDF or DOCX resume.";

        updateReviewedRow(
            latestJob.jobId(),
            profileId,
            current.screeningStatus(),
            updatedReasons,
            summary,
            false,
            false,
            "CONFIRM_NON_ELIGIBLE",
            reasonCode,
            adminAccountId,
            reviewedTs
        );

        auditRecorder.recordEvent(
            "SCREENING_REVIEW_DECISION",
            reasonCode,
            correlationId,
            adminAccountId,
            "RESUME",
            resumeId
        );

        return new ScreeningReviewItem(
            resumeId,
            latestJob.jobId(),
            auditRecorder.opaqueToken("profile", profileId),
            current.screeningStatus(),
            updatedReasons,
            summary,
            current.qualityScore(),
            current.confidenceLevel(),
            current.ruleVersion(),
            false,
            false,
            "CONFIRM_NON_ELIGIBLE",
            reasonCode,
            reviewedAt,
            reviewedAt
        );
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, ApplicantScreeningBucket> classifyLatestByProfileIds(Set<UUID> profileIds) {
        if (profileIds == null || profileIds.isEmpty()) {
            return Map.of();
        }
        UUID[] idArray = profileIds.toArray(UUID[]::new);
        Map<UUID, ApplicantScreeningBucket> result = new HashMap<>();
        for (UUID pid : profileIds) {
            result.put(pid, ApplicantScreeningBucket.NON_ELIGIBLE);
        }
        db.query(
            con -> {
                PreparedStatement ps = con.prepareStatement(
                    """
                        SELECT s.profile_id,
                               BOOL_OR(s.screening_status = 'VALID' AND s.stage2_eligible = TRUE) AS has_valid,
                               BOOL_OR(
                                   s.screening_status = 'PENDING_SCREENING'
                                   OR (s.screening_status IN ('NEEDS_REVIEW', 'SUSPECTED_SPAM')
                                       AND s.human_review_required = TRUE
                                       AND s.review_decision IS NULL)
                                   OR (s.screening_status = 'PROCESSING_FAILED' AND s.retry_eligible = TRUE)
                               ) AS has_pending
                        FROM cv_screening_result s
                        JOIN processing_job pj ON pj.id = s.processing_job_id
                        JOIN resume r ON r.id = s.resume_id AND r.profile_id = s.profile_id
                        JOIN profile p ON p.id = r.profile_id
                        WHERE s.profile_id = ANY(?)
                          AND r.revoked_at IS NULL
                          AND p.revoked_at IS NULL
                        """ +
                        LATEST_JOB_FILTER +
                        """
                        GROUP BY s.profile_id
                        """
                );
                ps.setArray(1, con.createArrayOf("uuid", idArray));
                return ps;
            },
            rs -> {
                UUID pid = rs.getObject("profile_id", UUID.class);
                if (rs.getBoolean("has_valid")) {
                    result.put(pid, ApplicantScreeningBucket.VALID_ELIGIBLE);
                } else if (rs.getBoolean("has_pending")) {
                    result.put(pid, ApplicantScreeningBucket.PENDING_OR_REVIEW);
                } else {
                    result.put(pid, ApplicantScreeningBucket.NON_ELIGIBLE);
                }
            }
        );
        return result;
    }

    private UUID resolveLiveSameProfileDuplicate(UUID profileId, UUID candidateDupId) {
        if (candidateDupId == null) {
            return null;
        }
        Integer live = db.queryForObject(
            "SELECT count(*) FROM resume WHERE id = ? AND profile_id = ? AND revoked_at IS NULL",
            Integer.class,
            candidateDupId,
            profileId
        );
        return (live != null && live > 0) ? candidateDupId : null;
    }

    private void updateReviewedRow(
        UUID jobId,
        UUID profileId,
        String screeningStatus,
        List<String> reasonCodes,
        String evidenceSummary,
        boolean humanReviewRequired,
        boolean stage2Eligible,
        String reviewDecision,
        String reviewReasonCode,
        UUID adminAccountId,
        OffsetDateTime reviewedTs
    ) {
        db.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                """
                UPDATE cv_screening_result
                SET screening_status = ?,
                    reason_codes = ?,
                    evidence_summary = ?,
                    human_review_required = ?,
                    stage2_eligible = ?,
                    review_decision = ?,
                    review_reason_code = ?,
                    reviewed_by_account_id = ?,
                    reviewed_at = ?,
                    updated_at = ?
                WHERE processing_job_id = ? AND profile_id = ?
                """
            );
            ps.setString(1, screeningStatus);
            ps.setArray(2, con.createArrayOf("text", reasonCodes.toArray(String[]::new)));
            ps.setString(3, evidenceSummary);
            ps.setBoolean(4, humanReviewRequired);
            ps.setBoolean(5, stage2Eligible);
            ps.setString(6, reviewDecision);
            ps.setString(7, reviewReasonCode);
            ps.setObject(8, adminAccountId);
            ps.setObject(9, reviewedTs);
            ps.setObject(10, reviewedTs);
            ps.setObject(11, jobId);
            ps.setObject(12, profileId);
            return ps;
        });
    }

    private void insertApprovedNextScreeningRow(
        UUID nextJobId,
        UUID profileId,
        UUID resumeId,
        List<String> reasonCodes,
        String summary,
        LockedScreeningRow current,
        UUID safeDupRef,
        UUID adminAccountId,
        String reasonCode,
        OffsetDateTime reviewedTs
    ) {
        db.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                """
                INSERT INTO cv_screening_result(
                    processing_job_id, profile_id, resume_id,
                    screening_status, reason_codes, evidence_summary,
                    quality_score, confidence_level, rule_version,
                    retry_eligible, human_review_required, stage2_eligible,
                    normalized_text_sha256, simhash64, duplicate_of_resume_id,
                    reviewed_by_account_id, review_decision, review_reason_code, reviewed_at,
                    created_at, updated_at)
                VALUES (?, ?, ?, 'VALID', ?, ?, ?, ?, ?, FALSE, FALSE, TRUE,
                        ?, ?, ?, ?, 'APPROVE_FOR_STAGE2', ?, ?, ?, ?)
                """
            );
            ps.setObject(1, nextJobId);
            ps.setObject(2, profileId);
            ps.setObject(3, resumeId);
            ps.setArray(4, con.createArrayOf("text", reasonCodes.toArray(String[]::new)));
            ps.setString(5, summary);
            if (current.qualityScore() == null) {
                ps.setNull(6, Types.SMALLINT);
            } else {
                ps.setShort(6, current.qualityScore().shortValue());
            }
            ps.setString(7, current.confidenceLevel());
            ps.setString(8, current.ruleVersion());
            if (current.normalizedTextSha256() == null) {
                ps.setNull(9, Types.CHAR);
            } else {
                ps.setString(9, current.normalizedTextSha256());
            }
            if (current.simhash64() == null) {
                ps.setNull(10, Types.BIGINT);
            } else {
                ps.setLong(10, current.simhash64());
            }
            if (safeDupRef == null) {
                ps.setNull(11, Types.OTHER);
            } else {
                ps.setObject(11, safeDupRef);
            }
            ps.setObject(12, adminAccountId);
            ps.setString(13, reasonCode);
            ps.setObject(14, reviewedTs);
            ps.setObject(15, reviewedTs);
            ps.setObject(16, reviewedTs);
            return ps;
        });
    }

    private ScreeningReviewItem mapReviewItem(ResultSet rs, int index) throws SQLException {
        UUID profileId = rs.getObject("profile_id", UUID.class);
        return new ScreeningReviewItem(
            rs.getObject("resume_id", UUID.class),
            rs.getObject("processing_job_id", UUID.class),
            auditRecorder.opaqueToken("profile", profileId),
            rs.getString("screening_status"),
            readTextArray(rs, "reason_codes"),
            rs.getString("evidence_summary"),
            readNullableInteger(rs, "quality_score"),
            rs.getString("confidence_level"),
            rs.getString("rule_version"),
            rs.getBoolean("human_review_required"),
            rs.getBoolean("stage2_eligible"),
            rs.getString("review_decision"),
            rs.getString("review_reason_code"),
            readNullableInstant(rs, "reviewed_at"),
            rs.getObject("updated_at", OffsetDateTime.class).toInstant()
        );
    }

    private static boolean NON_ELIGIBLE_CONFIRMABLE_REASON(String reasonCode) {
        return NON_ELIGIBLE_REASON_CODES.contains(reasonCode);
    }

    private static List<String> appendReasonCode(List<String> existing, String added) {
        LinkedHashSet<String> set = new LinkedHashSet<>(existing);
        set.remove(added);
        List<String> list = new ArrayList<>(set);
        if (list.size() >= 16) {
            list = new ArrayList<>(list.subList(0, 15));
        }
        list.add(added);
        return List.copyOf(list);
    }

    private static List<String> readTextArray(ResultSet rs, String col) throws SQLException {
        Array arr = rs.getArray(col);
        if (arr == null) {
            return List.of();
        }
        Object raw = arr.getArray();
        if (raw instanceof String[] strings) {
            return List.of(strings);
        }
        return List.of();
    }

    private static Integer readNullableInteger(ResultSet rs, String col) throws SQLException {
        int val = rs.getInt(col);
        return rs.wasNull() ? null : val;
    }

    private static Long readNullableLong(ResultSet rs, String col) throws SQLException {
        long val = rs.getLong(col);
        return rs.wasNull() ? null : val;
    }

    private static Instant readNullableInstant(ResultSet rs, String col) throws SQLException {
        OffsetDateTime odt = rs.getObject(col, OffsetDateTime.class);
        return odt == null ? null : odt.toInstant();
    }

    private record SummaryAgg(int pendingReview, int blockedOrReused, int stage2Eligible, Integer medianMs) {}

    private record LatestJobRow(UUID jobId, int processingVersion, String state) {}

    private record LockedScreeningRow(
        String screeningStatus,
        List<String> reasonCodes,
        Integer qualityScore,
        String confidenceLevel,
        String ruleVersion,
        String normalizedTextSha256,
        Long simhash64,
        UUID duplicateOfResumeId,
        String reviewDecision
    ) {}
}
