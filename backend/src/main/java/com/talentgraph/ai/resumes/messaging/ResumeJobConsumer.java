package com.talentgraph.ai.resumes.messaging;

import com.rabbitmq.client.Channel;
import com.talentgraph.ai.shared.web.CorrelationIdFilter;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.listener.api.ChannelAwareMessageListener;

final class ResumeJobConsumer implements ChannelAwareMessageListener {

    private final ResumeMessageCodec codec;
    private final ResumeDeliveryRouter router;

    ResumeJobConsumer(ResumeMessageCodec codec, ResumeDeliveryRouter router) {
        this.codec = codec;
        this.router = router;
    }

    @Override
    public void onMessage(Message raw, Channel channel) throws IOException {
        try {
            handle(raw);
            channel.basicAck(raw.getMessageProperties().getDeliveryTag(), false);
        } finally {
            MDC.remove(CorrelationIdFilter.ATTRIBUTE);
        }
    }

    private void handle(Message raw) {
        ResumeProcessingMessage message;
        ResumeDeliveryRouter.Counters counters;
        try {
            message = codec.decode(raw.getBody());
            counters = router.counters(raw.getMessageProperties().getHeaders());
        } catch (RuntimeException invalid) {
            UUID correlation = UUID.randomUUID();
            MDC.put(CorrelationIdFilter.ATTRIBUTE, correlation.toString());
            router.dead(DeadLetterEvent.poison(correlation));
            return;
        }
        MDC.put(CorrelationIdFilter.ATTRIBUTE, message.correlationId().toString());
        try {
            router.route(message, counters);
        } catch (RuntimeException failed) {
            router.dead(DeadLetterEvent.failed(message, DeadLetterEvent.Reason.UNEXPECTED_CONSUMER_ERROR, 0));
        }
    }
}
