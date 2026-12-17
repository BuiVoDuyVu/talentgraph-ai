package com.talentgraph.ai.discovery;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.search")
record SearchProperties(@DefaultValue("100") int hybridPoolSize) {
    static final int DEFAULT_HYBRID_POOL_SIZE = 100;
    static final int MAX_HYBRID_POOL_SIZE = 1000;

    SearchProperties {
        if (hybridPoolSize < 1 || hybridPoolSize > MAX_HYBRID_POOL_SIZE) {
            throw new IllegalArgumentException(
                "Hybrid search pool size must be in [1, " + MAX_HYBRID_POOL_SIZE + "]"
            );
        }
    }
}
