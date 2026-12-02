package com.talentgraph.ai.resumes;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.storage")
public record StorageProperties(
        String provider,
        String localRoot,
        int maxUploadBytes,
        int maxConcurrentUploads,
        long stagingTtlSeconds,
        boolean publicDemoReadonly) {

    public static final int ABSOLUTE_MAX_BYTES = 10_485_760;

    public StorageProperties {
        provider = (provider == null || provider.isBlank()) ? "local" : provider.trim();
        localRoot = (localRoot == null || localRoot.isBlank()) ? ".local-data/storage" : localRoot.trim();
        if (maxUploadBytes < 1 || maxUploadBytes > ABSOLUTE_MAX_BYTES) {
            throw new IllegalArgumentException("maxUploadBytes must be between 1 and " + ABSOLUTE_MAX_BYTES);
        }
        if (maxConcurrentUploads < 1 || maxConcurrentUploads > 64) {
            throw new IllegalArgumentException("maxConcurrentUploads must be between 1 and 64");
        }
        if (stagingTtlSeconds < 5 || stagingTtlSeconds > 86400) {
            throw new IllegalArgumentException("stagingTtlSeconds must be between 5 and 86400");
        }
    }
}
