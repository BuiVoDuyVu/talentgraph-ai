package com.talentgraph.ai.shared.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.cors")
public record AppProperties(List<String> allowedOrigins) {
    public AppProperties {
        allowedOrigins = List.copyOf(allowedOrigins);
        if (allowedOrigins.isEmpty() || allowedOrigins.stream().anyMatch(o -> o.isBlank() || o.contains("*"))) {
            throw new IllegalArgumentException("CORS requires explicit origins");
        }
    }
}
