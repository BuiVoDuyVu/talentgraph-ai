package com.talentgraph.ai.discovery;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
        var query = Query.select(JdbcSearchCorpus.JOB, filters);
        return fetch(query, filters, after, (row, index) ->
            new Hit<>(key(row), JdbcSearchCorpus.job(row, requirements))
        );
    }

    List<Hit<ProfileRow>> profiles(SearchFilters filters, Key after) {
        var query = Query.select(JdbcSearchCorpus.PROFILE, filters);
        return fetch(query, filters, after, (row, index) ->
            new Hit<>(key(row), JdbcSearchCorpus.profile(row))
        );
    }

    private <T> List<Hit<T>> fetch(Query query, SearchFilters filters, Key after, RowMapper<Hit<T>> mapper) {
        JdbcSearchCorpus.appendFilters(query.sql, query.args, filters);
        query.page(filters, after);
        return jdbc.query(query.sql.toString(), mapper, query.args.toArray());
    }

    private static Key key(ResultSet row) throws SQLException {
        return new Key(row.getObject("id", UUID.class), row.getBigDecimal("fts_rank"));
    }

    private static final class Query {

        private final StringBuilder sql = new StringBuilder("SELECT * FROM (SELECT ");
        private final List<Object> args = new ArrayList<>();

        static Query select(JdbcSearchCorpus.Corpus corpus, SearchFilters filters) {
            var query = new Query();
            boolean ranked = filters.query() != null;
            String rank = ranked
                ? "ROUND(ts_rank_cd(sd.fts_vector, term.value)::numeric, 6)"
                : "NULL::numeric";
            query.sql
                .append(corpus.fields())
                .append(", ")
                .append(rank)
                .append(" AS fts_rank ")
                .append(corpus.from());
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
