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
}
