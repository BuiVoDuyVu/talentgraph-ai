package com.talentgraph.ai.resumes.messaging;

import com.talentgraph.ai.shared.web.CorrelationIdFilter;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;

class OutboxRelayScheduler {

    private static final Logger LOG = LoggerFactory.getLogger(OutboxRelayScheduler.class);
    private final OutboxRelayService relay;
    private final AtomicBoolean running = new AtomicBoolean();

    OutboxRelayScheduler(OutboxRelayService relay) {
        this.relay = relay;
    }

    @Scheduled(fixedDelayString = "${app.messaging.outbox.poll-interval-ms:1000}")
    public void tick() {
        if (!running.compareAndSet(false, true)) return;
        try (var ignored = MDC.putCloseable(CorrelationIdFilter.ATTRIBUTE, UUID.randomUUID().toString())) {
            sweep();
        } finally {
            running.set(false);
        }
    }

    private void sweep() {
        try {
            relay.relayOnce();
        } catch (RuntimeException unavailable) {
            LOG.info("outbox_relay status=SWEEP_DEFERRED");
        }
    }
}
