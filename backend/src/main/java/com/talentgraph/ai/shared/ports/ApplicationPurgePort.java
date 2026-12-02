package com.talentgraph.ai.shared.ports;

import java.util.UUID;

/**
 * Domain SPI owned by Recruitment and invoked inside Profiles deletion/cleanup transactions
 * in strict TG-005 canonical lock order:
 *   profile -> application -> stage_event -> resume -> processing_job -> extraction
 *   -> profile_fact -> saved_job -> shortlist -> cleanup -> search_document.
 */
public interface ApplicationPurgePort {

    /**
     * Immediately freezes applications linked to profileId (D1) during profile revocation before physical purge.
     */
    void freezeApplicationsForProfile(UUID profileId);

    /**
     * Detaches application.profile_id and submission_intent_digest and redacts stage_event attribution
     * in deterministic application.id ASC order (TG-005 position: application -> stage_event).
     */
    void detachApplicationsForProfile(UUID profileId);

    /**
     * Removes saved_job and shortlist rows for profileId (TG-005 position: after profile_fact, before cleanup).
     */
    void deleteProfileRecruitmentLinks(UUID profileId);
}
