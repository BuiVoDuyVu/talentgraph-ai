package com.talentgraph.ai.resumes;

import java.time.Instant;
import java.util.UUID;

public final class ResumeModels {
    private ResumeModels() {}

    public record ResumeView(
            UUID resumeId,
            Instant uploadedAt,
            int byteSize,
            UUID processingJobId,
            String mediaType,
            String state) {}

    public record UploadOutcome(ResumeView resume, boolean created) {}

    public record ProcessingView(
            UUID jobId,
            UUID resumeId,
            String state,
            int attemptCount,
            String failureCode) {}
}
