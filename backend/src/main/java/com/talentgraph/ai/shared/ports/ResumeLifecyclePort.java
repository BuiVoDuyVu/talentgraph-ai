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
     * PENDING/PROCESSING jobs and clearing screening eligibility flags.
     */
    RevokedResumeRef revokeResumeUnderLock(UUID profileId, UUID resumeId);

    /**
     * Locks and revokes all resumes belonging to profileId in deterministic id ASC order, cancelling
     * all PENDING/PROCESSING jobs and clearing screening eligibility flags.
     */
    List<RevokedResumeRef> revokeAllForProfileUnderLock(UUID profileId);

    /**
     * Prelocks all processing_job, cv_screening_result, and extraction rows for every resume under
     * profileId strictly table-by-table in TG-005 key order before profile_fact deletion.
     */
    void prelockDerivedForProfile(UUID profileId);

    /**
     * Deletes cv_screening_result, extraction, and processing_job rows for every resume under
     * profileId (DERIVED step) without re-acquiring table locks after profile_fact.
     */
    void purgeDerivedForProfile(UUID profileId);

    /**
     * Prelocks processing_job, owner-scoped cv_screening_result, and extraction rows for a single
     * resume in TG-005 order before profile_fact deletion.
     */
    void prelockDerivedForResume(UUID profileId, UUID resumeId);

    /**
     * Clears same-profile duplicate references and deletes cv_screening_result, extraction, and
     * processing_job rows for a revoked resume (DERIVED step).
     */
    void purgeDerivedForResume(UUID profileId, UUID resumeId);

    /**
     * Deletes the resume anchor row after cleanup FKs have been detached and source bytes deleted.
     */
    void deleteResumeAnchor(UUID resumeId);
}
