package com.talentgraph.ai.discovery;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.search")
record SearchProperties(
    @DefaultValue("100") int hybridPoolSize,
    @DefaultValue("200") int recommendationPoolSize
) {
    static final int DEFAULT_HYBRID_POOL_SIZE = 100;
    static final int DEFAULT_RECOMMENDATION_POOL_SIZE = 200;
    static final int MAX_POOL_SIZE = 1000;

    SearchProperties {
        if (hybridPoolSize < 1 || hybridPoolSize > MAX_POOL_SIZE) {
            throw new IllegalArgumentException(
                "Hybrid search pool size must be in [1, " + MAX_POOL_SIZE + "]"
            );
        }
        if (recommendationPoolSize < 1 || recommendationPoolSize > MAX_POOL_SIZE) {
            throw new IllegalArgumentException(
                "Recommendation pool size must be in [1, " + MAX_POOL_SIZE + "]"
            );
        }
    }
}
