package com.talentgraph.ai.shared.ports;

import java.util.List;
import java.util.UUID;

/**
 * Domain SPI owned by Resumes and invoked inside Profiles cleanup transactions.
 */
public interface ResumeLifecyclePort {

    record RevokedResumeRef(UUID resumeId, String objectKey, long sourceRevision) {}

    /**
     * Locks and revokes a single resume belonging to profileId in TG-005 order, cancelling any
     * PENDING/PROCESSING jobs and returning the resume reference (or null if not found/not owned).
     */
    RevokedResumeRef revokeResumeUnderLock(UUID profileId, UUID resumeId);

    /**
     * Locks and revokes all resumes belonging to profileId in deterministic id ASC order, cancelling
     * all PENDING/PROCESSING jobs.
     */
    List<RevokedResumeRef> revokeAllForProfileUnderLock(UUID profileId);

    /**
     * Prelocks processing_job and extraction rows for a resume in TG-005 order before profile_fact deletion.
     */
    void prelockDerivedForResume(UUID resumeId);

    /**
     * Deletes extraction and processing_job rows for a revoked resume (DERIVED step).
     */
    void purgeDerivedForResume(UUID resumeId);

    /**
     * Deletes the resume anchor row after cleanup FKs have been detached and source bytes deleted.
     */
    void deleteResumeAnchor(UUID resumeId);
}
