package com.talentgraph.ai.shared.ports;

import com.talentgraph.ai.shared.api.PageResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Shared SPI enabling Administration to serve Stage 1 CV Screening monitoring and human review queue
 * endpoints without creating circular module dependencies with Resumes.
 */
public interface ScreeningAdminPort {
    Set<String> SCREENING_STATUSES = Set.of(
            "PENDING_SCREENING",
            "VALID",
            "INVALID_FILE",
            "QUARANTINED",
            "DUPLICATE",
            "SUSPECTED_SPAM",
            "NEEDS_REVIEW",
            "PROCESSING_FAILED");

    Set<String> SCREENING_DECISIONS = Set.of(
            "APPROVE_FOR_STAGE2",
            "CONFIRM_NON_ELIGIBLE");

    Set<String> APPROVE_REASON_CODES = Set.of(
            "HUMAN_VERIFIED_VALID",
            "CONTENT_REVIEW_CLEARED");

    Set<String> NON_ELIGIBLE_REASON_CODES = Set.of(
            "CONFIRMED_SPAM",
            "CONFIRMED_UNSAFE",
            "CONFIRMED_INVALID_FILE",
            "CONFIRMED_NON_RESUME",
            "POLICY_VIOLATION",
            "SYNTHETIC_CHECK_FAILED");

    record ScreeningReviewItem(
            UUID resumeId,
            UUID processingJobId,
            String profileRef,
            String screeningStatus,
            List<String> reasonCodes,
            String evidenceSummary,
            Integer qualityScore,
            String confidenceLevel,
            String ruleVersion,
            boolean humanReviewRequired,
            boolean stage2Eligible,
            String reviewDecision,
            String reviewReasonCode,
            Instant reviewedAt,
            Instant updatedAt) {}

    record ScreeningSummary(
            Map<String, Integer> countsByStatus,
            int pendingHumanReviewCount,
            int stage1BlockedOrReusedCount,
            int stage2EligibleCount,
            Integer medianProcessingDurationMs) {}

    ScreeningSummary getScreeningSummary();

    PageResponse<ScreeningReviewItem> listReviewQueue(
            UUID adminAccountId, String statusFilter, String cursor, Integer limit);

    /**
     * Executes inside the caller's transaction AFTER account and session locks have been acquired
     * in canonical TG-005 order. Records the human decision and atomic audit_event.
     */
    ScreeningReviewItem decideScreeningUnderLock(
            UUID adminAccountId,
            UUID resumeId,
            UUID expectedProcessingJobId,
            String decision,
            String reasonCode,
            UUID correlationId);
}
