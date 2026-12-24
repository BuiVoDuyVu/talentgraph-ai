package com.talentgraph.ai.discovery;

import com.talentgraph.ai.discovery.cache.ScopedDiscoveryCache;
import com.talentgraph.ai.discovery.cache.SearchPageCodec.Ref;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingResponse;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader.ProfileProjection;
import com.talentgraph.ai.shared.revocation.LocalRevocationJournal;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class DiscoveryCacheSnapshot {

    private final JdbcTemplate db;
    private final ScopedDiscoveryCache cache;
    private final LocalRevocationJournal journal;

    DiscoveryCacheSnapshot(
        @Lazy JdbcTemplate db,
        ScopedDiscoveryCache cache,
        LocalRevocationJournal journal
    ) {
        this.journal = journal;
        this.db = db;
        this.cache = cache;
    }

    long sequence() {
        if (!cache.enabled()) return -1;
        Long seq = db.queryForObject("SELECT last_sequence FROM revocation_cursor WHERE id = 1", Long.class);
        if (seq == null) throw ApiException.keywordSearchUnavailable();
        return switch (journal.coverage(seq)) {
            case CURRENT -> seq;
            case OLDER_SNAPSHOT -> -1;
            case UNAVAILABLE -> throw ApiException.keywordSearchUnavailable();
        };
    }

    List<Ref> references(List<?> rows, boolean jobs) {
        List<UUID> ids = rows
            .stream()
            .map(row -> jobs ? ((JobPublic) row).jobId() : ((ProfileProjection) row).profileId())
            .toList();
        if (ids.isEmpty()) return List.of();
        String sql = jobs
            ? "SELECT job_id, source_revision FROM search_document WHERE job_id = ANY(?::uuid[])"
            : "SELECT profile_id, source_revision FROM search_document WHERE profile_id = ANY(?::uuid[])";
        Map<UUID, Long> versions = db
            .query(
                sql,
                (row, index) -> new Ref(row.getObject(1, UUID.class), row.getLong(2)),
                ids.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}"))
            )
            .stream()
            .collect(Collectors.toMap(Ref::id, Ref::revision));
        if (!versions.keySet().containsAll(ids)) return List.of();
        return ids
            .stream()
            .map(id -> new Ref(id, versions.get(id)))
            .toList();
    }

    static Optional<String> validate(String vector, String model, int dimensions) {
        if (!vector.startsWith("[") || !vector.endsWith("]")) return Optional.empty();
        String[] values = vector.substring(1, vector.length() - 1).split(",", -1);
        if (values.length != dimensions) return Optional.empty();
        float[] floats = new float[dimensions];
        try {
            for (int i = 0; i < dimensions; i++) floats[i] = Float.parseFloat(values[i]);
        } catch (NumberFormatException malformed) {
            return Optional.empty();
        }
        var response = EmbeddingResponse.success(
            floats,
            model,
            "cache",
            0,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            false,
            null
        );
        return EmbeddingVectorCodec.encode(response, model, dimensions);
    }
}
