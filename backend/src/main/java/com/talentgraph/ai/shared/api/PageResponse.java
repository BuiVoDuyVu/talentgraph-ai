package com.talentgraph.ai.shared.api;

import java.util.List;

public record PageResponse<T>(List<T> items, PageMeta page) {
    public record PageMeta(int limit, boolean hasMore, String nextCursor) {}

    public static int parseLimit(Integer raw) {
        if (raw == null) {
            return 20;
        }
        if (raw < 1 || raw > 100) {
            throw ApiException.invalidField("limit");
        }
        return raw;
    }
}
