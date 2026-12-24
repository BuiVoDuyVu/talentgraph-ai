package com.talentgraph.ai.recruitment;

import static com.talentgraph.ai.shared.api.ApiErrorCode.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.discovery.DiscoveryProjectionPort;
import com.talentgraph.ai.identity.AccountModerationPort;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.recruitment.RecruitmentModels.*;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.api.PageResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CompanyAndJobService {

    public record CompanyPatchCommand(
        long expectedRevision,
        boolean hasName,
        String name,
        boolean hasDescription,
        String description
    ) {}

    public record BrowseFilters(
        String query,
        List<UUID> skills,
        String experienceBand,
        String location,
        String employmentType,
        String cursor,
        Integer limit
    ) {}

    private record CompanyRow(UUID id, String name, String description, boolean enabled, long revision) {}

    private final JdbcTemplate db;
    private final AccountModerationPort identityPort;
    private final DiscoveryProjectionPort discovery;
    private final RecruitmentModerationPort moderationPort;
    private final KeysetCursor cursors;
    private final ObjectMapper json;

    public CompanyAndJobService(
        @Lazy JdbcTemplate db,
        AccountModerationPort identityPort,
        DiscoveryProjectionPort discovery,
        RecruitmentModerationPort moderationPort,
        KeysetCursor cursors,
        ObjectMapper json
    ) {
        this.db = db;
        this.identityPort = identityPort;
        this.discovery = discovery;
        this.moderationPort = moderationPort;
        this.cursors = cursors;
        this.json = json;
    }

    @Transactional
    public CompanyView createCompany(AuthenticatedPrincipal recruiter, String name, String description) {
        identityPort.requireLiveUnderLock(recruiter, false);
        UUID companyId = UUID.randomUUID();
        db.update(
            """
            INSERT INTO company(id, name, description, enabled, revision)
            VALUES (?, ?, ?, TRUE, 0)
            """,
            companyId,
            name,
            description
        );
        db.update(
            """
            INSERT INTO membership(company_id, account_id, active, revision)
            VALUES (?, ?, TRUE, 0)
            """,
            companyId,
            recruiter.accountId()
        );
        return new CompanyView(companyId, name, description, 0L);
    }

    @Transactional(readOnly = true)
    public CompanyPublic getPublicCompany(UUID companyId) {
        var rows = db.query(
            """
            SELECT id, name, description
            FROM company
            WHERE id = ? AND enabled = TRUE
            """,
            (rs, i) ->
                new CompanyPublic(
                    rs.getObject("id", UUID.class),
                    rs.getString("name"),
                    rs.getString("description")
                ),
            companyId
        );
        if (rows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        return rows.getFirst();
    }

    @Transactional
    public CompanyView patchCompany(
        AuthenticatedPrincipal recruiter,
        UUID companyId,
        CompanyPatchCommand cmd
    ) {
        identityPort.requireLiveUnderLock(recruiter, false);
        var current = lockCompanyAndMembership(companyId, recruiter.accountId(), true);
        if (current.revision() != cmd.expectedRevision()) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        String nextName = cmd.hasName() ? cmd.name() : current.name();
        String nextDesc = cmd.hasDescription() ? cmd.description() : current.description();
        if (Objects.equals(current.name(), nextName) && Objects.equals(current.description(), nextDesc)) {
            throw new ApiException(INVALID_VALUE, null);
        }
        long nextRevision = current.revision() + 1L;
        int updated = db.update(
            """
            UPDATE company
            SET name = ?, description = ?, revision = ?, updated_at = clock_timestamp()
            WHERE id = ? AND revision = ?
            """,
            nextName,
            nextDesc,
            nextRevision,
            companyId,
            current.revision()
        );
        if (updated != 1) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        return new CompanyView(companyId, nextName, nextDesc, nextRevision);
    }

    @Transactional(readOnly = true)
    public PageResponse<CompanyView> listMyCompanies(
        AuthenticatedPrincipal recruiter,
        String cursor,
        Integer rawLimit
    ) {
        int limit = PageResponse.parseLimit(rawLimit);
        String scope = "RECRUITER:" + recruiter.accountId();
        String route = "/api/v1/me/companies";
        String filtersHash = KeysetCursor.sha256Hex("active");
        String afterKey = cursors.decode(cursor, scope, route, filtersHash, "id:asc", "v1");
        UUID afterId = afterKey == null ? null : parseCursorUuid(afterKey);

        List<CompanyView> rows;
        if (afterId == null) {
            rows = db.query(
                """
                SELECT c.id, c.name, c.description, c.revision
                FROM company c
                JOIN membership m ON m.company_id = c.id
                WHERE m.account_id = ? AND m.active = TRUE AND c.enabled = TRUE
                ORDER BY c.id ASC
                LIMIT ?
                """,
                this::mapCompanyView,
                recruiter.accountId(),
                limit + 1
            );
        } else {
            rows = db.query(
                """
                SELECT c.id, c.name, c.description, c.revision
                FROM company c
                JOIN membership m ON m.company_id = c.id
                WHERE m.account_id = ? AND m.active = TRUE AND c.enabled = TRUE AND c.id > ?
                ORDER BY c.id ASC
                LIMIT ?
                """,
                this::mapCompanyView,
                recruiter.accountId(),
                afterId,
                limit + 1
            );
        }
        boolean hasMore = rows.size() > limit;
        var pageItems = hasMore ? rows.subList(0, limit) : rows;
        String nextCursor = hasMore
            ? cursors.encode(
                scope,
                route,
                filtersHash,
                "id:asc",
                "v1",
                pageItems.getLast().companyId().toString()
            )
            : null;
        return new PageResponse<>(pageItems, new PageResponse.PageMeta(limit, hasMore, nextCursor));
    }

    @Transactional
    public JobView createJob(AuthenticatedPrincipal recruiter, UUID companyId, JobInput input) {
        identityPort.requireLiveUnderLock(recruiter, false);
        lockCompanyAndMembership(companyId, recruiter.accountId(), false);
        UUID jobId = UUID.randomUUID();
        String reqJson = writeRequirementsJson(input.requirements());
        db.update(
            """
            INSERT INTO job(
                id, company_id, title, description, requirements_text, requirements,
                location, employment_type, experience_band, state,
                content_revision, row_revision, cleared_content_revision)
            VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, 'DRAFT', 1, 0, NULL)
            """,
            jobId,
            companyId,
            input.title(),
            input.description(),
            input.requirementsText(),
            reqJson,
            input.location(),
            input.employmentType(),
            input.experienceBand()
        );
        return new JobView(
            jobId,
            companyId,
            input.title(),
            input.description(),
            input.requirementsText(),
            input.requirements(),
            input.location(),
            input.employmentType(),
            input.experienceBand(),
            "DRAFT",
            0L,
            1L,
            null,
            null,
            null
        );
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<JobView> listCompanyJobs(
        AuthenticatedPrincipal recruiter,
        UUID companyId,
        String cursor,
        Integer rawLimit
    ) {
        // Atomic REPEATABLE_READ snapshot checks active membership + enabled company and joins both in job SQL (TG19-H-3).
        requireActiveCompanyMembershipRead(companyId, recruiter.accountId());
        int limit = PageResponse.parseLimit(rawLimit);
        String scope = "COMPANY:" + recruiter.accountId() + ":" + companyId;
        String route = "/api/v1/companies/{companyId}/jobs";
        String filtersHash = KeysetCursor.sha256Hex(companyId.toString());
        String afterKey = cursors.decode(cursor, scope, route, filtersHash, "id:asc", "v1");
        UUID afterId = afterKey == null ? null : parseCursorUuid(afterKey);

        List<JobView> rows;
        if (afterId == null) {
            rows = db.query(
                """
                SELECT j.id, j.company_id, j.title, j.description, j.requirements_text, j.requirements::text AS req_json,
                       j.location, j.employment_type, j.experience_band, j.state,
                       j.row_revision, j.content_revision, j.cleared_content_revision, j.published_at, j.closed_at
                FROM job j
                JOIN company c ON c.id = j.company_id
                JOIN membership m ON m.company_id = c.id
                WHERE j.company_id = ? AND c.enabled = TRUE AND m.account_id = ? AND m.active = TRUE
                ORDER BY j.id ASC
                LIMIT ?
                """,
                moderationPort::mapJobView,
                companyId,
                recruiter.accountId(),
                limit + 1
            );
        } else {
            rows = db.query(
                """
                SELECT j.id, j.company_id, j.title, j.description, j.requirements_text, j.requirements::text AS req_json,
                       j.location, j.employment_type, j.experience_band, j.state,
                       j.row_revision, j.content_revision, j.cleared_content_revision, j.published_at, j.closed_at
                FROM job j
                JOIN company c ON c.id = j.company_id
                JOIN membership m ON m.company_id = c.id
                WHERE j.company_id = ? AND c.enabled = TRUE AND m.account_id = ? AND m.active = TRUE AND j.id > ?
                ORDER BY j.id ASC
                LIMIT ?
                """,
                moderationPort::mapJobView,
                companyId,
                recruiter.accountId(),
                afterId,
                limit + 1
            );
        }
        boolean hasMore = rows.size() > limit;
        var pageItems = hasMore ? rows.subList(0, limit) : rows;
        String nextCursor = hasMore
            ? cursors.encode(
                scope,
                route,
                filtersHash,
                "id:asc",
                "v1",
                pageItems.getLast().jobId().toString()
            )
            : null;
        return new PageResponse<>(pageItems, new PageResponse.PageMeta(limit, hasMore, nextCursor));
    }

    @Transactional(readOnly = true)
    public JobView getCompanyJob(AuthenticatedPrincipal recruiter, UUID companyId, UUID jobId) {
        // Single atomic SQL query joining enabled company and active membership (TG19-H-3).
        var rows = db.query(
            """
            SELECT j.id, j.company_id, j.title, j.description, j.requirements_text, j.requirements::text AS req_json,
                   j.location, j.employment_type, j.experience_band, j.state,
                   j.row_revision, j.content_revision, j.cleared_content_revision, j.published_at, j.closed_at
            FROM job j
            JOIN company c ON c.id = j.company_id
            JOIN membership m ON m.company_id = c.id
            WHERE j.id = ? AND j.company_id = ?
              AND c.enabled = TRUE AND m.account_id = ? AND m.active = TRUE
            """,
            moderationPort::mapJobView,
            jobId,
            companyId,
            recruiter.accountId()
        );
        if (rows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        return rows.getFirst();
    }

    @Transactional
    public JobView editJob(
        AuthenticatedPrincipal recruiter,
        UUID companyId,
        UUID jobId,
        long expectedRevision,
        JobInput input
    ) {
        identityPort.requireLiveUnderLock(recruiter, false);
        lockCompanyAndMembership(companyId, recruiter.accountId(), false);
        var current = lockCompanyJob(companyId, jobId);
        if (current.rowRevision() != expectedRevision) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        if ("CLOSED".equals(current.state())) {
            throw new ApiException(INVALID_STATE, null);
        }
        long nextRowRevision = current.rowRevision() + 1L;
        long nextContentRevision = current.contentRevision() + 1L;
        String reqJson = writeRequirementsJson(input.requirements());
        int updated = db.update(
            """
            UPDATE job
            SET title = ?, description = ?, requirements_text = ?, requirements = ?::jsonb,
                location = ?, employment_type = ?, experience_band = ?,
                state = 'DRAFT', cleared_content_revision = NULL,
                content_revision = ?, row_revision = ?, updated_at = clock_timestamp()
            WHERE id = ? AND company_id = ? AND row_revision = ?
            """,
            input.title(),
            input.description(),
            input.requirementsText(),
            reqJson,
            input.location(),
            input.employmentType(),
            input.experienceBand(),
            nextContentRevision,
            nextRowRevision,
            jobId,
            companyId,
            expectedRevision
        );
        if (updated != 1) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        discovery.invalidateJobProjection(companyId, jobId);
        return new JobView(
            jobId,
            companyId,
            input.title(),
            input.description(),
            input.requirementsText(),
            input.requirements(),
            input.location(),
            input.employmentType(),
            input.experienceBand(),
            "DRAFT",
            nextRowRevision,
            nextContentRevision,
            null,
            current.publishedAt(),
            null
        );
    }

    @Transactional
    public JobView publishJob(
        AuthenticatedPrincipal recruiter,
        UUID companyId,
        UUID jobId,
        long expectedRevision
    ) {
        identityPort.requireLiveUnderLock(recruiter, false);
        lockCompanyAndMembership(companyId, recruiter.accountId(), false);
        var current = lockCompanyJob(companyId, jobId);
        if (current.rowRevision() != expectedRevision) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        if (
            !"DRAFT".equals(current.state()) ||
            current.clearedContentRevision() == null ||
            current.clearedContentRevision() != current.contentRevision()
        ) {
            throw new ApiException(INVALID_STATE, null);
        }
        long nextRowRevision = current.rowRevision() + 1L;
        var publishedRows = db.query(
            """
            UPDATE job
            SET state = 'PUBLISHED', published_at = clock_timestamp(),
                row_revision = ?, updated_at = clock_timestamp()
            WHERE id = ? AND company_id = ? AND row_revision = ?
            RETURNING published_at
            """,
            (rs, i) -> rs.getObject(1, OffsetDateTime.class),
            nextRowRevision,
            jobId,
            companyId,
            expectedRevision
        );
        if (publishedRows.isEmpty() || publishedRows.getFirst() == null) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        moderationPort.syncJobProjection(current);
        return new JobView(
            jobId,
            companyId,
            current.title(),
            current.description(),
            current.requirementsText(),
            current.requirements(),
            current.location(),
            current.employmentType(),
            current.experienceBand(),
            "PUBLISHED",
            nextRowRevision,
            current.contentRevision(),
            current.clearedContentRevision(),
            publishedRows.getFirst().toInstant(),
            null
        );
    }

    @Transactional
    public JobView closeJob(
        AuthenticatedPrincipal recruiter,
        UUID companyId,
        UUID jobId,
        long expectedRevision
    ) {
        identityPort.requireLiveUnderLock(recruiter, false);
        lockCompanyAndMembership(companyId, recruiter.accountId(), false);
        var current = lockCompanyJob(companyId, jobId);
        if (current.rowRevision() != expectedRevision) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        if ("CLOSED".equals(current.state())) {
            throw new ApiException(INVALID_STATE, null);
        }
        long nextRowRevision = current.rowRevision() + 1L;
        var closedRows = db.query(
            """
            UPDATE job
            SET state = 'CLOSED', closed_at = clock_timestamp(),
                row_revision = ?, updated_at = clock_timestamp()
            WHERE id = ? AND company_id = ? AND row_revision = ?
            RETURNING closed_at
            """,
            (rs, i) -> rs.getObject(1, OffsetDateTime.class),
            nextRowRevision,
            jobId,
            companyId,
            expectedRevision
        );
        if (closedRows.isEmpty() || closedRows.getFirst() == null) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        discovery.invalidateJobProjection(companyId, jobId);
        return new JobView(
            jobId,
            companyId,
            current.title(),
            current.description(),
            current.requirementsText(),
            current.requirements(),
            current.location(),
            current.employmentType(),
            current.experienceBand(),
            "CLOSED",
            nextRowRevision,
            current.contentRevision(),
            current.clearedContentRevision(),
            current.publishedAt(),
            closedRows.getFirst().toInstant()
        );
    }

    @Transactional(readOnly = true)
    public PageResponse<JobPublic> browsePublicJobs(BrowseFilters filters) {
        int limit = PageResponse.parseLimit(filters.limit());
        String skillsKey = filters
            .skills()
            .stream()
            .distinct()
            .sorted()
            .map(UUID::toString)
            .collect(Collectors.joining(","));
        String filtersHash = KeysetCursor.sha256Hex(
            (filters.query() == null ? "" : filters.query()) +
                "\n" +
                skillsKey +
                "\n" +
                (filters.experienceBand() == null ? "" : filters.experienceBand()) +
                "\n" +
                (filters.location() == null ? "" : filters.location()) +
                "\n" +
                (filters.employmentType() == null ? "" : filters.employmentType())
        );
        String scope = "PUBLIC";
        String route = "/api/v1/jobs";
        String sort = "publishedAt:desc,id:desc";
        String afterKey = cursors.decode(filters.cursor(), scope, route, filtersHash, sort, "v1");

        Instant afterPublished = null;
        UUID afterId = null;
        if (afterKey != null) {
            String[] parts = afterKey.split("\\|", -1);
            if (parts.length != 2) {
                throw new ApiException(INVALID_CURSOR, null);
            }
            try {
                afterPublished = Instant.parse(parts[0]);
                afterId = UUID.fromString(parts[1]);
            } catch (RuntimeException invalid) {
                throw new ApiException(INVALID_CURSOR, null);
            }
        }

        // Strict INNER JOIN on current-revision search_document with explicit sd.job_id IS NOT NULL for partial GIN search_job_fts (TG19-H-1).
        StringBuilder sql = new StringBuilder(
            """
            SELECT j.id, j.company_id, j.title, j.description, j.requirements_text, j.requirements::text AS req_json,
                   j.location, j.employment_type, j.experience_band, j.published_at, j.content_revision
            FROM job j
            JOIN company c ON c.id = j.company_id
            JOIN search_document sd ON sd.job_id = j.id
            WHERE c.enabled = TRUE
              AND j.state = 'PUBLISHED'
              AND j.cleared_content_revision = j.content_revision
              AND sd.job_id IS NOT NULL
              AND sd.source_revision = j.content_revision
            """
        );
        List<Object> params = new ArrayList<>();
        if (filters.query() != null) {
            sql.append(" AND sd.fts_vector @@ plainto_tsquery('simple', ?)");
            params.add(filters.query());
        }
        if (!filters.skills().isEmpty()) {
            String arrayLit =
                "{" +
                filters
                    .skills()
                    .stream()
                    .distinct()
                    .sorted()
                    .map(UUID::toString)
                    .collect(Collectors.joining(",")) +
                "}";
            sql.append(" AND sd.canonical_skill_ids @> ?::uuid[]");
            params.add(arrayLit);
        }
        if (filters.experienceBand() != null) {
            sql.append(" AND sd.experience_band = ?");
            params.add(filters.experienceBand());
        }
        if (filters.employmentType() != null) {
            sql.append(" AND sd.employment_type = ?");
            params.add(filters.employmentType());
        }
        if (filters.location() != null) {
            sql.append(" AND lower(sd.location) LIKE lower(?) ESCAPE '\\'");
            params.add(
                "%" + filters.location().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
            );
        }
        if (afterPublished != null) {
            // Row-value tuple predicate aligned with job_published_page (published_at DESC, id DESC) using UTC OffsetDateTime (TG19-M-3).
            sql.append(" AND (j.published_at, j.id) < (?, ?)");
            params.add(OffsetDateTime.ofInstant(afterPublished, ZoneOffset.UTC));
            params.add(afterId);
        }
        sql.append(" ORDER BY j.published_at DESC, j.id DESC LIMIT ?");
        params.add(limit + 1);

        try {
            var rows = db.query(sql.toString(), this::mapJobPublic, params.toArray());
            boolean hasMore = rows.size() > limit;
            var pageItems = hasMore ? rows.subList(0, limit) : rows;
            String nextCursor = hasMore
                ? cursors.encode(
                    scope,
                    route,
                    filtersHash,
                    sort,
                    "v1",
                    pageItems.getLast().publishedAt().toString() + "|" + pageItems.getLast().jobId()
                )
                : null;
            return new PageResponse<>(pageItems, new PageResponse.PageMeta(limit, hasMore, nextCursor));
        } catch (DataAccessException failure) {
            throw new ApiException(SEARCH_UNAVAILABLE, 5);
        }
    }

    @Transactional(readOnly = true)
    public JobPublic getPublicJob(UUID jobId) {
        var rows = db.query(
            """
            SELECT j.id, j.company_id, j.title, j.description, j.requirements_text, j.requirements::text AS req_json,
                   j.location, j.employment_type, j.experience_band, j.published_at, j.content_revision
            FROM job j
            JOIN company c ON c.id = j.company_id
            WHERE j.id = ?
              AND c.enabled = TRUE
              AND j.state = 'PUBLISHED'
              AND j.cleared_content_revision = j.content_revision
            """,
            this::mapJobPublic,
            jobId
        );
        if (rows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        return rows.getFirst();
    }

    private CompanyRow lockCompanyAndMembership(UUID companyId, UUID accountId, boolean exclusiveCompany) {
        // Non-locking membership pre-check prevents unjoined recruiters from inducing exclusive lock contention (TG19-L-1).
        requireActiveCompanyMembershipRead(companyId, accountId);
        String lockClause = exclusiveCompany ? "FOR UPDATE" : "FOR SHARE";
        var companyRows = db.query(
            """
                SELECT id, name, description, enabled, revision
                FROM company
                WHERE id = ?
                """ +
                lockClause,
            (rs, i) ->
                new CompanyRow(
                    rs.getObject("id", UUID.class),
                    rs.getString("name"),
                    rs.getString("description"),
                    rs.getBoolean("enabled"),
                    rs.getLong("revision")
                ),
            companyId
        );
        if (companyRows.isEmpty() || !companyRows.getFirst().enabled()) {
            throw new ApiException(NOT_FOUND, null);
        }
        var membershipRows = db.queryForList(
            """
            SELECT active FROM membership
            WHERE company_id = ? AND account_id = ?
            FOR SHARE
            """,
            Boolean.class,
            companyId,
            accountId
        );
        if (membershipRows.isEmpty() || !Boolean.TRUE.equals(membershipRows.getFirst())) {
            throw new ApiException(NOT_FOUND, null);
        }
        return companyRows.getFirst();
    }

    private void requireActiveCompanyMembershipRead(UUID companyId, UUID accountId) {
        var hits = db.queryForList(
            """
            SELECT c.id
            FROM company c
            JOIN membership m ON m.company_id = c.id
            WHERE c.id = ? AND c.enabled = TRUE AND m.account_id = ? AND m.active = TRUE
            """,
            UUID.class,
            companyId,
            accountId
        );
        if (hits.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
    }

    private JobView lockCompanyJob(UUID companyId, UUID jobId) {
        var rows = db.query(
            """
            SELECT id, company_id, title, description, requirements_text, requirements::text AS req_json,
                   location, employment_type, experience_band, state,
                   row_revision, content_revision, cleared_content_revision, published_at, closed_at
            FROM job
            WHERE id = ? AND company_id = ?
            FOR UPDATE
            """,
            moderationPort::mapJobView,
            jobId,
            companyId
        );
        if (rows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        return rows.getFirst();
    }

    private CompanyView mapCompanyView(ResultSet rs, int index) throws SQLException {
        return new CompanyView(
            rs.getObject("id", UUID.class),
            rs.getString("name"),
            rs.getString("description"),
            rs.getLong("revision")
        );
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
            rs.getLong("content_revision")
        );
    }

    private String writeRequirementsJson(List<JobRequirement> requirements) {
        try {
            return json.writeValueAsString(requirements);
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static UUID parseCursorUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException invalid) {
            throw new ApiException(INVALID_CURSOR, null);
        }
    }
}
