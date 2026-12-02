package com.talentgraph.ai.recruitment;

import static com.talentgraph.ai.shared.api.ApiErrorCode.*;

import com.talentgraph.ai.identity.AccountModerationPort;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.recruitment.ApplicationModels.*;
import com.talentgraph.ai.recruitment.RecruitmentModels.JobPublic;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.api.PageResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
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
public class ApplicationService {
    private record JobApplyRow(
            UUID id,
            UUID companyId,
            String state,
            long contentRevision,
            Long clearedContentRevision) {}

    private record AppReadRow(
            UUID id,
            UUID jobId,
            String stage,
            long revision,
            Instant submittedAt,
            boolean subjectRevoked) {}

    private record AppReplayRow(
            AppReadRow header,
            String intentDigest) {}

    private final JdbcTemplate db;
    private final AccountModerationPort identityPort;
    private final RecruitmentModerationPort moderationPort;
    private final KeysetCursor cursors;

    public ApplicationService(@Lazy JdbcTemplate db, AccountModerationPort identityPort,
                              RecruitmentModerationPort moderationPort, KeysetCursor cursors) {
        this.db = db;
        this.identityPort = identityPort;
        this.moderationPort = moderationPort;
        this.cursors = cursors;
    }

    /**
     * Canonical apply-v1 SHA-256 submissionIntentDigest per TG-006:
     * LF-joined ASCII string: apply-v1, lowercase profile UUID, job UUID, key UUID, base-10 contentRevision (no trailing LF).
     */
    public static String computeSubmissionIntentDigest(UUID profileId, UUID jobId,
                                                       UUID idempotencyKey, long contentRevision) {
        String canonical = "apply-v1\n"
                + profileId.toString().toLowerCase(Locale.ROOT) + "\n"
                + jobId.toString().toLowerCase(Locale.ROOT) + "\n"
                + idempotencyKey.toString().toLowerCase(Locale.ROOT) + "\n"
                + Long.toString(contentRevision);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(hash);
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    @Transactional
    public void saveJob(AuthenticatedPrincipal candidate, UUID jobId) {
        identityPort.requireLiveUnderLock(candidate, false);
        requireLiveProfileIdRead(candidate.accountId());

        var companyIds = db.queryForList("SELECT company_id FROM job WHERE id = ?", UUID.class, jobId);
        if (companyIds.isEmpty()) {
            // Re-verify live profile under lock before returning 404 (TG20-HIGH-1 A1 ordering).
            lockLiveProfileIdShared(candidate.accountId());
            throw new ApiException(NOT_FOUND, null);
        }
        UUID companyId = companyIds.getFirst();

        // Lock company -> profile -> job in TG-005 canonical order; check profile liveness BEFORE companyEnabled 404 (TG20-HIGH-1).
        var enabledRows = db.queryForList("SELECT enabled FROM company WHERE id = ? FOR SHARE", Boolean.class, companyId);
        boolean companyEnabled = !enabledRows.isEmpty() && Boolean.TRUE.equals(enabledRows.getFirst());
        UUID profileId = lockLiveProfileIdShared(candidate.accountId());
        if (!companyEnabled) {
            throw new ApiException(NOT_FOUND, null);
        }
        var visibleJob = db.queryForList("""
                SELECT id FROM job
                WHERE id = ? AND company_id = ?
                  AND state = 'PUBLISHED' AND cleared_content_revision = content_revision
                FOR SHARE
                """, UUID.class, jobId, companyId);
        if (visibleJob.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        db.update("""
                INSERT INTO saved_job(profile_id, job_id)
                VALUES (?, ?)
                ON CONFLICT (profile_id, job_id) DO NOTHING
                """, profileId, jobId);
    }

    @Transactional
    public void unsaveJob(AuthenticatedPrincipal candidate, UUID jobId) {
        identityPort.requireLiveUnderLock(candidate, false);
        UUID profileId = lockLiveProfileIdShared(candidate.accountId());
        db.update("DELETE FROM saved_job WHERE profile_id = ? AND job_id = ?", profileId, jobId);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<JobPublic> listSavedJobs(AuthenticatedPrincipal candidate, String cursor, Integer rawLimit) {
        UUID profileId = requireLiveProfileIdRead(candidate.accountId());
        int limit = PageResponse.parseLimit(rawLimit);
        // Bind cursor scope to live profileId incarnation (TG20-MEDIUM-1).
        String scope = "CANDIDATE:" + candidate.accountId() + ":" + profileId;
        String route = "/api/v1/saved-jobs";
        String filtersHash = KeysetCursor.sha256Hex("visible");
        String afterKey = cursors.decode(cursor, scope, route, filtersHash, "id:asc", "v1");
        UUID afterJobId = afterKey == null ? null : parseCursorUuid(afterKey);

        List<JobPublic> rows;
        if (afterJobId == null) {
            rows = db.query("""
                    SELECT j.id, j.company_id, j.title, j.description, j.requirements_text, j.requirements::text AS req_json,
                           j.location, j.employment_type, j.experience_band, j.published_at, j.content_revision
                    FROM saved_job sj
                    JOIN job j ON j.id = sj.job_id
                    JOIN company c ON c.id = j.company_id
                    WHERE sj.profile_id = ?
                      AND c.enabled = TRUE
                      AND j.state = 'PUBLISHED'
                      AND j.cleared_content_revision = j.content_revision
                    ORDER BY j.id ASC
                    LIMIT ?
                    """, this::mapJobPublic, profileId, limit + 1);
        } else {
            rows = db.query("""
                    SELECT j.id, j.company_id, j.title, j.description, j.requirements_text, j.requirements::text AS req_json,
                           j.location, j.employment_type, j.experience_band, j.published_at, j.content_revision
                    FROM saved_job sj
                    JOIN job j ON j.id = sj.job_id
                    JOIN company c ON c.id = j.company_id
                    WHERE sj.profile_id = ?
                      AND c.enabled = TRUE
                      AND j.state = 'PUBLISHED'
                      AND j.cleared_content_revision = j.content_revision
                      AND j.id > ?
                    ORDER BY j.id ASC
                    LIMIT ?
                    """, this::mapJobPublic, profileId, afterJobId, limit + 1);
        }
        boolean hasMore = rows.size() > limit;
        var pageItems = hasMore ? rows.subList(0, limit) : rows;
        String nextCursor = hasMore
                ? cursors.encode(scope, route, filtersHash, "id:asc", "v1", pageItems.getLast().jobId().toString())
                : null;
        return new PageResponse<>(pageItems, new PageResponse.PageMeta(limit, hasMore, nextCursor));
    }

    @Transactional
    public SubmitOutcome submitApplication(AuthenticatedPrincipal candidate, UUID jobId,
                                           UUID idempotencyKey, long contentRevision) {
        identityPort.requireLiveUnderLock(candidate, false);
        requireLiveProfileIdRead(candidate.accountId());

        var companyIds = db.queryForList("SELECT company_id FROM job WHERE id = ?", UUID.class, jobId);
        if (companyIds.isEmpty()) {
            // Re-verify live profile under lock before returning 404 (TG20-HIGH-1 A1 ordering).
            lockLiveProfileIdShared(candidate.accountId());
            throw new ApiException(NOT_FOUND, null);
        }
        UUID companyId = companyIds.getFirst();

        // TG-005 canonical lock order: account -> session -> company (FOR SHARE) -> profile (FOR SHARE) -> job (FOR UPDATE).
        var companyEnabledRows = db.queryForList("SELECT enabled FROM company WHERE id = ? FOR SHARE", Boolean.class, companyId);
        boolean companyEnabled = !companyEnabledRows.isEmpty() && Boolean.TRUE.equals(companyEnabledRows.getFirst());

        UUID profileId = lockLiveProfileIdShared(candidate.accountId());

        var jobRows = db.query("""
                SELECT id, company_id, state, content_revision, cleared_content_revision
                FROM job
                WHERE id = ? AND company_id = ?
                FOR UPDATE
                """, (rs, i) -> new JobApplyRow(
                rs.getObject("id", UUID.class),
                rs.getObject("company_id", UUID.class),
                rs.getString("state"),
                rs.getLong("content_revision"),
                rs.getObject("cleared_content_revision") == null ? null : rs.getLong("cleared_content_revision")),
                jobId, companyId);
        if (jobRows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        JobApplyRow job = jobRows.getFirst();

        String intentDigest = computeSubmissionIntentDigest(profileId, jobId, idempotencyKey, contentRevision);

        // Under the shared job lock, check a committed authorized (profileId, jobId) pair FIRST (even after closure!).
        var existingApps = db.query("""
                SELECT id, job_id, stage, revision, submitted_at, subject_revoked, submission_intent_digest
                FROM application
                WHERE profile_id = ? AND job_id = ?
                FOR SHARE
                """, this::mapAppReplay, profileId, jobId);
        if (!existingApps.isEmpty()) {
            AppReplayRow existing = existingApps.getFirst();
            boolean digestMatches = existing.intentDigest() != null
                    && MessageDigest.isEqual(
                    existing.intentDigest().getBytes(StandardCharsets.US_ASCII),
                    intentDigest.getBytes(StandardCharsets.US_ASCII));
            if (!digestMatches) {
                throw new ApiException(INTENT_CONFLICT, null);
            }
            var h = existing.header();
            var history = loadHistoryForApplication(h.id());
            return new SubmitOutcome(false, new ApplicationView(
                    h.id(), h.jobId(), h.stage(), h.revision(), h.submittedAt(), h.subjectRevoked(), history));
        }

        boolean visibleOpen = companyEnabled
                && "PUBLISHED".equals(job.state())
                && Objects.equals(job.clearedContentRevision(), job.contentRevision());
        if (!visibleOpen) {
            throw new ApiException(NOT_FOUND, null);
        }
        if (job.contentRevision() != contentRevision) {
            throw new ApiException(REVISION_CONFLICT, null);
        }

        UUID appId = UUID.randomUUID();
        var insertedTs = db.query("""
                INSERT INTO application(
                    id, profile_id, job_id, submitted_at, submission_intent_digest,
                    stage, revision, subject_revoked, updated_at)
                VALUES (?, ?, ?, clock_timestamp(), ?, 'SUBMITTED', 1, FALSE, clock_timestamp())
                RETURNING submitted_at
                """, (rs, i) -> rs.getObject(1, OffsetDateTime.class),
                appId, profileId, jobId, intentDigest);
        OffsetDateTime submittedAt = insertedTs.getFirst();

        db.update("""
                INSERT INTO stage_event(
                    application_id, revision, prior_revision, prior_stage,
                    target_stage, command_id, actor_kind, redacted_actor_ref, occurred_at)
                VALUES (?, 1, NULL, NULL, 'SUBMITTED', ?, 'CANDIDATE', NULL, ?)
                """, appId, idempotencyKey, submittedAt);

        Instant ts = submittedAt.toInstant();
        var initialEvent = new StageEventView(1L, null, "SUBMITTED", "CANDIDATE", ts);
        return new SubmitOutcome(true, new ApplicationView(appId, jobId, "SUBMITTED", 1L, ts, false, List.of(initialEvent)));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<ApplicationView> listMyApplications(AuthenticatedPrincipal candidate, String stageFilter,
                                                            String cursor, Integer rawLimit) {
        UUID profileId = requireLiveProfileIdRead(candidate.accountId());
        int limit = PageResponse.parseLimit(rawLimit);
        // Bind cursor scope to live profileId incarnation (TG20-MEDIUM-1).
        String scope = "CANDIDATE:" + candidate.accountId() + ":" + profileId;
        String route = "/api/v1/me/applications";
        String filtersHash = KeysetCursor.sha256Hex(stageFilter == null ? "all" : stageFilter);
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

        // Omit submission_intent_digest from read queries (TG20-LOW-1).
        StringBuilder sql = new StringBuilder("""
                SELECT id, job_id, stage, revision, submitted_at, subject_revoked
                FROM application
                WHERE profile_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(profileId);
        if (stageFilter != null) {
            sql.append(" AND stage = ?");
            params.add(stageFilter);
        }
        if (afterSubmitted != null) {
            sql.append(" AND (submitted_at, id) < (?, ?)");
            params.add(OffsetDateTime.ofInstant(afterSubmitted, ZoneOffset.UTC));
            params.add(afterId);
        }
        sql.append(" ORDER BY submitted_at DESC, id DESC LIMIT ?");
        params.add(limit + 1);

        var rows = db.query(sql.toString(), this::mapAppRead, params.toArray());
        boolean hasMore = rows.size() > limit;
        var sliced = hasMore ? rows.subList(0, limit) : rows;
        var historyByApp = loadHistoryBatch(sliced.stream().map(AppReadRow::id).toList());
        List<ApplicationView> items = sliced.stream()
                .map(r -> new ApplicationView(
                        r.id(), r.jobId(), r.stage(), r.revision(), r.submittedAt(),
                        r.subjectRevoked(), historyByApp.getOrDefault(r.id(), List.of())))
                .toList();
        String nextCursor = hasMore
                ? cursors.encode(scope, route, filtersHash, sort, "v1",
                items.getLast().submittedAt().toString() + "|" + items.getLast().applicationId())
                : null;
        return new PageResponse<>(items, new PageResponse.PageMeta(limit, hasMore, nextCursor));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ApplicationView getMyApplication(AuthenticatedPrincipal candidate, UUID applicationId) {
        UUID profileId = requireLiveProfileIdRead(candidate.accountId());
        var rows = db.query("""
                SELECT id, job_id, stage, revision, submitted_at, subject_revoked
                FROM application
                WHERE id = ? AND profile_id = ?
                """, this::mapAppRead, applicationId, profileId);
        if (rows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        var row = rows.getFirst();
        return new ApplicationView(row.id(), row.jobId(), row.stage(), row.revision(),
                row.submittedAt(), row.subjectRevoked(), loadHistoryForApplication(row.id()));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DashboardCounts getMyDashboard(AuthenticatedPrincipal candidate) {
        UUID profileId = requireLiveProfileIdRead(candidate.accountId());
        return db.queryForObject("""
                SELECT
                    count(*) FILTER (WHERE stage = 'SUBMITTED') AS submitted,
                    count(*) FILTER (WHERE stage = 'IN_REVIEW') AS in_review,
                    count(*) FILTER (WHERE stage = 'OFFERED') AS offered,
                    count(*) FILTER (WHERE stage = 'REJECTED') AS rejected
                FROM application
                WHERE profile_id = ?
                """, (rs, i) -> new DashboardCounts(
                rs.getInt("submitted"),
                rs.getInt("in_review"),
                rs.getInt("offered"),
                rs.getInt("rejected")), profileId);
    }

    private UUID requireLiveProfileIdRead(UUID accountId) {
        var rows = db.queryForList(
                "SELECT id FROM profile WHERE account_id = ? AND revoked_at IS NULL", UUID.class, accountId);
        if (rows.isEmpty()) {
            throw new ApiException(INVALID_STATE, null);
        }
        return rows.getFirst();
    }

    private UUID lockLiveProfileIdShared(UUID accountId) {
        var rows = db.queryForList(
                "SELECT id FROM profile WHERE account_id = ? AND revoked_at IS NULL FOR SHARE", UUID.class, accountId);
        if (rows.isEmpty()) {
            throw new ApiException(INVALID_STATE, null);
        }
        return rows.getFirst();
    }

    private List<StageEventView> loadHistoryForApplication(UUID applicationId) {
        return db.query("""
                SELECT revision, prior_stage, target_stage, actor_kind, occurred_at
                FROM stage_event
                WHERE application_id = ?
                ORDER BY revision ASC
                """, this::mapStageEvent, applicationId);
    }

    private Map<UUID, List<StageEventView>> loadHistoryBatch(List<UUID> applicationIds) {
        if (applicationIds.isEmpty()) {
            return Map.of();
        }
        String arrayLit = "{" + applicationIds.stream().map(UUID::toString).collect(Collectors.joining(",")) + "}";
        Map<UUID, List<StageEventView>> grouped = new LinkedHashMap<>();
        db.query("""
                SELECT application_id, revision, prior_stage, target_stage, actor_kind, occurred_at
                FROM stage_event
                WHERE application_id = ANY(?::uuid[])
                ORDER BY application_id ASC, revision ASC
                """, rs -> {
            UUID appId = rs.getObject("application_id", UUID.class);
            grouped.computeIfAbsent(appId, k -> new ArrayList<>()).add(mapStageEvent(rs, 0));
        }, arrayLit);
        return grouped;
    }

    private AppReadRow mapAppRead(ResultSet rs, int index) throws SQLException {
        return new AppReadRow(
                rs.getObject("id", UUID.class),
                rs.getObject("job_id", UUID.class),
                rs.getString("stage"),
                rs.getLong("revision"),
                rs.getObject("submitted_at", OffsetDateTime.class).toInstant(),
                rs.getBoolean("subject_revoked"));
    }

    private AppReplayRow mapAppReplay(ResultSet rs, int index) throws SQLException {
        return new AppReplayRow(mapAppRead(rs, index), rs.getString("submission_intent_digest"));
    }

    private StageEventView mapStageEvent(ResultSet rs, int index) throws SQLException {
        return new StageEventView(
                rs.getLong("revision"),
                rs.getString("prior_stage"),
                rs.getString("target_stage"),
                rs.getString("actor_kind"),
                rs.getObject("occurred_at", OffsetDateTime.class).toInstant());
    }

    private JobPublic mapJobPublic(ResultSet rs, int index) throws SQLException {
        return new JobPublic(
                rs.getObject("id", UUID.class),
                rs.getObject("company_id", UUID.class),
                rs.getString("title"),
                rs.getString("description"),
                rs.getString("requirements_text"),
                moderationPort.parseRequirements(rs.getString("req_json")),
                rs.getString("location"),
                rs.getString("employment_type"),
                rs.getString("experience_band"),
                rs.getObject("published_at", OffsetDateTime.class).toInstant(),
                rs.getLong("content_revision"));
    }

    private static UUID parseCursorUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException invalid) {
            throw new ApiException(INVALID_CURSOR, null);
        }
    }
}
