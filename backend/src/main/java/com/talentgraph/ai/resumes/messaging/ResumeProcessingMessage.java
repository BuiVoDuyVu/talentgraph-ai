package com.talentgraph.ai.resumes.messaging;

import java.time.Instant;
import java.util.UUID;

record ResumeProcessingMessage(
    String schemaVersion,
    UUID messageId,
    UUID jobId,
    int processingVersion,
    UUID correlationId,
    Instant enqueuedAt
) {
    static final String VERSION = "resume-job-v1";

    ResumeProcessingMessage {
        if (
            !VERSION.equals(schemaVersion) ||
            messageId == null ||
            jobId == null ||
            processingVersion < 1 ||
            correlationId == null ||
            enqueuedAt == null
        ) {
            throw new IllegalArgumentException("Invalid processing envelope");
        }
    }

    static ResumeProcessingMessage create(ResumeProcessingJobCreatedEvent event) {
        return new ResumeProcessingMessage(
            VERSION,
            UUID.randomUUID(),
            event.jobId(),
            event.processingVersion(),
            UUID.fromString(event.correlationId()),
            Instant.now()
        );
    }
}
