package com.talentgraph.ai.discovery;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Key;
import com.talentgraph.ai.discovery.JdbcSemanticSearchRepository.VectorQuery;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JdbcSemanticSearchRepositoryTest {

    private static final String MODEL = "mock:hash-1536:v1:1536";
    private static final String VECTOR = "[1,0]";

    @Test
    void hnswPoolAndPageSqlAvoidMaterializedCteAndUseIndexedVectorExpression() {
        SearchFilters filters = new SearchFilters(10, null, "java", List.of(), null, null, null, "HYBRID");
        var pool = JdbcSemanticSearchRepository.buildPoolSql(
            JdbcSearchCorpus.JOB,
            filters,
            new VectorQuery(MODEL, 1536, VECTOR),
            50
        );
        assertThat(pool.usesHnsw()).isTrue();
        assertThat(pool.sql()).doesNotContain("AS MATERIALIZED").doesNotContain("CROSS JOIN");
        assertThat(pool.sql())
            .contains("e.dimensions = 1536")
            .contains("((e.vec::vector(1536)) <=> ?::vector(1536))")
            .contains("ORDER BY ((e.vec::vector(1536)) <=> ?::vector(1536)) ASC LIMIT ?");

        var page1 = JdbcSemanticSearchRepository.buildPageSql(
            JdbcSearchCorpus.JOB,
            filters,
            null,
            new VectorQuery(MODEL, 1536, VECTOR)
        );
        assertThat(page1.usesHnsw()).isTrue();
        assertThat(page1.sql())
            .doesNotContain("AS MATERIALIZED")
            .contains("ORDER BY ((e.vec::vector(1536)) <=> ?::vector(1536)) ASC LIMIT ?");
    }

    @Test
    void keysetContinuationUsesDeterministicExactNonMaterializedScan() {
        SearchFilters filters = new SearchFilters(
            3,
            null,
            "java",
            List.of(),
            null,
            null,
            null,
            "SEMANTIC_ONLY"
        );
        UUID cursorId = UUID.fromString("32000000-0000-4000-8000-000000000001");
        BigDecimal rank = new BigDecimal("1.000000");
        var page2 = JdbcSemanticSearchRepository.buildPageSql(
            JdbcSearchCorpus.JOB,
            filters,
            new Key(cursorId, rank),
            new VectorQuery(MODEL, 1536, VECTOR)
        );
        assertThat(page2.usesHnsw()).isFalse();
        assertThat(page2.sql())
            .doesNotContain("AS MATERIALIZED")
            .contains("WHERE cosine_distance > ? OR (cosine_distance = ? AND id > ?)");
        assertThat(page2.args()).contains(rank, cursorId);
    }

    @Test
    void non1536AndQuerylessQueriesUseNonHnswPathWithoutMaterializedCte() {
        SearchFilters filters = new SearchFilters(
            5,
            null,
            "java",
            List.of(),
            null,
            null,
            null,
            "SEMANTIC_ONLY"
        );
        var otherDims = JdbcSemanticSearchRepository.buildPageSql(
            JdbcSearchCorpus.PROFILE,
            filters,
            null,
            new VectorQuery("mock:small:v1:256", 256, VECTOR)
        );
        assertThat(otherDims.usesHnsw()).isFalse();
        assertThat(otherDims.sql())
            .doesNotContain("AS MATERIALIZED")
            .contains("CASE WHEN vector_dims(e.vec) = vector_dims(q.vec)");

        var queryless = JdbcSemanticSearchRepository.buildPageSql(
            JdbcSearchCorpus.JOB,
            filters,
            null,
            new VectorQuery(MODEL, 1536, null)
        );
        assertThat(queryless.usesHnsw()).isFalse();
        assertThat(queryless.sql()).doesNotContain("AS MATERIALIZED").contains("ORDER BY id ASC");
    }
}
