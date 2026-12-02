package com.talentgraph.ai.resumes;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Hourly staging reaper (TG-008 / HIGH-4): deletes expired unattached staging files after verifying
 * zero committed resume references under the staging locator advisory lock at READ COMMITTED.
 */
@Component
@ConditionalOnProperty(name = "app.storage.reaper-enabled", havingValue = "true", matchIfMissing = true)
class StagingReaperScheduler {
    private final ResumeService resumes;

    StagingReaperScheduler(ResumeService resumes) {
        this.resumes = resumes;
    }

    @Scheduled(fixedDelayString = "${app.storage.reaper-interval-ms:3600000}")
    void reapExpiredStaging() {
        try {
            resumes.reapExpiredStaging();
        } catch (RuntimeException ignored) {
            // Unattached expired files remain eligible on the next hourly sweep.
        }
    }
}
