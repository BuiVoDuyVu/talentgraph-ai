package com.talentgraph.ai.resumes.messaging;

import static com.talentgraph.ai.resumes.messaging.RabbitMqProperties.*;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

class ResumeJobPublisher {

    static final String ATTEMPT = "x-tg-attempt";
    static final String DEFER = "x-tg-defer-count";
    private static final Logger LOG = LoggerFactory.getLogger(ResumeJobPublisher.class);
    private final RabbitTemplate template;
    private final RabbitMqProperties props;
    private final ResumeMessageCodec codec;

    ResumeJobPublisher(RabbitTemplate template, RabbitMqProperties props, ResumeMessageCodec codec) {
        this.template = template;
        this.props = props;
        this.codec = codec;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void dispatch(ResumeProcessingJobCreatedEvent event) {
        try {
            send(props.exchange(), RUN, ResumeProcessingMessage.create(event), 1, 0);
        } catch (RuntimeException unavailable) {
            // The SQL commit already succeeded. Never propagate into upload object-store cleanup.
            LOG.info("resume_broker_publish status=UNAVAILABLE_FALLBACK_DB");
        }
    }

    void retry(ResumeProcessingMessage event, int dbAttempts, int nextHeaderAttempt, int deferred) {
        send(props.retryExchange(), dbAttempts <= 1 ? FIRST : SECOND, event, nextHeaderAttempt, deferred);
    }

    void dead(DeadLetterEvent event) {
        send(props.dlx(), DEAD, event, 0, 0);
    }

    private void send(String exchange, String key, Object event, int attempt, int deferred) {
        var headers = new MessageProperties();
        headers.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        headers.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        if (attempt > 0) {
            headers.setHeader(ATTEMPT, attempt);
            headers.setHeader(DEFER, deferred);
        }
        var confirmation = new CorrelationData();
        template.send(exchange, key, new Message(codec.encode(event), headers), confirmation);
        awaitConfirmation(confirmation);
    }

    private void awaitConfirmation(CorrelationData data) {
        try {
            var confirm = data.getFuture().get(props.timeoutMs(), TimeUnit.MILLISECONDS);
            if (!confirm.isAck() || data.getReturned() != null) {
                throw new IllegalStateException("Unrouted delivery");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted publish");
        } catch (ExecutionException | TimeoutException unavailable) {
            throw new IllegalStateException("Unconfirmed delivery");
        }
    }
}
