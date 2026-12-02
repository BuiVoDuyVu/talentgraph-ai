package com.talentgraph.ai.recruitment;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class ApplicationModels {
    private ApplicationModels() {}

    public static final Set<String> STAGES = Set.of("SUBMITTED", "IN_REVIEW", "OFFERED", "REJECTED");

    public record StageEventView(
            long revision,
            String priorStage,
            String stage,
            String actorKind,
            Instant occurredAt) {}

    public record ApplicationView(
            UUID applicationId,
            UUID jobId,
            String stage,
            long revision,
            Instant submittedAt,
            boolean subjectRevoked,
            List<StageEventView> history) {}

    public record SubmitOutcome(boolean created, ApplicationView application) {}

    public record DashboardCounts(int submitted, int inReview, int offered, int rejected) {}

    public record JobScreeningSummary(
            UUID jobId,
            int totalApplications,
            int validEligibleApplicantCount,
            int pendingOrReviewCount,
            int nonEligibleOrDetachedCount) {}
}
