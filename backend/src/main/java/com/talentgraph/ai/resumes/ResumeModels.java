package com.talentgraph.ai.resumes;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ResumeModels {
    private ResumeModels() {}

    public record ResumeView(
            UUID resumeId,
            Instant uploadedAt,
            int byteSize,
            UUID processingJobId,
            String mediaType,
            String state,
            String screeningStatus) {}

    public record UploadOutcome(ResumeView resume, boolean created) {}

    public record ProcessingView(
            UUID jobId,
            UUID resumeId,
            String state,
            int attemptCount,
            String failureCode) {}

    public record ScreeningView(
            UUID resumeId,
            UUID processingJobId,
            String screeningStatus,
            List<String> reasonCodes,
            String evidenceSummary,
            Integer qualityScore,
            String confidenceLevel,
            String ruleVersion,
            Integer processingDurationMs,
            boolean retryEligible,
            boolean humanReviewRequired,
            boolean stage2Eligible,
            UUID duplicateOfResumeId,
            Instant reviewedAt,
            Instant updatedAt) {}
}
