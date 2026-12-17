package com.talentgraph.ai.discovery;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
class JdbcKeywordSearchRepository {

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
        var query = Query.select(JdbcSearchCorpus.JOB, filters, false);
        return fetch(query, filters, after, (row, index) ->
            new Hit<>(key(row), JdbcSearchCorpus.job(row, requirements))
        );
    }

    List<Hit<ProfileRow>> profiles(SearchFilters filters, Key after) {
        var query = Query.select(JdbcSearchCorpus.PROFILE, filters, false);
        return fetch(query, filters, after, (row, index) ->
            new Hit<>(key(row), JdbcSearchCorpus.profile(row))
        );
    }

    List<UUID> jobIds(SearchFilters filters, int poolSize) {
        return fetchIds(JdbcSearchCorpus.JOB, filters, poolSize);
    }

    List<UUID> profileIds(SearchFilters filters, int poolSize) {
        return fetchIds(JdbcSearchCorpus.PROFILE, filters, poolSize);
    }

    void probeJobs(SearchFilters filters) {
        fetchIds(JdbcSearchCorpus.JOB, filters, 1);
    }

    void probeProfiles(SearchFilters filters) {
        fetchIds(JdbcSearchCorpus.PROFILE, filters, 1);
    }

    Map<UUID, JobPublic> jobsByIds(List<UUID> ids) {
        return fetchByIds(JdbcSearchCorpus.JOB, ids, (row, index) -> JdbcSearchCorpus.job(row, requirements));
    }

    Map<UUID, ProfileRow> profilesByIds(List<UUID> ids) {
        return fetchByIds(JdbcSearchCorpus.PROFILE, ids, (row, index) -> JdbcSearchCorpus.profile(row));
    }

    private <T> List<Hit<T>> fetch(Query query, SearchFilters filters, Key after, RowMapper<Hit<T>> mapper) {
        JdbcSearchCorpus.appendFilters(query.sql, query.args, filters);
        query.page(filters, after);
        return jdbc.query(query.sql.toString(), mapper, query.args.toArray());
    }

    private List<UUID> fetchIds(JdbcSearchCorpus.Corpus corpus, SearchFilters filters, int limit) {
        var query = Query.select(corpus, filters, true);
        JdbcSearchCorpus.appendFilters(query.sql, query.args, filters);
        query.pool(filters, limit);
        return jdbc.query(
            query.sql.toString(),
            (row, index) -> row.getObject("id", UUID.class),
            query.args.toArray()
        );
    }

    private <T> Map<UUID, T> fetchByIds(JdbcSearchCorpus.Corpus corpus, List<UUID> ids, RowMapper<T> mapper) {
        if (ids.isEmpty()) return Map.of();
        StringBuilder sql = new StringBuilder("SELECT ")
            .append(corpus.fields())
            .append(' ')
            .append(corpus.from());
        List<Object> args = new ArrayList<>();
        JdbcSearchCorpus.appendEligibility(sql, args, corpus);
        sql.append(" AND ").append(corpus.id()).append(" = ANY(?::uuid[])");
        args.add(ids.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}")));
        Map<UUID, T> loaded = new LinkedHashMap<>();
        jdbc.query(
            sql.toString(),
            row -> {
                UUID id = row.getObject("id", UUID.class);
                loaded.put(id, mapper.mapRow(row, 0));
            },
            args.toArray()
        );
        return loaded;
    }

    private static Key key(ResultSet row) throws SQLException {
        return new Key(row.getObject("id", UUID.class), row.getBigDecimal("fts_rank"));
    }

    private static final class Query {

        private final StringBuilder sql = new StringBuilder("SELECT * FROM (SELECT ");
        private final List<Object> args = new ArrayList<>();

        static Query select(JdbcSearchCorpus.Corpus corpus, SearchFilters filters, boolean idsOnly) {
            var query = new Query();
            boolean ranked = filters.query() != null;
            String rank = ranked
                ? "ROUND(ts_rank_cd(sd.fts_vector, term.value)::numeric, 6)"
                : "NULL::numeric";
            String columns = idsOnly ? corpus.id() + " AS id" : corpus.fields();
            query.sql.append(columns).append(", ").append(rank).append(" AS fts_rank ").append(corpus.from());
            if (ranked) {
                query.sql.append(" CROSS JOIN (SELECT plainto_tsquery('simple', ?) AS value) term ");
                query.args.add(filters.query());
            }
            JdbcSearchCorpus.appendEligibility(query.sql, query.args, corpus);
            if (ranked) query.sql.append(" AND sd.fts_vector @@ term.value ");
            return query;
        }

        void page(SearchFilters filters, Key after) {
            boolean ranked = filters.query() != null;
            sql.append(") hits ");
            if (after != null) addKeyset(after, ranked);
            sql.append(ranked ? " ORDER BY fts_rank DESC, id ASC LIMIT ?" : " ORDER BY id ASC LIMIT ?");
            args.add(filters.limit() + 1);
        }

        void pool(SearchFilters filters, int limit) {
            boolean ranked = filters.query() != null;
            sql.append(") hits ");
            sql.append(ranked ? " ORDER BY fts_rank DESC, id ASC LIMIT ?" : " ORDER BY id ASC LIMIT ?");
            args.add(limit);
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
