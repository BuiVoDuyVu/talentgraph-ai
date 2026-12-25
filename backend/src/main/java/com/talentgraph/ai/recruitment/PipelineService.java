package com.talentgraph.ai.recruitment;

import static com.talentgraph.ai.shared.api.ApiErrorCode.*;

import com.talentgraph.ai.discovery.ProfileProjectionPort;
import com.talentgraph.ai.identity.AccountModerationPort;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.recruitment.ApplicationModels.*;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.api.PageResponse;
import com.talentgraph.ai.shared.ports.AuditEventRecorder;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader.ProfileProjection;
import com.talentgraph.ai.shared.ports.ProfileScreeningSummaryPort;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PipelineService {

    public record StageOutcome(boolean created, StageEventView event) {}

    private record AppDiscoveryRow(UUID jobId, UUID profileId) {}

    private record AppLockRow(
        UUID id,
        UUID profileId,
        UUID jobId,
        String stage,
        long revision,
        boolean subjectRevoked
    ) {}

    private record AppReadRow(
        UUID id,
        UUID jobId,
        String stage,
        long revision,
        Instant submittedAt,
        boolean subjectRevoked
    ) {}

    private record ExistingCommandEventRow(
        long revision,
        Long priorRevision,
        String priorStage,
        String targetStage,
        String actorKind,
        Instant occurredAt
    ) {}

    private record ShortlistSummaryRow(
        UUID profileId,
        String headline,
        String location,
        String experienceBand
    ) {}

    private final JdbcTemplate db;
    private final AccountModerationPort identityPort;
    private final CompanyScopeQuery companyScope;
    private final AuditEventRecorder auditTrail;
    private final ProfileProjectionReader projections;
    private final ProfileScreeningSummaryPort screeningSummary;
    private final KeysetCursor cursors;

    public PipelineService(
        @Lazy JdbcTemplate db,
        AccountModerationPort identityPort,
        CompanyScopeQuery companyScope,
        AuditEventRecorder auditTrail,
        ProfileProjectionReader projections,
        ProfileScreeningSummaryPort screeningSummary,
        KeysetCursor cursors
    ) {
        this.db = db;
        this.identityPort = identityPort;
        this.companyScope = companyScope;
        this.auditTrail = auditTrail;
        this.projections = projections;
        this.screeningSummary = screeningSummary;
        this.cursors = cursors;
    }

    public static boolean isLegalTransition(String fromStage, String toStage) {
        if (fromStage == null || toStage == null) {
            return false;
        }
        return switch (fromStage) {
            case "SUBMITTED" -> "IN_REVIEW".equals(toStage) || "REJECTED".equals(toStage);
            case "IN_REVIEW" -> "OFFERED".equals(toStage) || "REJECTED".equals(toStage);
            default -> false;
        };
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<ApplicationView> listCompanyApplications(
        AuthenticatedPrincipal recruiter,
        UUID companyId,
        UUID jobIdFilter,
        String stageFilter,
        String cursor,
        Integer rawLimit
    ) {
        companyScope.requireActiveCompanyMember(companyId, recruiter.accountId());
        int limit = PageResponse.parseLimit(rawLimit);
        String scope = "COMPANY:" + recruiter.accountId() + ":" + companyId;
        String route = "/api/v1/companies/" + companyId + "/applications";
        String filtersHash = KeysetCursor.sha256Hex(
            (jobIdFilter == null ? "" : jobIdFilter.toString()) +
                "\n" +
                (stageFilter == null ? "all" : stageFilter)
        );
        String sort = "submittedAt:desc,id:desc";
        String afterKey = cursors.decode(cursor, scope, route, filtersHash, sort, "v1");

        Instant afterSubmitted = null;
        UUID afterId = null;
        if (afterKey != null) {
            String[] parts = afterKey.split("\\|", -1);
            if (parts.length != 2) {
                throw new ApiException(INVALID_CURSOR, null);
            }
            try {
                afterSubmitted = Instant.parse(parts[0]);
                afterId = UUID.fromString(parts[1]);
            } catch (RuntimeException invalid) {
                throw new ApiException(INVALID_CURSOR, null);
            }
        }

        StringBuilder sql = new StringBuilder(
            """
            SELECT a.id, a.job_id, a.stage, a.revision, a.submitted_at,
                   (a.subject_revoked OR a.profile_id IS NULL OR p.revoked_at IS NOT NULL) AS effective_revoked
            FROM application a
            JOIN job j ON j.id = a.job_id
            LEFT JOIN profile p ON p.id = a.profile_id
            WHERE j.company_id = ?
            """
        );
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        if (jobIdFilter != null) {
            sql.append(" AND a.job_id = ?");
            params.add(jobIdFilter);
        }
        if (stageFilter != null) {
            sql.append(" AND a.stage = ?");
            params.add(stageFilter);
        }
        if (afterSubmitted != null) {
            sql.append(" AND (a.submitted_at, a.id) < (?, ?)");
            params.add(OffsetDateTime.ofInstant(afterSubmitted, ZoneOffset.UTC));
            params.add(afterId);
        }
        sql.append(" ORDER BY a.submitted_at DESC, a.id DESC LIMIT ?");
        params.add(limit + 1);

        var rows = db.query(sql.toString(), this::mapAppRead, params.toArray());
        boolean hasMore = rows.size() > limit;
        List<AppReadRow> pageRows = hasMore ? rows.subList(0, limit) : rows;
        Map<UUID, List<StageEventView>> histories = loadHistoryBatch(
            pageRows.stream().map(AppReadRow::id).toList()
        );
        List<ApplicationView> items = pageRows
            .stream()
            .map(r ->
                new ApplicationView(
                    r.id(),
                    r.jobId(),
                    r.stage(),
                    r.revision(),
                    r.submittedAt(),
                    r.subjectRevoked(),
                    histories.getOrDefault(r.id(), List.of())
                )
            )
            .toList();
        String nextCursor = hasMore
            ? cursors.encode(
                scope,
                route,
                filtersHash,
                sort,
                "v1",
                pageRows.getLast().submittedAt().toString() + "|" + pageRows.getLast().id()
            )
            : null;
        return new PageResponse<>(items, new PageResponse.PageMeta(limit, hasMore, nextCursor));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ApplicationView getCompanyApplication(
        AuthenticatedPrincipal recruiter,
        UUID companyId,
        UUID applicationId
    ) {
        companyScope.requireActiveCompanyMember(companyId, recruiter.accountId());
        var rows = db.query(
            """
            SELECT a.id, a.job_id, a.stage, a.revision, a.submitted_at,
                   (a.subject_revoked OR a.profile_id IS NULL OR p.revoked_at IS NOT NULL) AS effective_revoked
            FROM application a
            JOIN job j ON j.id = a.job_id
            LEFT JOIN profile p ON p.id = a.profile_id
            WHERE j.company_id = ? AND a.id = ?
            """,
            this::mapAppRead,
            companyId,
            applicationId
        );
        if (rows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        AppReadRow row = rows.getFirst();
        var history = loadHistoryBatch(List.of(row.id())).getOrDefault(row.id(), List.of());
        return new ApplicationView(
            row.id(),
            row.jobId(),
            row.stage(),
            row.revision(),
            row.submittedAt(),
            row.subjectRevoked(),
            history
        );
    }

    @Transactional
    public StageOutcome transitionStage(
        AuthenticatedPrincipal recruiter,
        UUID companyId,
        UUID applicationId,
        UUID commandId,
        long expectedRevision,
        String targetStage,
        UUID correlationId
    ) {
        // TG-005 canonical order: account -> session -> company -> membership -> profile -> job -> application -> stage_event -> audit_event.
        identityPort.requireLiveUnderLock(recruiter, false);

        // Non-locking membership & target discovery so unjoined recruiters never take locks on foreign companies
        // and profile_id is known before locking profile -> job -> application.
        var discovered = db.query(
            """
            SELECT a.job_id, a.profile_id
            FROM company c
            JOIN membership m ON m.company_id = c.id AND m.account_id = ? AND m.active = TRUE
            JOIN job j ON j.company_id = c.id
            JOIN application a ON a.job_id = j.id
            WHERE c.id = ? AND c.enabled = TRUE AND a.id = ?
            """,
            (rs, i) ->
                new AppDiscoveryRow(
                    rs.getObject("job_id", UUID.class),
                    rs.getObject("profile_id", UUID.class)
                ),
            recruiter.accountId(),
            companyId,
            applicationId
        );
        if (discovered.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        AppDiscoveryRow target = discovered.getFirst();

        // Lock company (FOR SHARE) -> membership (FOR SHARE)
        lockActiveCompanyMembership(companyId, recruiter.accountId());

        // Lock profile (FOR SHARE) BEFORE job -> application to serialize cleanly against D1 profile deletion!
        boolean profileLive = false;
        if (target.profileId() != null) {
            var profLiveRows = db.queryForList(
                "SELECT (revoked_at IS NULL) FROM profile WHERE id = ? FOR SHARE",
                Boolean.class,
                target.profileId()
            );
            profileLive = !profLiveRows.isEmpty() && Boolean.TRUE.equals(profLiveRows.getFirst());
        }

        // Lock job (FOR SHARE)
        var jobCheck = db.queryForList(
            "SELECT id FROM job WHERE id = ? AND company_id = ? FOR SHARE",
            UUID.class,
            target.jobId(),
            companyId
        );
        if (jobCheck.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }

        // Lock application (FOR UPDATE)
        var appRows = db.query(
            """
            SELECT id, profile_id, job_id, stage, revision, subject_revoked
            FROM application
            WHERE id = ? AND job_id = ?
            FOR UPDATE
            """,
            (rs, i) ->
                new AppLockRow(
                    rs.getObject("id", UUID.class),
                    rs.getObject("profile_id", UUID.class),
                    rs.getObject("job_id", UUID.class),
                    rs.getString("stage"),
                    rs.getLong("revision"),
                    rs.getBoolean("subject_revoked")
                ),
            applicationId,
            target.jobId()
        );
        if (appRows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        AppLockRow app = appRows.getFirst();
        if (app.profileId() != null && !app.profileId().equals(target.profileId())) {
            throw new ApiException(TEMPORARILY_UNAVAILABLE, 1);
        }

        // Under application lock, resolve (application_id, command_id) FIRST — before D1 freeze or revision check (TG-006/TG-005).
        var existingEvents = db.query(
            """
            SELECT revision, prior_revision, prior_stage, target_stage, actor_kind, occurred_at
            FROM stage_event
            WHERE application_id = ? AND command_id = ?
            """,
            (rs, i) ->
                new ExistingCommandEventRow(
                    rs.getLong("revision"),
                    rs.getObject("prior_revision") == null ? null : rs.getLong("prior_revision"),
                    rs.getString("prior_stage"),
                    rs.getString("target_stage"),
                    rs.getString("actor_kind"),
                    rs.getObject("occurred_at", OffsetDateTime.class).toInstant()
                ),
            applicationId,
            commandId
        );
        if (!existingEvents.isEmpty()) {
            ExistingCommandEventRow ev = existingEvents.getFirst();
            boolean exactReplay =
                "RECRUITER".equals(ev.actorKind()) &&
                Objects.equals(ev.priorRevision(), expectedRevision) &&
                ev.targetStage().equals(targetStage);
            if (!exactReplay) {
                throw new ApiException(INTENT_CONFLICT, null);
            }
            return new StageOutcome(
                false,
                new StageEventView(
                    ev.revision(),
                    ev.priorStage(),
                    ev.targetStage(),
                    ev.actorKind(),
                    ev.occurredAt()
                )
            );
        }

        // Unseen commandId: enforce D1 freeze (including before physical purge), then optimistic lock revision, then legal edge.
        if (app.subjectRevoked() || app.profileId() == null || !profileLive) {
            throw new ApiException(APPLICATION_HISTORY_FROZEN, null);
        }
        if (app.revision() != expectedRevision) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        if (!isLegalTransition(app.stage(), targetStage)) {
            throw new ApiException(INVALID_EDGE, null);
        }

        long nextRevision = app.revision() + 1L;
        var updatedTimes = db.query(
            """
            UPDATE application
            SET stage = ?, revision = ?, updated_at = clock_timestamp()
            WHERE id = ? AND revision = ?
            RETURNING updated_at
            """,
            (rs, i) -> rs.getObject(1, OffsetDateTime.class),
            targetStage,
            nextRevision,
            applicationId,
            expectedRevision
        );
        if (updatedTimes.isEmpty()) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        OffsetDateTime occurredAt = updatedTimes.getFirst();
        String redactedActorRef = auditTrail.opaqueToken("recruiter", recruiter.accountId());

        db.update(
            """
            INSERT INTO stage_event(
                application_id, revision, prior_revision, prior_stage,
                target_stage, command_id, actor_kind, redacted_actor_ref, occurred_at)
            VALUES (?, ?, ?, ?, ?, ?, 'RECRUITER', ?, ?)
            """,
            applicationId,
            nextRevision,
            expectedRevision,
            app.stage(),
            targetStage,
            commandId,
            redactedActorRef,
            occurredAt
        );

        auditTrail.recordEvent(
            "APPLICATION_STAGE_TRANSITION",
            null,
            correlationId,
            recruiter.accountId(),
            "APPLICATION",
            applicationId
        );

        return new StageOutcome(
            true,
            new StageEventView(nextRevision, app.stage(), targetStage, "RECRUITER", occurredAt.toInstant())
        );
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DashboardCounts getCompanyDashboard(AuthenticatedPrincipal recruiter, UUID companyId) {
        companyScope.requireActiveCompanyMember(companyId, recruiter.accountId());
        return db.queryForObject(
            """
            SELECT
                COUNT(*) FILTER (WHERE a.stage = 'SUBMITTED') AS submitted,
                COUNT(*) FILTER (WHERE a.stage = 'IN_REVIEW') AS in_review,
                COUNT(*) FILTER (WHERE a.stage = 'OFFERED') AS offered,
                COUNT(*) FILTER (WHERE a.stage = 'REJECTED') AS rejected
            FROM application a
            JOIN job j ON j.id = a.job_id
            WHERE j.company_id = ?
            """,
            (rs, i) ->
                new DashboardCounts(
                    rs.getInt("submitted"),
                    rs.getInt("in_review"),
                    rs.getInt("offered"),
                    rs.getInt("rejected")
                ),
            companyId
        );
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public JobScreeningSummary getJobScreeningSummary(
        AuthenticatedPrincipal recruiter,
        UUID companyId,
        UUID jobId
    ) {
        companyScope.requireActiveCompanyMember(companyId, recruiter.accountId());
        var ownedJob = db.queryForList(
            "SELECT id FROM job WHERE id = ? AND company_id = ?",
            UUID.class,
            jobId,
            companyId
        );
        if (ownedJob.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        return db.queryForObject(
            JOB_SCREENING_SUMMARY_SQL,
            (rs, i) ->
                new JobScreeningSummary(
                    jobId,
                    rs.getInt("total_applicants"),
                    rs.getInt("valid_eligible"),
                    rs.getInt("pending_or_review"),
                    rs.getInt("non_eligible_or_detached")
                ),
            jobId
        );
    }

    static final String JOB_SCREENING_SUMMARY_SQL = """
        SELECT
            COUNT(*)::int AS total_applicants,
            COUNT(*) FILTER (
                WHERE NOT (a.subject_revoked OR a.profile_id IS NULL OR p.id IS NULL OR p.revoked_at IS NOT NULL)
                  AND COALESCE(scr.has_valid, FALSE)
            )::int AS valid_eligible,
            COUNT(*) FILTER (
                WHERE NOT (a.subject_revoked OR a.profile_id IS NULL OR p.id IS NULL OR p.revoked_at IS NOT NULL)
                  AND NOT COALESCE(scr.has_valid, FALSE)
                  AND COALESCE(scr.has_pending, FALSE)
            )::int AS pending_or_review,
            COUNT(*) FILTER (
                WHERE (a.subject_revoked OR a.profile_id IS NULL OR p.id IS NULL OR p.revoked_at IS NOT NULL)
                   OR (NOT COALESCE(scr.has_valid, FALSE) AND NOT COALESCE(scr.has_pending, FALSE))
            )::int AS non_eligible_or_detached
        FROM application a
        LEFT JOIN profile p ON p.id = a.profile_id
        LEFT JOIN LATERAL (
            SELECT
                COALESCE(BOOL_OR(s.screening_status = 'VALID' AND s.stage2_eligible = TRUE), FALSE) AS has_valid,
                COALESCE(
                    BOOL_OR(
                        s.screening_status = 'PENDING_SCREENING'
                        OR (
                            s.screening_status IN ('NEEDS_REVIEW', 'SUSPECTED_SPAM')
                            AND s.human_review_required = TRUE
                            AND s.review_decision IS NULL
                        )
                        OR (s.screening_status = 'PROCESSING_FAILED' AND s.retry_eligible = TRUE)
                    ),
                    FALSE
                ) AS has_pending
            FROM cv_screening_result s
            JOIN processing_job pj ON pj.id = s.processing_job_id
            JOIN resume r ON r.id = s.resume_id AND r.profile_id = s.profile_id
            WHERE NOT (a.subject_revoked OR a.profile_id IS NULL OR p.id IS NULL OR p.revoked_at IS NOT NULL)
              AND s.profile_id = a.profile_id
              AND r.revoked_at IS NULL
              AND NOT EXISTS (
                  SELECT 1
                  FROM processing_job pj_newer
                  WHERE pj_newer.resume_id = pj.resume_id
                    AND pj_newer.processing_version > pj.processing_version
              )
        ) scr ON TRUE
        WHERE a.job_id = ?
        """;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<ProfileProjection> listShortlist(
        AuthenticatedPrincipal recruiter,
        UUID companyId,
        String cursor,
        Integer rawLimit
    ) {
        companyScope.requireActiveCompanyMember(companyId, recruiter.accountId());
        int limit = PageResponse.parseLimit(rawLimit);
        String scope = "COMPANY:" + recruiter.accountId() + ":" + companyId;
        String route = "/api/v1/companies/" + companyId + "/shortlist";
        String filtersHash = KeysetCursor.sha256Hex("eligible");
        String sort = "profileId:asc";
        String afterKey = cursors.decode(cursor, scope, route, filtersHash, sort, "v1");
        UUID afterProfileId = afterKey == null ? null : parseCursorUuid(afterKey);

        List<ShortlistSummaryRow> rows;
        if (afterProfileId == null) {
            rows = db.query(
                """
                SELECT p.id, p.headline, p.location, p.experience_band
                FROM shortlist s
                JOIN profile p ON p.id = s.profile_id
                JOIN account a ON a.id = p.account_id
                WHERE s.company_id = ?
                  AND p.revoked_at IS NULL
                  AND p.synthetic_fixture = TRUE
                  AND p.fixture_provenance_hash IS NOT NULL
                  AND p.discovery_opt_in = TRUE
                  AND a.enabled = TRUE
                  AND a.role = 'CANDIDATE'
                ORDER BY p.id ASC
                LIMIT ?
                """,
                this::mapShortlistSummary,
                companyId,
                limit + 1
            );
        } else {
            rows = db.query(
                """
                SELECT p.id, p.headline, p.location, p.experience_band
                FROM shortlist s
                JOIN profile p ON p.id = s.profile_id
                JOIN account a ON a.id = p.account_id
                WHERE s.company_id = ?
                  AND p.revoked_at IS NULL
                  AND p.synthetic_fixture = TRUE
                  AND p.fixture_provenance_hash IS NOT NULL
                  AND p.discovery_opt_in = TRUE
                  AND a.enabled = TRUE
                  AND a.role = 'CANDIDATE'
                  AND p.id > ?
                ORDER BY p.id ASC
                LIMIT ?
                """,
                this::mapShortlistSummary,
                companyId,
                afterProfileId,
                limit + 1
            );
        }

        boolean hasMore = rows.size() > limit;
        List<ShortlistSummaryRow> pageRows = hasMore ? rows.subList(0, limit) : rows;
        var skillsByProfile = projections.loadSupportedSkillsByProfile(
            pageRows.stream().map(ShortlistSummaryRow::profileId).toList()
        );
        List<ProfileProjection> items = pageRows
            .stream()
            .map(r ->
                ProfileProjectionPort.sanitizeProjection(
                    r.profileId(),
                    r.headline(),
                    r.location(),
                    r.experienceBand(),
                    skillsByProfile.getOrDefault(r.profileId(), List.of())
                )
            )
            .toList();
        String nextCursor = hasMore
            ? cursors.encode(scope, route, filtersHash, sort, "v1", pageRows.getLast().profileId().toString())
            : null;
        return new PageResponse<>(items, new PageResponse.PageMeta(limit, hasMore, nextCursor));
    }

    @Transactional
    public void addToShortlist(AuthenticatedPrincipal recruiter, UUID companyId, UUID profileId) {
        // Non-locking membership pre-check so unjoined recruiters never touch target account/company locks.
        boolean likelyMember = !db
            .queryForList(
                """
                SELECT 1
                FROM company c
                JOIN membership m ON m.company_id = c.id
                WHERE c.id = ? AND c.enabled = TRUE AND m.account_id = ? AND m.active = TRUE
                """,
                Integer.class,
                companyId,
                recruiter.accountId()
            )
            .isEmpty();
        if (!likelyMember) {
            // Re-verify caller auth under lock before returning 404 (A1: 401 before 404).
            identityPort.requireLiveUnderLock(recruiter, false);
            throw new ApiException(NOT_FOUND, null);
        }

        var candidateAccounts = db.queryForList(
            "SELECT account_id FROM profile WHERE id = ?",
            UUID.class,
            profileId
        );
        UUID candidateAccountId = candidateAccounts.isEmpty() ? null : candidateAccounts.getFirst();

        // TG-005 canonical lock order: account (UUID ASC FOR SHARE) -> session (FOR SHARE) -> company (FOR SHARE) -> membership (FOR SHARE) -> profile (FOR SHARE) -> shortlist.
        boolean candidateEnabled = identityPort.requireLiveAndCheckCandidateEnabled(
            recruiter,
            candidateAccountId
        );
        lockActiveCompanyMembership(companyId, recruiter.accountId());

        if (candidateAccountId == null || !candidateEnabled) {
            throw new ApiException(NOT_FOUND, null);
        }
        var eligibleProfile = db.queryForList(
            """
            SELECT id FROM profile
            WHERE id = ? AND account_id = ?
              AND revoked_at IS NULL
              AND synthetic_fixture = TRUE
              AND fixture_provenance_hash IS NOT NULL
              AND discovery_opt_in = TRUE
            FOR SHARE
            """,
            UUID.class,
            profileId,
            candidateAccountId
        );
        if (eligibleProfile.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        db.update(
            """
            INSERT INTO shortlist(company_id, profile_id)
            VALUES (?, ?)
            ON CONFLICT (company_id, profile_id) DO NOTHING
            """,
            companyId,
            profileId
        );
    }

    @Transactional
    public void removeFromShortlist(AuthenticatedPrincipal recruiter, UUID companyId, UUID profileId) {
        identityPort.requireLiveUnderLock(recruiter, false);
        // Non-locking membership pre-check so unjoined recruiters never take locks on foreign companies (TG21-L-1).
        companyScope.requireActiveCompanyMember(companyId, recruiter.accountId());
        lockActiveCompanyMembership(companyId, recruiter.accountId());
        // Company-scoped set subtraction; zero lookup into profile or other companies.
        db.update("DELETE FROM shortlist WHERE company_id = ? AND profile_id = ?", companyId, profileId);
    }

    private void lockActiveCompanyMembership(UUID companyId, UUID recruiterAccountId) {
        var compEnabled = db.queryForList(
            "SELECT enabled FROM company WHERE id = ? FOR SHARE",
            Boolean.class,
            companyId
        );
        if (compEnabled.isEmpty() || !Boolean.TRUE.equals(compEnabled.getFirst())) {
            throw new ApiException(NOT_FOUND, null);
        }
        var memActive = db.queryForList(
            """
            SELECT active FROM membership
            WHERE company_id = ? AND account_id = ?
            FOR SHARE
            """,
            Boolean.class,
            companyId,
            recruiterAccountId
        );
        if (memActive.isEmpty() || !Boolean.TRUE.equals(memActive.getFirst())) {
            throw new ApiException(NOT_FOUND, null);
        }
    }

    private Map<UUID, List<StageEventView>> loadHistoryBatch(List<UUID> applicationIds) {
        if (applicationIds.isEmpty()) {
            return Map.of();
        }
        String arrayLiteral =
            "{" + applicationIds.stream().map(UUID::toString).collect(Collectors.joining(",")) + "}";
        Map<UUID, List<StageEventView>> grouped = new HashMap<>();
        db.query(
            """
            SELECT application_id, revision, prior_stage, target_stage, actor_kind, occurred_at
            FROM stage_event
            WHERE application_id = ANY(?::uuid[])
            ORDER BY application_id ASC, revision ASC
            """,
            rs -> {
                UUID appId = rs.getObject("application_id", UUID.class);
                grouped
                    .computeIfAbsent(appId, k -> new ArrayList<>())
                    .add(
                        new StageEventView(
                            rs.getLong("revision"),
                            rs.getString("prior_stage"),
                            rs.getString("target_stage"),
                            rs.getString("actor_kind"),
                            rs.getObject("occurred_at", OffsetDateTime.class).toInstant()
                        )
                    );
            },
            arrayLiteral
        );
        return grouped;
    }

    private AppReadRow mapAppRead(ResultSet rs, int index) throws SQLException {
        return new AppReadRow(
            rs.getObject("id", UUID.class),
            rs.getObject("job_id", UUID.class),
            rs.getString("stage"),
            rs.getLong("revision"),
            rs.getObject("submitted_at", OffsetDateTime.class).toInstant(),
            rs.getBoolean("effective_revoked")
        );
    }

    private ShortlistSummaryRow mapShortlistSummary(ResultSet rs, int index) throws SQLException {
        return new ShortlistSummaryRow(
            rs.getObject("id", UUID.class),
            rs.getString("headline"),
            rs.getString("location"),
            rs.getString("experience_band")
        );
    }

    private static UUID parseCursorUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException invalid) {
            throw new ApiException(INVALID_CURSOR, null);
        }
    }
}
