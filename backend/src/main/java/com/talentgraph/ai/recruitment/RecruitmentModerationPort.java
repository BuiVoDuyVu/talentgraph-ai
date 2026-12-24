package com.talentgraph.ai.recruitment;

import static com.talentgraph.ai.shared.api.ApiErrorCode.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.discovery.DiscoveryProjectionPort;
import com.talentgraph.ai.discovery.DiscoveryProjectionPort.JobRequirementTriple;
import com.talentgraph.ai.identity.AccountModerationPort;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.recruitment.RecruitmentModels.*;
import com.talentgraph.ai.shared.api.ApiException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owning Recruitment moderation boundary invoked by Administration inside the same transaction
 * so company enable/disable, job clearance, and job suppression stay atomic with audit_event and search_document.
 */
@Service
public class RecruitmentModerationPort {

    private static final TypeReference<List<JobRequirement>> REQ_LIST_TYPE = new TypeReference<>() {};

    private final JdbcTemplate db;
    private final AccountModerationPort identityPort;
    private final DiscoveryProjectionPort discovery;
    private final ObjectMapper json;

    public RecruitmentModerationPort(
        @Lazy JdbcTemplate db,
        AccountModerationPort identityPort,
        DiscoveryProjectionPort discovery,
        ObjectMapper json
    ) {
        this.db = db;
        this.identityPort = identityPort;
        this.discovery = discovery;
        this.json = json;
    }

    public List<CompanyControlView> listCompaniesForAdmin(UUID afterId, int fetchLimit) {
        if (afterId == null) {
            return db.query(
                """
                SELECT id, name, enabled, revision
                FROM company
                ORDER BY id ASC
                LIMIT ?
                """,
                this::mapCompanyControl,
                fetchLimit
            );
        }
        return db.query(
            """
            SELECT id, name, enabled, revision
            FROM company
            WHERE id > ?
            ORDER BY id ASC
            LIMIT ?
            """,
            this::mapCompanyControl,
            afterId,
            fetchLimit
        );
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public CompanyControlView toggleCompanyEnabled(
        AuthenticatedPrincipal admin,
        UUID companyId,
        boolean enabled,
        long expectedRevision
    ) {
        identityPort.requireLiveUnderLock(admin, false);
        var rows = db.query(
            """
            SELECT id, name, enabled, revision
            FROM company
            WHERE id = ?
            FOR UPDATE
            """,
            this::mapCompanyControl,
            companyId
        );
        if (rows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        var current = rows.getFirst();
        if (current.revision() != expectedRevision) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        if (current.enabled() == enabled) {
            throw new ApiException(INVALID_STATE, null);
        }
        long nextRevision = current.revision() + 1L;
        int updated = db.update(
            """
            UPDATE company
            SET enabled = ?, revision = ?, updated_at = clock_timestamp()
            WHERE id = ? AND revision = ?
            """,
            enabled,
            nextRevision,
            companyId,
            expectedRevision
        );
        if (updated != 1) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        if (!enabled) {
            // Lock company jobs in TG-005 canonical id ASC order before delegating projection cleanup to Discovery (TG19-H-2).
            List<UUID> jobIds = db.queryForList(
                """
                SELECT id FROM job
                WHERE company_id = ?
                ORDER BY id ASC
                FOR SHARE
                """,
                UUID.class,
                companyId
            );
            discovery.invalidateJobProjections(companyId, jobIds);
        } else {
            // Re-establish eligible job projections before exposing the re-enabled company (TG-005).
            var eligibleJobs = db.query(
                """
                SELECT id, company_id, title, description, requirements_text, requirements::text AS req_json,
                       location, employment_type, experience_band, state,
                       row_revision, content_revision, cleared_content_revision, published_at, closed_at
                FROM job
                WHERE company_id = ? AND state = 'PUBLISHED' AND cleared_content_revision = content_revision
                ORDER BY id ASC
                FOR SHARE
                """,
                this::mapJobView,
                companyId
            );
            for (var job : eligibleJobs) {
                syncJobProjection(job);
            }
        }
        return new CompanyControlView(companyId, current.name(), enabled, nextRevision);
    }

    void syncJobProjection(JobView job) {
        var triples = job
            .requirements()
            .stream()
            .map(requirement ->
                new JobRequirementTriple(
                    requirement.taxonomyVersion(),
                    requirement.canonicalSkillId(),
                    requirement.priority()
                )
            )
            .toList();
        discovery.upsertJobProjection(
            job.companyId(),
            job.jobId(),
            job.contentRevision(),
            job.title(),
            job.description(),
            job.requirementsText(),
            triples,
            job.location(),
            job.employmentType(),
            job.experienceBand()
        );
    }

    public List<JobView> listJobsForAdmin(String stateFilter, UUID afterId, int fetchLimit) {
        if (stateFilter == null && afterId == null) {
            return db.query(
                """
                SELECT id, company_id, title, description, requirements_text, requirements::text AS req_json,
                       location, employment_type, experience_band, state,
                       row_revision, content_revision, cleared_content_revision, published_at, closed_at
                FROM job
                ORDER BY id ASC
                LIMIT ?
                """,
                this::mapJobView,
                fetchLimit
            );
        }
        if (stateFilter != null && afterId == null) {
            return db.query(
                """
                SELECT id, company_id, title, description, requirements_text, requirements::text AS req_json,
                       location, employment_type, experience_band, state,
                       row_revision, content_revision, cleared_content_revision, published_at, closed_at
                FROM job
                WHERE state = ?
                ORDER BY id ASC
                LIMIT ?
                """,
                this::mapJobView,
                stateFilter,
                fetchLimit
            );
        }
        if (stateFilter == null) {
            return db.query(
                """
                SELECT id, company_id, title, description, requirements_text, requirements::text AS req_json,
                       location, employment_type, experience_band, state,
                       row_revision, content_revision, cleared_content_revision, published_at, closed_at
                FROM job
                WHERE id > ?
                ORDER BY id ASC
                LIMIT ?
                """,
                this::mapJobView,
                afterId,
                fetchLimit
            );
        }
        return db.query(
            """
            SELECT id, company_id, title, description, requirements_text, requirements::text AS req_json,
                   location, employment_type, experience_band, state,
                   row_revision, content_revision, cleared_content_revision, published_at, closed_at
            FROM job
            WHERE state = ? AND id > ?
            ORDER BY id ASC
            LIMIT ?
            """,
            this::mapJobView,
            stateFilter,
            afterId,
            fetchLimit
        );
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public JobModerationOutcome clearJob(
        AuthenticatedPrincipal admin,
        UUID jobId,
        long expectedRevision,
        long contentRevision
    ) {
        identityPort.requireLiveUnderLock(admin, false);
        var job = lockJobInOrder(jobId);
        if (job.rowRevision() != expectedRevision || job.contentRevision() != contentRevision) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        if (
            !"DRAFT".equals(job.state()) ||
            Objects.equals(job.clearedContentRevision(), job.contentRevision())
        ) {
            throw new ApiException(INVALID_STATE, null);
        }
        long nextRowRevision = job.rowRevision() + 1L;
        int updated = db.update(
            """
            UPDATE job
            SET cleared_content_revision = content_revision,
                row_revision = ?,
                updated_at = clock_timestamp()
            WHERE id = ? AND row_revision = ? AND content_revision = ?
            """,
            nextRowRevision,
            jobId,
            expectedRevision,
            contentRevision
        );
        if (updated != 1) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        return new JobModerationOutcome(
            jobId,
            job.state(),
            nextRowRevision,
            job.contentRevision(),
            job.contentRevision()
        );
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public JobModerationOutcome suppressJob(
        AuthenticatedPrincipal admin,
        UUID jobId,
        long expectedRevision,
        long contentRevision
    ) {
        identityPort.requireLiveUnderLock(admin, false);
        var job = lockJobInOrder(jobId);
        if (job.rowRevision() != expectedRevision || job.contentRevision() != contentRevision) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        if (
            "CLOSED".equals(job.state()) ||
            ("DRAFT".equals(job.state()) && job.clearedContentRevision() == null)
        ) {
            throw new ApiException(INVALID_STATE, null);
        }
        long nextRowRevision = job.rowRevision() + 1L;
        int updated = db.update(
            """
            UPDATE job
            SET state = 'DRAFT',
                cleared_content_revision = NULL,
                row_revision = ?,
                updated_at = clock_timestamp()
            WHERE id = ? AND row_revision = ? AND content_revision = ?
            """,
            nextRowRevision,
            jobId,
            expectedRevision,
            contentRevision
        );
        if (updated != 1) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        discovery.invalidateJobProjection(job.companyId(), jobId);
        return new JobModerationOutcome(jobId, "DRAFT", nextRowRevision, job.contentRevision(), null);
    }

    private JobView lockJobInOrder(UUID jobId) {
        var companyIds = db.queryForList("SELECT company_id FROM job WHERE id = ?", UUID.class, jobId);
        if (companyIds.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        db.queryForList("SELECT id FROM company WHERE id = ? FOR SHARE", UUID.class, companyIds.getFirst());
        var rows = db.query(
            """
            SELECT id, company_id, title, description, requirements_text, requirements::text AS req_json,
                   location, employment_type, experience_band, state,
                   row_revision, content_revision, cleared_content_revision, published_at, closed_at
            FROM job
            WHERE id = ? AND company_id = ?
            FOR UPDATE
            """,
            this::mapJobView,
            jobId,
            companyIds.getFirst()
        );
        if (rows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        return rows.getFirst();
    }

    private CompanyControlView mapCompanyControl(ResultSet rs, int index) throws SQLException {
        return new CompanyControlView(
            rs.getObject("id", UUID.class),
            rs.getString("name"),
            rs.getBoolean("enabled"),
            rs.getLong("revision")
        );
    }

    JobView mapJobView(ResultSet rs, int index) throws SQLException {
        OffsetDateTime published = rs.getObject("published_at", OffsetDateTime.class);
        OffsetDateTime closed = rs.getObject("closed_at", OffsetDateTime.class);
        Long cleared = rs.getObject("cleared_content_revision") == null
            ? null
            : rs.getLong("cleared_content_revision");
        return new JobView(
            rs.getObject("id", UUID.class),
            rs.getObject("company_id", UUID.class),
            rs.getString("title"),
            rs.getString("description"),
            rs.getString("requirements_text"),
            parseRequirements(rs.getString("req_json")),
            rs.getString("location"),
            rs.getString("employment_type"),
            rs.getString("experience_band"),
            rs.getString("state"),
            rs.getLong("row_revision"),
            rs.getLong("content_revision"),
            cleared,
            published == null ? null : published.toInstant(),
            closed == null ? null : closed.toInstant()
        );
    }

    List<JobRequirement> parseRequirements(String rawJson) {
        try {
            return json.readValue(rawJson, REQ_LIST_TYPE);
        } catch (Exception failure) {
            throw new IllegalStateException("Corrupt job requirements JSON", failure);
        }
    }
}
