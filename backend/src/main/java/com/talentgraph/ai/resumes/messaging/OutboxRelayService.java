package com.talentgraph.ai.resumes.messaging;

import static com.talentgraph.ai.resumes.messaging.ResumeJobPublisher.Outcome.*;

import com.talentgraph.ai.resumes.messaging.OutboxRepository.Claim;
import com.talentgraph.ai.resumes.messaging.ResumeJobPublisher.Outcome;
import com.talentgraph.ai.shared.web.CorrelationIdFilter;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

public class OutboxRelayService {

    private static final Logger LOG = LoggerFactory.getLogger(OutboxRelayService.class);
    private static final String KEY = CorrelationIdFilter.ATTRIBUTE;
    private final TransactionTemplate tx;
    private final TransactionTemplate outside;
    private final OutboxRepository repository;
    private final OutboxProperties props;
    private final ResumeJobPublisher publisher;
    private final ResumeMessageCodec codec;

    OutboxRelayService(
        PlatformTransactionManager manager,
        OutboxRepository repository,
        OutboxProperties props,
        ResumeJobPublisher publisher,
        ResumeMessageCodec codec
    ) {
        this.repository = repository;
        this.props = props;
        this.publisher = publisher;
        this.codec = codec;
        tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        // AFTER_COMMIT can still expose the caller's transaction resources.
        outside = new TransactionTemplate(manager);
        outside.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);
    }

    public int relayOnce() {
        tx.executeWithoutResult(status -> {
            repository.reclaimExpired();
            repository.failExhaustedPending();
            repository.cancelObsolete();
        });
        int count = 0;
        while (count < props.batchSize()) {
            Claim row = tx.execute(status -> repository.claimNextDueEvent());
            if (row == null) break;
            Outcome outcome = deliver(row);
            count++;
            if (outcome == BROKER_UNAVAILABLE) break;
        }
        return count;
    }

    public void relayEventById(UUID outboxEventId) {
        Claim row = tx.execute(status -> repository.claimEventById(outboxEventId));
        if (row != null) deliver(row);
    }

    private Outcome deliver(Claim row) {
        String previous = MDC.get(KEY);
        try {
            MDC.put(KEY, row.correlationId().toString());
            Outcome outcome = outside.execute(status -> publish(row));
            finalizeClaim(row, outcome);
            return outcome;
        } finally {
            if (previous == null) MDC.remove(KEY);
            else MDC.put(KEY, previous);
        }
    }

    private Outcome publish(Claim row) {
        ResumeProcessingMessage message;
        try {
            message = codec.decode(row.payload().getBytes(StandardCharsets.UTF_8));
        } catch (IllegalArgumentException invalid) {
            return BROKER_UNCONFIRMED;
        }
        if (
            !row.id().equals(message.messageId()) ||
            !row.jobId().equals(message.jobId()) ||
            row.version() != message.processingVersion() ||
            !row.correlationId().equals(message.correlationId())
        ) {
            return BROKER_UNCONFIRMED;
        }
        try {
            return publisher.publishOutbox(message);
        } catch (RuntimeException unavailable) {
            return BROKER_UNAVAILABLE;
        }
    }

    void finalizeClaim(Claim row, Outcome outcome) {
        if (outcome == ACK) {
            finish(row, "PUBLISHED", null, 0);
        } else if (row.attempts() >= props.maxAttempts()) {
            finish(row, "FAILED", "ATTEMPTS_EXHAUSTED", 0);
        } else {
            finish(row, "PENDING", outcome.name(), props.backoffMs(row.attempts()));
        }
    }

    private void finish(Claim row, String state, String code, long delay) {
        boolean completed = Boolean.TRUE.equals(
            tx.execute(status -> repository.finish(row, state, code, delay))
        );
        LOG.info("outbox_relay status={}", completed ? state : "FENCED_ABORTED");
    }
}
