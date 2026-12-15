package com.talentgraph.ai.discovery;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
class JdbcKeywordSearchRepository {

    private static final String JOB_FIELDS = """
        j.id, j.company_id, j.title, j.description, j.requirements_text, j.requirements,
        j.location, j.employment_type, j.experience_band, j.published_at, j.content_revision
        """;
    private static final String JOB_FROM = """
        FROM job j JOIN company c ON c.id = j.company_id JOIN search_document sd ON sd.job_id = j.id
        """;
    private static final String JOB_ELIGIBILITY = """
        c.enabled AND j.state = 'PUBLISHED' AND j.cleared_content_revision = j.content_revision
        AND sd.job_id IS NOT NULL AND sd.source_revision = j.content_revision
        """;
    private static final String PROFILE_FIELDS = "p.id, p.headline, p.location, p.experience_band";
    private static final String PROFILE_FROM = """
        FROM profile p JOIN account a ON a.id = p.account_id JOIN search_document sd ON sd.profile_id = p.id
        """;
    private static final String PROFILE_ELIGIBILITY = """
        p.revoked_at IS NULL AND p.synthetic_fixture AND p.fixture_provenance_hash IS NOT NULL
        AND p.discovery_opt_in AND a.role = 'CANDIDATE' AND a.enabled
        AND sd.profile_id IS NOT NULL AND sd.source_revision = p.revision
        """;

    private final JdbcTemplate jdbc;
    private final ObjectReader requirements;

    JdbcKeywordSearchRepository(@Lazy JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.requirements = mapper.readerForListOf(JobPublic.Requirement.class);
    }

    record Key(UUID id, BigDecimal rank) {}

    record Hit<T>(Key key, T value) {}

    record ProfileRow(UUID id, String headline, String location, String experienceBand) {}

    boolean hasLiveProfile(UUID accountId) {
        return Boolean.TRUE.equals(
            jdbc.queryForObject(
                """
                SELECT EXISTS (SELECT 1 FROM profile WHERE account_id = ? AND revoked_at IS NULL)
                """,
                Boolean.class,
                accountId
            )
        );
    }

    List<Hit<JobPublic>> jobs(SearchFilters filters, Key after) {
        var query = Query.select(JOB_FIELDS, JOB_FROM, JOB_ELIGIBILITY, filters);
        return fetch(query, filters, after, (row, index) -> new Hit<>(key(row), job(row)));
    }

    List<Hit<ProfileRow>> profiles(SearchFilters filters, Key after) {
        var query = Query.select(PROFILE_FIELDS, PROFILE_FROM, PROFILE_ELIGIBILITY, filters);
        return fetch(query, filters, after, (row, index) ->
            new Hit<>(
                key(row),
                new ProfileRow(
                    row.getObject("id", UUID.class),
                    row.getString("headline"),
                    row.getString("location"),
                    row.getString("experience_band")
                )
            )
        );
    }

    private <T> List<Hit<T>> fetch(Query query, SearchFilters filters, Key after, RowMapper<Hit<T>> mapper) {
        query.filters(filters);
        query.page(filters, after);
        return jdbc.query(query.sql.toString(), mapper, query.args.toArray());
    }

    private JobPublic job(ResultSet row) throws SQLException {
        try {
            return new JobPublic(
                row.getObject("id", UUID.class),
                row.getObject("company_id", UUID.class),
                row.getString("title"),
                row.getString("description"),
                row.getString("requirements_text"),
                requirements.readValue(row.getString("requirements")),
                row.getString("location"),
                row.getString("employment_type"),
                row.getString("experience_band"),
                row.getObject("published_at", OffsetDateTime.class).toInstant(),
                row.getLong("content_revision")
            );
        } catch (JsonProcessingException invalid) {
            throw new DataRetrievalFailureException("Stored job requirements are unavailable");
        }
    }

    private static Key key(ResultSet row) throws SQLException {
        return new Key(row.getObject("id", UUID.class), row.getBigDecimal("fts_rank"));
    }

    private static final class Query {

        private final StringBuilder sql = new StringBuilder("SELECT * FROM (SELECT ");
        private final List<Object> args = new ArrayList<>();

        static Query select(String fields, String tables, String eligibility, SearchFilters filters) {
            var query = new Query();
            boolean ranked = filters.query() != null;
            String rank = ranked
                ? "ROUND(ts_rank_cd(sd.fts_vector, term.value)::numeric, 6)"
                : "NULL::numeric";
            query.sql.append(fields).append(", ").append(rank).append(" AS fts_rank ").append(tables);
            if (ranked) {
                query.sql.append(" CROSS JOIN (SELECT plainto_tsquery('simple', ?) AS value) term ");
                query.args.add(filters.query());
            }
            query.sql.append(" WHERE ").append(eligibility);
            query.predicate(" AND sd.projection_version = ? ", DiscoveryProjectionPort.PROJECTION_VERSION);
            if (ranked) query.sql.append(" AND sd.fts_vector @@ term.value ");
            return query;
        }

        void filters(SearchFilters filters) {
            if (!filters.skills().isEmpty()) {
                predicate(" AND sd.canonical_skill_ids @> ?::uuid[] ", filters.skillArray());
            }
            predicate(" AND sd.experience_band = ? ", filters.experienceBand());
            predicate(" AND sd.employment_type = ? ", filters.employmentType());
            if (filters.location() != null) {
                predicate(
                    " AND lower(sd.location) LIKE lower(?) ESCAPE '\\' ",
                    SearchFilters.likeSubstring(filters.location())
                );
            }
        }

        private void predicate(String condition, String value) {
            if (value == null) return;
            sql.append(condition);
            args.add(value);
        }

        void page(SearchFilters filters, Key after) {
            boolean ranked = filters.query() != null;
            sql.append(") hits ");
            if (after != null) addKeyset(after, ranked);
            sql.append(ranked ? " ORDER BY fts_rank DESC, id ASC LIMIT ?" : " ORDER BY id ASC LIMIT ?");
            args.add(filters.limit() + 1);
        }

        private void addKeyset(Key after, boolean ranked) {
            if (ranked) {
                sql.append(" WHERE fts_rank < ? OR (fts_rank = ? AND id > ?) ");
                args.add(after.rank());
                args.add(after.rank());
            } else {
                sql.append(" WHERE id > ? ");
            }
            args.add(after.id());
        }
    }
}
