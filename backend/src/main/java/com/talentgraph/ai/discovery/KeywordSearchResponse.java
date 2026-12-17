package com.talentgraph.ai.discovery;

import com.talentgraph.ai.shared.api.PageResponse.PageMeta;
import java.util.List;

record KeywordSearchResponse<T>(
    String retrievalMode,
    boolean degraded,
    String degradedReason,
    String scoringVersion,
    String modelVersion,
    List<T> items,
    PageMeta page
) {
    static <T> KeywordSearchResponse<T> from(SearchFilters filters, List<T> items, String nextCursor) {
        boolean fallback = !"KEYWORD_ONLY".equals(filters.mode());
        return new KeywordSearchResponse<>(
            fallback ? "KEYWORD_FALLBACK" : "KEYWORD_ONLY",
            fallback,
            fallback ? "SEMANTIC_UNAVAILABLE" : null,
            "keyword-fts-1",
            null,
            items,
            new PageMeta(filters.limit(), nextCursor != null, nextCursor)
        );
    }

    static <T> KeywordSearchResponse<T> semantic(
        SearchFilters filters,
        String modelSpace,
        List<T> items,
        String nextCursor
    ) {
        return new KeywordSearchResponse<>(
            "SEMANTIC_ONLY",
            false,
            null,
            "semantic-cosine-1",
            modelSpace,
            items,
            new PageMeta(filters.limit(), nextCursor != null, nextCursor)
        );
    }

    static <T> KeywordSearchResponse<T> hybrid(
        SearchFilters filters,
        String modelSpace,
        List<T> items,
        String nextCursor
    ) {
        return new KeywordSearchResponse<>(
            "HYBRID",
            false,
            null,
            "hybrid-rrf-1",
            modelSpace,
            items,
            new PageMeta(filters.limit(), nextCursor != null, nextCursor)
        );
    }
}
