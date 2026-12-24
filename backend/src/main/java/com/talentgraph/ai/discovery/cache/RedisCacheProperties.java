package com.talentgraph.ai.discovery.cache;

import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.cache.redis")
public record RedisCacheProperties(
    boolean enabled,
    String host,
    int port,
    int timeoutMs,
    int queryEmbeddingTtlSeconds,
    int documentEmbeddingTtlSeconds,
    int searchResultTtlSeconds,
    int maxEntryBytes
) {
    public RedisCacheProperties {
        if (
            host == null || !host.matches("[A-Za-z0-9][A-Za-z0-9.-]{0,252}")
        ) throw new IllegalArgumentException("Invalid cache host");
        bound(port, 1, 65535);
        bound(timeoutMs, 50, 5000);
        bound(queryEmbeddingTtlSeconds, 10, 900);
        bound(documentEmbeddingTtlSeconds, 10, 900);
        bound(searchResultTtlSeconds, 5, 900);
        bound(maxEntryBytes, 1024, 65536);
    }

    private static void bound(int v, int min, int max) {
        if (v < min || v > max) throw new IllegalArgumentException("Invalid cache bounds");
    }

    static String credential(String value) {
        if (
            value == null ||
            value.isBlank() ||
            value.equalsIgnoreCase("guest") ||
            value.toLowerCase(Locale.ROOT).startsWith("change_me_") ||
            value.codePoints().anyMatch(RedisCacheProperties::unsafe)
        ) throw new IllegalArgumentException("Invalid cache credential");
        return value;
    }

    private static boolean unsafe(int point) {
        return switch (Character.getType(point)) {
            case Character.CONTROL, Character.FORMAT, Character.SURROGATE -> true;
            default -> Character.isWhitespace(point) || Character.isSpaceChar(point);
        };
    }
}
