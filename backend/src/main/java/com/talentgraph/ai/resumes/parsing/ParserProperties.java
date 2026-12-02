package com.talentgraph.ai.resumes.parsing;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.parser")
public record ParserProperties(
        @DefaultValue("100") int maxPages,
        @DefaultValue("20000") int maxPdfObjects,
        @DefaultValue("100000") int maxCodePoints,
        @DefaultValue("30000") long timeoutMs,
        @DefaultValue("67108864") long maxWorkingBufferBytes,
        @DefaultValue("2") int maxConcurrentParses,
        @DefaultValue("256") int maxZipEntries,
        @DefaultValue("8388608") long maxZipEntryBytes,
        @DefaultValue("33554432") long maxZipTotalBytes,
        @DefaultValue("100") long maxExpansionRatio,
        @DefaultValue("50") int minDocAlnumWithImages,
        @DefaultValue("20") int minImagePageAlnum,
        @DefaultValue("8000") int maxRedactedWindowCodePoints,
        @DefaultValue("6") int nearDuplicateMaxHamming,
        @DefaultValue("stage1-v2.0.0") String ruleVersion) {

    public ParserProperties {
        if (maxPages < 1 || maxPages > 500) {
            throw new IllegalArgumentException("maxPages out of safe bounds");
        }
        if (maxPdfObjects < 100 || maxPdfObjects > 200_000) {
            throw new IllegalArgumentException("maxPdfObjects out of safe bounds");
        }
        if (maxCodePoints < 100 || maxCodePoints > 500_000) {
            throw new IllegalArgumentException("maxCodePoints out of safe bounds");
        }
        if (timeoutMs < 100 || timeoutMs > 120_000) {
            throw new IllegalArgumentException("timeoutMs out of safe bounds");
        }
        if (maxWorkingBufferBytes < 1024 * 1024 || maxWorkingBufferBytes > 256L * 1024 * 1024) {
            throw new IllegalArgumentException("maxWorkingBufferBytes out of safe bounds");
        }
        if (maxConcurrentParses < 1 || maxConcurrentParses > 16) {
            throw new IllegalArgumentException("maxConcurrentParses out of safe bounds");
        }
        if (maxZipEntries < 2 || maxZipEntries > 1024) {
            throw new IllegalArgumentException("maxZipEntries out of safe bounds");
        }
        if (maxZipEntryBytes < 1024 || maxZipTotalBytes < maxZipEntryBytes) {
            throw new IllegalArgumentException("ZIP byte limits invalid");
        }
        if (maxExpansionRatio < 2 || maxExpansionRatio > 1000) {
            throw new IllegalArgumentException("maxExpansionRatio out of safe bounds");
        }
        if (minDocAlnumWithImages < 1 || minImagePageAlnum < 1) {
            throw new IllegalArgumentException("Scan-only thresholds must be positive");
        }
        if (maxRedactedWindowCodePoints < 100 || maxRedactedWindowCodePoints > maxCodePoints) {
            throw new IllegalArgumentException("maxRedactedWindowCodePoints out of bounds");
        }
        if (nearDuplicateMaxHamming < 0 || nearDuplicateMaxHamming > 16) {
            throw new IllegalArgumentException("nearDuplicateMaxHamming out of bounds");
        }
        if (ruleVersion == null || ruleVersion.isBlank() || ruleVersion.length() > 64) {
            throw new IllegalArgumentException("ruleVersion must be non-blank and <= 64 chars");
        }
    }

    public static ParserProperties defaults() {
        return new ParserProperties(
                100, 20_000, 100_000, 30_000L, 64L * 1024 * 1024, 2,
                256, 8L * 1024 * 1024, 32L * 1024 * 1024, 100L,
                50, 20, 8_000, 6, "stage1-v2.0.0");
    }
}
