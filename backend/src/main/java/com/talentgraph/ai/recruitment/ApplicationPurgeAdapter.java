package com.talentgraph.ai.recruitment;

import com.talentgraph.ai.shared.ports.ApplicationPurgePort;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owning Recruitment domain adapter invoked inside Profiles deletion/cleanup transactions
 * in strict TG-005 canonical lock order.
 */
@Service
public class ApplicationPurgeAdapter implements ApplicationPurgePort {
    private final JdbcTemplate db;

    public ApplicationPurgeAdapter(@Lazy JdbcTemplate db) {
        this.db = db;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void freezeApplicationsForProfile(UUID profileId) {
        var appIds = db.queryForList(
                "SELECT id FROM application WHERE profile_id = ? ORDER BY id ASC FOR UPDATE",
                UUID.class, profileId);
        for (UUID appId : appIds) {
            db.update("""
                    UPDATE application
                    SET subject_revoked = TRUE, updated_at = clock_timestamp()
                    WHERE id = ?
                    """, appId);
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void detachApplicationsForProfile(UUID profileId) {
        var appIds = db.queryForList(
                "SELECT id FROM application WHERE profile_id = ? ORDER BY id ASC FOR UPDATE",
                UUID.class, profileId);
        for (UUID appId : appIds) {
            db.update("UPDATE stage_event SET redacted_actor_ref = NULL WHERE application_id = ?", appId);
            db.update("""
                    UPDATE application
                    SET profile_id = NULL,
                        submission_intent_digest = NULL,
                        subject_revoked = TRUE,
                        updated_at = clock_timestamp()
                    WHERE id = ?
                    """, appId);
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteProfileRecruitmentLinks(UUID profileId) {
        db.update("DELETE FROM saved_job WHERE profile_id = ?", profileId);
        db.update("DELETE FROM shortlist WHERE profile_id = ?", profileId);
    }
}
