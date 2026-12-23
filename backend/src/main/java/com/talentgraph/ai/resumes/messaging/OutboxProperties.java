package com.talentgraph.ai.resumes.messaging;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "app.messaging.outbox")
public record OutboxProperties(
    @DefaultValue("true") boolean relayEnabled,
    @DefaultValue("1000") int pollIntervalMs,
    @DefaultValue("30") int leaseSeconds,
    @DefaultValue("20") int batchSize,
    @DefaultValue("5") int maxAttempts,
    @DefaultValue("1000") int baseBackoffMs,
    @DefaultValue("30000") int maxBackoffMs
) {
    public OutboxProperties {
        bound(pollIntervalMs, 50, 60000);
        bound(leaseSeconds, 5, 600);
        bound(batchSize, 1, 100);
        bound(maxAttempts, 1, 20);
        bound(baseBackoffMs, 50, 60000);
        bound(maxBackoffMs, baseBackoffMs, 300000);
    }

    private static void bound(int value, int min, int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException("Invalid outbox limits");
        }
    }

    long backoffMs(int attempts) {
        return Math.min(maxBackoffMs, ((long) baseBackoffMs) << Math.clamp(attempts - 1, 0, maxAttempts - 1));
    }
}
