package com.talentgraph.ai.resumes.messaging;

import static com.talentgraph.ai.resumes.messaging.DeadLetterEvent.Reason.*;
import static com.talentgraph.ai.resumes.messaging.ResumeJobPublisher.*;

import com.talentgraph.ai.resumes.ProcessingJobWorker;
import com.talentgraph.ai.resumes.ProcessingJobWorker.ClaimOutcome;
import com.talentgraph.ai.resumes.ProcessingJobWorker.ClaimedJob;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class ResumeDeliveryRouter {

    private static final Logger LOG = LoggerFactory.getLogger(ResumeDeliveryRouter.class);
    private static final int MAX_DEFERRALS = 3;
    private final ProcessingJobWorker worker;
    private final ResumeJobPublisher publisher;
    private final int maxAttempts;

    ResumeDeliveryRouter(ProcessingJobWorker worker, ResumeJobPublisher publisher, int maxAttempts) {
        this.worker = worker;
        this.publisher = publisher;
        this.maxAttempts = maxAttempts;
    }

    record Counters(int attempt, int deferred) {}

    Counters counters(Map<String, Object> headers) {
        if (headers == null) {
            throw new IllegalArgumentException("Missing delivery headers");
        }
        Object attempt = headers.getOrDefault(ATTEMPT, 1);
        Object deferred = headers.getOrDefault(DEFER, 0);
        if (
            !(attempt instanceof Integer a) ||
            a < 1 ||
            a > maxAttempts ||
            !(deferred instanceof Integer d) ||
            d < 0 ||
            d > MAX_DEFERRALS
        ) {
            throw new IllegalArgumentException("Invalid delivery counters");
        }
        return new Counters(a, d);
    }

    void route(ResumeProcessingMessage message, Counters counters) {
        ClaimOutcome result = worker.claimJobById(message.jobId(), message.processingVersion());
        switch (result.state()) {
            case CLAIMED -> execute(message, result.job(), counters);
            case NOT_DUE_YET -> defer(message, result, counters);
            case ALREADY_TERMINAL -> LOG.info("resume_delivery status=DUPLICATE_OR_TERMINAL_SKIPPED");
            case REVOKED_OR_MISSING -> LOG.info("resume_delivery status=REVOKED_OR_MISSING_SKIPPED");
            case IN_FLIGHT_OR_LOCKED -> LOG.info("resume_delivery status=IN_FLIGHT_SKIPPED");
        }
    }

    private void execute(ResumeProcessingMessage message, ClaimedJob job, Counters counters) {
        ProcessingJobWorker.PublishStatus status;
        try {
            status = worker.executeClaimedJob(job);
        } catch (RuntimeException failed) {
            dead(DeadLetterEvent.failed(message, UNEXPECTED_CONSUMER_ERROR, job.attempts()));
            return;
        }
        switch (status) {
            case FENCED_ABORTED -> LOG.info("resume_delivery status=FENCED_ABORTED");
            case RETRY_SCHEDULED -> {
                // A duplicate-target race may refund a DB attempt. The delivery budget must still advance.
                int effectiveAttempts = Math.max(job.attempts(), counters.attempt());
                if (effectiveAttempts >= maxAttempts) {
                    dead(DeadLetterEvent.failed(message, ATTEMPTS_EXHAUSTED, effectiveAttempts));
                    return;
                }
                retry(message, job.attempts(), effectiveAttempts + 1, 0);
            }
            case PUBLISHED -> {
                if (worker.attemptsExhausted(job.jobId())) {
                    dead(DeadLetterEvent.failed(message, ATTEMPTS_EXHAUSTED, job.attempts()));
                } else {
                    LOG.info("resume_delivery status=PUBLISHED");
                }
            }
        }
    }

    private void defer(ResumeProcessingMessage message, ClaimOutcome result, Counters counters) {
        LOG.info("resume_delivery status=NOT_DUE_YET");
        if (counters.deferred() >= MAX_DEFERRALS) {
            LOG.info("resume_delivery status=DEFER_LIMIT_FALLBACK_DB");
            return;
        }
        if (result.attempts() >= maxAttempts) {
            dead(DeadLetterEvent.failed(message, ATTEMPTS_EXHAUSTED, result.attempts()));
            return;
        }
        int nextHeaderAttempt = Math.max(result.attempts() + 1, counters.attempt());
        retry(message, result.attempts(), nextHeaderAttempt, counters.deferred() + 1);
    }

    private void retry(ResumeProcessingMessage message, int dbAttempts, int nextHeaderAttempt, int deferred) {
        try {
            publisher.retry(message, dbAttempts, nextHeaderAttempt, deferred);
        } catch (RuntimeException unavailable) {
            LOG.info("resume_delivery status=RETRY_FALLBACK_DB");
        }
    }

    void dead(DeadLetterEvent event) {
        try {
            publisher.dead(event);
            LOG.info("resume_delivery status=DEAD_LETTERED reason={}", event.reason());
        } catch (RuntimeException unavailable) {
            LOG.info("resume_delivery status=DLQ_UNAVAILABLE reason={}", event.reason());
        }
    }
}
