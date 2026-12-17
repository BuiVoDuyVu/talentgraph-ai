package com.talentgraph.ai.discovery;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Hit;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Key;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.ProfileRow;
import com.talentgraph.ai.discovery.JdbcSearchCorpus.Corpus;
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
class JdbcSemanticSearchRepository {

    private final JdbcTemplate jdbc;
    private final ObjectReader requirements;

    JdbcSemanticSearchRepository(@Lazy JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.requirements = mapper.readerForListOf(JobPublic.Requirement.class);
    }

    List<Hit<JobPublic>> jobs(
        SearchFilters filters,
        Key after,
        String modelSpace,
        int dimensions,
        String encodedVector
    ) {
        return fetch(
            JdbcSearchCorpus.JOB,
            filters,
            after,
            new VectorQuery(modelSpace, dimensions, encodedVector),
            (row, index) -> new Hit<>(key(row), JdbcSearchCorpus.job(row, requirements))
        );
    }

    List<Hit<ProfileRow>> profiles(
        SearchFilters filters,
        Key after,
        String modelSpace,
        int dimensions,
        String encodedVector
    ) {
        return fetch(
            JdbcSearchCorpus.PROFILE,
            filters,
            after,
            new VectorQuery(modelSpace, dimensions, encodedVector),
            (row, index) -> new Hit<>(key(row), JdbcSearchCorpus.profile(row))
        );
    }

    void probeJobs(SearchFilters filters, String modelSpace, int dimensions, String encodedVector) {
        probe(JdbcSearchCorpus.JOB, filters, new VectorQuery(modelSpace, dimensions, encodedVector));
    }

    void probeProfiles(SearchFilters filters, String modelSpace, int dimensions, String encodedVector) {
        probe(JdbcSearchCorpus.PROFILE, filters, new VectorQuery(modelSpace, dimensions, encodedVector));
    }

    List<UUID> jobIds(
        SearchFilters filters,
        String modelSpace,
        int dimensions,
        String encodedVector,
        int poolSize
    ) {
        return fetchIds(
            JdbcSearchCorpus.JOB,
            filters,
            new VectorQuery(modelSpace, dimensions, encodedVector),
            poolSize
        );
    }

    List<UUID> profileIds(
        SearchFilters filters,
        String modelSpace,
        int dimensions,
        String encodedVector,
        int poolSize
    ) {
        return fetchIds(
            JdbcSearchCorpus.PROFILE,
            filters,
            new VectorQuery(modelSpace, dimensions, encodedVector),
            poolSize
        );
    }

    private void probe(Corpus corpus, SearchFilters filters, VectorQuery vector) {
        var query = new Query(vector.encoded() != null);
        query.selectCompatible(corpus, filters, vector);
        query.addProbe();
        jdbc.query(query.sql.toString(), (row, index) -> 1, query.args.toArray());
    }

    private List<UUID> fetchIds(Corpus corpus, SearchFilters filters, VectorQuery vector, int poolSize) {
        var query = new Query(vector.encoded() != null);
        query.selectCompatible(corpus, filters, vector);
        query.addPool(poolSize);
        return jdbc.query(
            query.sql.toString(),
            (row, index) -> row.getObject("id", UUID.class),
            query.args.toArray()
        );
    }

    private <T> List<Hit<T>> fetch(
        Corpus corpus,
        SearchFilters filters,
        Key after,
        VectorQuery vector,
        RowMapper<Hit<T>> mapper
    ) {
        var query = new Query(vector.encoded() != null);
        query.selectCompatible(corpus, filters, vector);
        query.addPage(filters.limit(), after);
        query.selectFields(corpus);
        return jdbc.query(query.sql.toString(), mapper, query.args.toArray());
    }

    private static Key key(ResultSet row) throws SQLException {
        return new Key(row.getObject("id", UUID.class), row.getBigDecimal("cosine_distance"));
    }

    private record VectorQuery(String modelSpace, int dimensions, String encoded) {}

    private static final class Query {

        private static final String COMPATIBILITY = """
             AND e.model_version = ? AND e.dimensions = ? AND e.content_hash = sd.content_hash
             AND vector_dims(e.vec) = ? AND vector_norm(e.vec) > 0
             AND (e.vec <=> e.vec) > '-Infinity'::float8 AND (e.vec <=> e.vec) < 'Infinity'::float8
            """;
        private static final String DISTANCE = """
            , CASE WHEN vector_dims(e.vec) = vector_dims(q.vec) THEN e.vec <=> q.vec END AS raw_distance
            """;
        private static final String RANKED_HITS = """
            SELECT id, ROUND(GREATEST(0.0, LEAST(2.0, raw_distance))::numeric, 6) AS cosine_distance
            FROM compatible WHERE raw_distance > '-Infinity'::float8 AND raw_distance < 'Infinity'::float8
            """;
        private static final String UNRANKED_HITS =
            "SELECT id, NULL::numeric AS cosine_distance FROM compatible";

        private final StringBuilder sql = new StringBuilder("WITH compatible AS MATERIALIZED (SELECT ");
        private final List<Object> args = new ArrayList<>();
        private final boolean ranked;

        Query(boolean ranked) {
            this.ranked = ranked;
        }

        void selectCompatible(Corpus corpus, SearchFilters filters, VectorQuery vector) {
            sql.append(corpus.id()).append(' ');
            // CASE protects the operator even if the planner moves expressions ahead of the dimension filter.
            if (ranked) sql.append(DISTANCE);
            sql.append(corpus.from()).append(" JOIN embedding e ON e.document_id = sd.id ");
            if (ranked) {
                sql.append(" CROSS JOIN (SELECT ?::vector AS vec) q ");
                args.add(vector.encoded());
            }
            JdbcSearchCorpus.appendEligibility(sql, args, corpus);
            sql.append(COMPATIBILITY);
            args.add(vector.modelSpace());
            args.add(vector.dimensions());
            args.add(vector.dimensions());
            JdbcSearchCorpus.appendFilters(sql, args, filters);
        }

        void addProbe() {
            sql.append("), hits AS (").append(ranked ? RANKED_HITS : UNRANKED_HITS).append(") ");
            sql.append("SELECT 1 FROM hits LIMIT 1");
        }

        void addPool(int poolSize) {
            sql.append("), hits AS (").append(ranked ? RANKED_HITS : UNRANKED_HITS).append(") ");
            sql.append("SELECT id FROM hits ");
            sql.append(ranked ? " ORDER BY cosine_distance ASC, id ASC " : " ORDER BY id ASC ");
            sql.append("LIMIT ?");
            args.add(poolSize);
        }

        void addPage(int limit, Key after) {
            sql.append("), hits AS (").append(ranked ? RANKED_HITS : UNRANKED_HITS).append(") ");
            sql.append(", page AS (SELECT * FROM hits ");
            if (after != null) addKeyset(after);
            sql.append(ranked ? " ORDER BY cosine_distance ASC, id ASC " : " ORDER BY id ASC ");
            sql.append("LIMIT ?) ");
            args.add(limit + 1);
        }

        private void addKeyset(Key after) {
            if (ranked) {
                sql.append(" WHERE cosine_distance > ? OR (cosine_distance = ? AND id > ?) ");
                args.add(after.rank());
                args.add(after.rank());
            } else {
                sql.append(" WHERE id > ? ");
            }
            args.add(after.id());
        }

        void selectFields(Corpus corpus) {
            sql.append("SELECT ").append(corpus.fields()).append(", page.cosine_distance FROM page JOIN ");
            sql.append(corpus.table()).append(" ON ").append(corpus.id()).append(" = page.id ");
            sql.append(ranked ? " ORDER BY page.cosine_distance ASC, page.id ASC" : " ORDER BY page.id ASC");
        }
    }
}
