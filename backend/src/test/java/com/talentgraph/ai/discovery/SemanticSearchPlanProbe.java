package com.talentgraph.ai.discovery;

import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Hit;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Key;
import com.talentgraph.ai.discovery.JdbcSemanticSearchRepository.PreparedSql;
import com.talentgraph.ai.discovery.JdbcSemanticSearchRepository.VectorQuery;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Test-only bridge in package {@code com.talentgraph.ai.discovery} allowing PostgreSQL integration tests
 * to inspect exact SQL plans and exercise {@link JdbcSemanticSearchRepository} without widening production visibility.
 */
public final class SemanticSearchPlanProbe {

    private SemanticSearchPlanProbe() {}

    public record SqlPlanInput(String sql, List<Object> args, boolean usesHnsw) {}

    public record JobHit(UUID id, BigDecimal distance) {}

    public static SqlPlanInput jobPoolSql(
        String modelSpace,
        int dimensions,
        String encodedVector,
        int poolSize
    ) {
        SearchFilters filters = new SearchFilters(20, null, "q", List.of(), null, null, null, "HYBRID");
        PreparedSql built = JdbcSemanticSearchRepository.buildPoolSql(
            JdbcSearchCorpus.JOB,
            filters,
            new VectorQuery(modelSpace, dimensions, encodedVector),
            poolSize
        );
        return new SqlPlanInput(built.sql(), built.args(), built.usesHnsw());
    }

    public static SqlPlanInput jobPageSql(
        String modelSpace,
        int dimensions,
        String encodedVector,
        int limit,
        UUID afterId,
        BigDecimal afterDistance
    ) {
        SearchFilters filters = new SearchFilters(
            limit,
            null,
            "q",
            List.of(),
            null,
            null,
            null,
            "SEMANTIC_ONLY"
        );
        Key after = afterId == null ? null : new Key(afterId, afterDistance);
        PreparedSql built = JdbcSemanticSearchRepository.buildPageSql(
            JdbcSearchCorpus.JOB,
            filters,
            after,
            new VectorQuery(modelSpace, dimensions, encodedVector)
        );
        return new SqlPlanInput(built.sql(), built.args(), built.usesHnsw());
    }

    public static List<JobHit> fetchJobPage(
        Object repositoryBean,
        String modelSpace,
        int dimensions,
        String encodedVector,
        int limit,
        UUID afterId,
        BigDecimal afterDistance
    ) {
        JdbcSemanticSearchRepository repo = (JdbcSemanticSearchRepository) repositoryBean;
        SearchFilters filters = new SearchFilters(
            limit,
            null,
            "q",
            List.of(),
            null,
            null,
            null,
            "SEMANTIC_ONLY"
        );
        Key after = afterId == null ? null : new Key(afterId, afterDistance);
        List<Hit<JobPublic>> hits = repo.jobs(filters, after, modelSpace, dimensions, encodedVector);
        return hits
            .stream()
            .map(h -> new JobHit(h.key().id(), h.key().rank()))
            .toList();
    }

    public static List<UUID> fetchJobPool(
        Object repositoryBean,
        String modelSpace,
        int dimensions,
        String encodedVector,
        int poolSize
    ) {
        JdbcSemanticSearchRepository repo = (JdbcSemanticSearchRepository) repositoryBean;
        SearchFilters filters = new SearchFilters(20, null, "q", List.of(), null, null, null, "HYBRID");
        return repo.jobIds(filters, modelSpace, dimensions, encodedVector, poolSize);
    }
}
