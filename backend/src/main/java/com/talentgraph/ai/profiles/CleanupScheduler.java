package com.talentgraph.ai.profiles;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Bounded periodic cleanup recovery & retry worker (HIGH-4): reclaims expired IN_PROGRESS leases
 * and retries due PENDING/FAILED cleanups (including those created during startup journal replay).
 */
@Component
@ConditionalOnProperty(name = "app.cleanup.scheduler-enabled", havingValue = "true", matchIfMissing = true)
class CleanupScheduler {
    private final CleanupProcessor processor;

    CleanupScheduler(CleanupProcessor processor) {
        this.processor = processor;
    }

    @Order(20)
    @EventListener(ApplicationReadyEvent.class)
    void drainAfterStartup() {
        runCycle();
    }

    @Scheduled(fixedDelayString = "${app.cleanup.poll-interval-ms:15000}")
    void runCycle() {
        try {
            processor.recoverExpiredLeases();
            processor.processDueCleanups(10);
        } catch (RuntimeException ignored) {
            // Next scheduled cycle retries cleanly if DB is temporarily unavailable.
        }
    }
}
