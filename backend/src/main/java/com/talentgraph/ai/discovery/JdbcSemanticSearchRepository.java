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
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Repository
class JdbcSemanticSearchRepository {

    static final int HNSW_DIMENSIONS = 1536;
    private static final int HNSW_TIE_BUFFER = 64;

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
        PreparedSql query = buildProbeSql(corpus, filters, vector);
        enableIterativeScanIfHnsw(query.usesHnsw());
        jdbc.query(query.sql(), (row, index) -> 1, query.args().toArray());
    }

    private List<UUID> fetchIds(Corpus corpus, SearchFilters filters, VectorQuery vector, int poolSize) {
        PreparedSql query = buildPoolSql(corpus, filters, vector, poolSize);
        enableIterativeScanIfHnsw(query.usesHnsw());
        return jdbc.query(
            query.sql(),
            (row, index) -> row.getObject("id", UUID.class),
            query.args().toArray()
        );
    }

    private <T> List<Hit<T>> fetch(
        Corpus corpus,
        SearchFilters filters,
        Key after,
        VectorQuery vector,
        RowMapper<Hit<T>> mapper
    ) {
        PreparedSql query = buildPageSql(corpus, filters, after, vector);
        enableIterativeScanIfHnsw(query.usesHnsw());
        return jdbc.query(query.sql(), mapper, query.args().toArray());
    }

    private void enableIterativeScanIfHnsw(boolean usesHnsw) {
        if (usesHnsw && TransactionSynchronizationManager.isActualTransactionActive()) {
            jdbc.execute("SET LOCAL hnsw.iterative_scan = strict_order");
        }
    }

    static PreparedSql buildProbeSql(Corpus corpus, SearchFilters filters, VectorQuery vector) {
        var query = new Query(vector, false);
        if (query.hnsw) {
            query.appendHnswCandidates(corpus, filters, vector, 1);
            query.sql.append("), hits AS (").append(Query.HNSW_RANKED_HITS).append(") ");
            query.sql.append("SELECT 1 FROM hits LIMIT 1");
        } else {
            query.appendFallbackCompatible(corpus, filters, vector);
            query.sql
                .append("), hits AS (")
                .append(query.ranked ? Query.RANKED_HITS : Query.UNRANKED_HITS)
                .append(") ");
            query.sql.append("SELECT 1 FROM hits LIMIT 1");
        }
        return query.finish();
    }

    static PreparedSql buildPoolSql(Corpus corpus, SearchFilters filters, VectorQuery vector, int poolSize) {
        var query = new Query(vector, false);
        if (query.hnsw) {
            query.appendHnswCandidates(corpus, filters, vector, candidateWindow(poolSize));
            query.sql.append("), hits AS (").append(Query.HNSW_RANKED_HITS).append(") ");
            query.sql.append("SELECT id FROM hits ORDER BY cosine_distance ASC, id ASC LIMIT ?");
            query.args.add(poolSize);
        } else {
            query.appendFallbackCompatible(corpus, filters, vector);
            query.sql
                .append("), hits AS (")
                .append(query.ranked ? Query.RANKED_HITS : Query.UNRANKED_HITS)
                .append(") ");
            query.sql.append("SELECT id FROM hits ");
            query.sql.append(query.ranked ? " ORDER BY cosine_distance ASC, id ASC " : " ORDER BY id ASC ");
            query.sql.append("LIMIT ?");
            query.args.add(poolSize);
        }
        return query.finish();
    }

    static PreparedSql buildPageSql(Corpus corpus, SearchFilters filters, Key after, VectorQuery vector) {
        // Use HNSW for page 1 (after == null); keep exact non-materialized scan for keyset continuations
        // (after != null) so randomized HNSW graph walks cannot skip tied rows across pages.
        var query = new Query(vector, after != null);
        int fetchLimit = filters.limit() + 1;
        if (query.hnsw) {
            query.appendHnswCandidates(corpus, filters, vector, candidateWindow(fetchLimit));
            query.sql.append("), hits AS (").append(Query.HNSW_RANKED_HITS).append(") ");
            query.sql.append(", page AS (SELECT * FROM hits ORDER BY cosine_distance ASC, id ASC LIMIT ?) ");
            query.args.add(fetchLimit);
            query.selectFields(corpus);
        } else {
            query.appendFallbackCompatible(corpus, filters, vector);
            query.sql
                .append("), hits AS (")
                .append(query.ranked ? Query.RANKED_HITS : Query.UNRANKED_HITS)
                .append(") ");
            query.sql.append(", page AS (SELECT * FROM hits ");
            if (after != null) {
                query.addKeyset(after);
            }
            query.sql.append(query.ranked ? " ORDER BY cosine_distance ASC, id ASC " : " ORDER BY id ASC ");
            query.sql.append("LIMIT ?) ");
            query.args.add(fetchLimit);
            query.selectFields(corpus);
        }
        return query.finish();
    }

    private static int candidateWindow(int requested) {
        long expanded = Math.max((long) requested * 4L, (long) requested + HNSW_TIE_BUFFER);
        return (int) Math.min(expanded, 2000L);
    }

    private static Key key(ResultSet row) throws SQLException {
        return new Key(row.getObject("id", UUID.class), row.getBigDecimal("cosine_distance"));
    }

    record VectorQuery(String modelSpace, int dimensions, String encoded) {}

    record PreparedSql(String sql, List<Object> args, boolean usesHnsw) {}

    private static final class Query {

        private static final String HNSW_DISTANCE_EXPR = "((e.vec::vector(1536)) <=> ?::vector(1536))";
        // V4 CHECK constraints already guarantee vector_dims(vec) = dimensions and vector_norm(vec) > 0.
        // Driving from embedding e with JOIN LATERAL (... LIMIT 1) lets PostgreSQL's planner stream
        // directly from embedding_vec_hnsw_1536 without 4-table join cardinality underestimation.
        private static final String HNSW_EMBEDDING_FILTER =
            " WHERE e.dimensions = 1536 AND e.model_version = ? ";
        private static final String FALLBACK_COMPATIBILITY = """
             AND e.model_version = ? AND e.dimensions = ? AND e.content_hash = sd.content_hash
             AND vector_dims(e.vec) = ? AND vector_norm(e.vec) > 0
             AND (e.vec <=> e.vec) > '-Infinity'::float8 AND (e.vec <=> e.vec) < 'Infinity'::float8
            """;
        private static final String FALLBACK_DISTANCE = """
            , CASE WHEN vector_dims(e.vec) = vector_dims(q.vec) THEN e.vec <=> q.vec END AS raw_distance
            """;
        private static final String HNSW_RANKED_HITS = """
            SELECT id, ROUND(GREATEST(0.0, LEAST(2.0, raw_distance))::numeric, 6) AS cosine_distance
            FROM compatible
            WHERE raw_distance > '-Infinity'::float8 AND raw_distance < 'Infinity'::float8
              AND self_distance > '-Infinity'::float8 AND self_distance < 'Infinity'::float8
            """;
        private static final String RANKED_HITS = """
            SELECT id, ROUND(GREATEST(0.0, LEAST(2.0, raw_distance))::numeric, 6) AS cosine_distance
            FROM compatible WHERE raw_distance > '-Infinity'::float8 AND raw_distance < 'Infinity'::float8
            """;
        private static final String UNRANKED_HITS =
            "SELECT id, NULL::numeric AS cosine_distance FROM compatible";

        private final StringBuilder sql = new StringBuilder("WITH compatible AS (SELECT ");
        private final List<Object> args = new ArrayList<>();
        private final boolean ranked;
        private final boolean hnsw;

        Query(VectorQuery vector, boolean hasCursor) {
            this.ranked = vector.encoded() != null;
            this.hnsw = this.ranked && !hasCursor && vector.dimensions() == HNSW_DIMENSIONS;
        }

        void appendHnswCandidates(
            Corpus corpus,
            SearchFilters filters,
            VectorQuery vector,
            int candidateLimit
        ) {
            sql
                .append("elig.id AS id, ")
                .append(HNSW_DISTANCE_EXPR)
                .append(" AS raw_distance, (e.vec <=> e.vec) AS self_distance ")
                .append("FROM embedding e JOIN LATERAL (SELECT ")
                .append(corpus.id())
                .append(" AS id ")
                .append(corpus.from());
            args.add(vector.encoded());
            JdbcSearchCorpus.appendEligibility(sql, args, corpus);
            sql.append(" AND sd.id = e.document_id AND sd.content_hash = e.content_hash ");
            JdbcSearchCorpus.appendFilters(sql, args, filters);
            sql.append(" LIMIT 1) elig ON TRUE ").append(HNSW_EMBEDDING_FILTER);
            args.add(vector.modelSpace());
            sql.append(" ORDER BY ").append(HNSW_DISTANCE_EXPR).append(" ASC LIMIT ?");
            args.add(vector.encoded());
            args.add(candidateLimit);
        }

        void appendFallbackCompatible(Corpus corpus, SearchFilters filters, VectorQuery vector) {
            sql.append(corpus.id()).append(" AS id ");
            if (ranked) {
                sql.append(FALLBACK_DISTANCE);
            }
            sql.append(corpus.from()).append(" JOIN embedding e ON e.document_id = sd.id ");
            if (ranked) {
                sql.append(" CROSS JOIN (SELECT ?::vector AS vec) q ");
                args.add(vector.encoded());
            }
            JdbcSearchCorpus.appendEligibility(sql, args, corpus);
            sql.append(FALLBACK_COMPATIBILITY);
            args.add(vector.modelSpace());
            args.add(vector.dimensions());
            args.add(vector.dimensions());
            JdbcSearchCorpus.appendFilters(sql, args, filters);
        }

        void addKeyset(Key after) {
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

        PreparedSql finish() {
            return new PreparedSql(sql.toString(), List.copyOf(args), hnsw);
        }
    }
}
