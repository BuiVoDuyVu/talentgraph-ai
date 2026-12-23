package com.talentgraph.ai.resumes.messaging;

import static com.talentgraph.ai.resumes.messaging.RabbitMqProperties.*;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

class ResumeJobPublisher {

    static final String ATTEMPT = "x-tg-attempt";
    static final String DEFER = "x-tg-defer-count";

    enum Outcome {
        ACK,
        BROKER_UNAVAILABLE,
        BROKER_UNCONFIRMED,
        BROKER_UNROUTED,
    }

    private final RabbitTemplate template;
    private final RabbitMqProperties props;
    private final ResumeMessageCodec codec;

    ResumeJobPublisher(RabbitTemplate template, RabbitMqProperties props, ResumeMessageCodec codec) {
        this.template = template;
        this.props = props;
        this.codec = codec;
    }

    Outcome publishOutbox(ResumeProcessingMessage message) {
        return send(props.exchange(), RUN, message, 1, 0);
    }

    private void requireAck(Outcome result) {
        if (result != Outcome.ACK) throw new IllegalStateException(result.name());
    }

    void retry(ResumeProcessingMessage event, int dbAttempts, int nextHeaderAttempt, int deferred) {
        requireAck(
            send(props.retryExchange(), dbAttempts <= 1 ? FIRST : SECOND, event, nextHeaderAttempt, deferred)
        );
    }

    void dead(DeadLetterEvent event) {
        requireAck(send(props.dlx(), DEAD, event, 0, 0));
    }

    private Outcome send(String exchange, String key, Object event, int attempt, int deferred) {
        var headers = new MessageProperties();
        headers.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        headers.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        if (attempt > 0) {
            headers.setHeader(ATTEMPT, attempt);
            headers.setHeader(DEFER, deferred);
        }
        var confirmation = new CorrelationData();
        template.send(exchange, key, new Message(codec.encode(event), headers), confirmation);
        return awaitConfirmation(confirmation);
    }

    private Outcome awaitConfirmation(CorrelationData data) {
        try {
            var confirm = data.getFuture().get(props.timeoutMs(), TimeUnit.MILLISECONDS);
            if (data.getReturned() != null) return Outcome.BROKER_UNROUTED;
            return confirm.isAck() ? Outcome.ACK : Outcome.BROKER_UNCONFIRMED;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Outcome.BROKER_UNCONFIRMED;
        } catch (ExecutionException | TimeoutException unavailable) {
            return Outcome.BROKER_UNCONFIRMED;
        }
    }
}
