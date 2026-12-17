package com.talentgraph.ai.discovery;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.embedding")
record EmbeddingProperties(
    @DefaultValue("true") boolean schedulerEnabled,
    @DefaultValue("5000") long pollIntervalMs,
    @DefaultValue("10") int batchSize
) {
    EmbeddingProperties {
        if (pollIntervalMs < 500) throw new IllegalArgumentException(
            "Embedding poll interval must be at least 500 ms"
        );
        if (batchSize < 1 || batchSize > 50) throw new IllegalArgumentException(
            "Embedding batch size must be in [1, 50]"
        );
    }
}
