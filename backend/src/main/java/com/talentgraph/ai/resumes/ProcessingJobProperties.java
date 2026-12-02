package com.talentgraph.ai.resumes;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Validated runtime bounds for the persistent PostgreSQL-backed resume processing worker
 * (TG-007 / TG-025: 120s DB-clock lease, 5s poll interval, max 3 attempts, bounded batch per slot).
 */
@ConfigurationProperties(prefix = "app.processing")
public record ProcessingJobProperties(
        @DefaultValue("true") boolean schedulerEnabled,
        @DefaultValue("5000") long pollIntervalMs,
        @DefaultValue("120") int leaseSeconds,
        @DefaultValue("3") int maxAttempts,
        @DefaultValue("2") int batchSize) {

    public ProcessingJobProperties {
        if (pollIntervalMs < 250 || pollIntervalMs > 300_000) {
            throw new IllegalArgumentException("app.processing.poll-interval-ms must be between 250 and 300000");
        }
        if (leaseSeconds < 10 || leaseSeconds > 3600) {
            throw new IllegalArgumentException("app.processing.lease-seconds must be between 10 and 3600");
        }
        if (maxAttempts < 1 || maxAttempts > 10) {
            throw new IllegalArgumentException("app.processing.max-attempts must be between 1 and 10");
        }
        if (batchSize < 1 || batchSize > 16) {
            throw new IllegalArgumentException("app.processing.batch-size must be between 1 and 16");
        }
    }

    public static ProcessingJobProperties defaults() {
        return new ProcessingJobProperties(true, 5_000L, 120, 3, 2);
    }
}
