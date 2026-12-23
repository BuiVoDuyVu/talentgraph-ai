package com.talentgraph.ai.resumes.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

class OutboxWakeup {

    private static final Logger LOG = LoggerFactory.getLogger(OutboxWakeup.class);
    private final OutboxRelayService relay;

    OutboxWakeup(OutboxRelayService relay) {
        this.relay = relay;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void wake(OutboxWriter.Pending event) {
        try {
            relay.relayEventById(event.outboxEventId());
        } catch (RuntimeException unavailable) {
            LOG.info("outbox_relay status=DEFERRED_TO_SCHEDULER");
        }
    }
}
