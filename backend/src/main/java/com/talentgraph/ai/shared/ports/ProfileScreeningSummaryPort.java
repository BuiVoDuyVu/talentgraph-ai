package com.talentgraph.ai.shared.ports;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Shared SPI enabling Recruitment to compute aggregate job-level CV screening summaries strictly
 * over authorized job applications without reading Resumes tables or leaking individual private resumes.
 */
public interface ProfileScreeningSummaryPort {
    enum ApplicantScreeningBucket {
        VALID_ELIGIBLE,
        PENDING_OR_REVIEW,
        NON_ELIGIBLE
    }

    Map<UUID, ApplicantScreeningBucket> classifyLatestByProfileIds(Set<UUID> profileIds);
}
