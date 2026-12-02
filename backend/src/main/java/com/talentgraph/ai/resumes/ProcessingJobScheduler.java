package com.talentgraph.ai.resumes;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Scheduled 5-second poller for persistent PostgreSQL-backed resume processing & Stage 1 CV screening
 * (TG-007 / TG-025). Enabled by default in local/Docker deployments; disableable in isolated tests.
 */
@Component
@ConditionalOnProperty(name = "app.processing.scheduler-enabled", havingValue = "true", matchIfMissing = true)
class ProcessingJobScheduler {
    private final ProcessingJobWorker worker;

    ProcessingJobScheduler(ProcessingJobWorker worker) {
        this.worker = worker;
    }

    @Scheduled(fixedDelayString = "${app.processing.poll-interval-ms:5000}")
    void pollPendingJobs() {
        try {
            worker.pollOnce();
        } catch (RuntimeException ignored) {
            // Bounded lease and retry mechanics guarantee safe pickup on the next scheduled poll.
        }
    }
}
