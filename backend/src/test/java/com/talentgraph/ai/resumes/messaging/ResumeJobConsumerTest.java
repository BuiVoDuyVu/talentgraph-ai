package com.talentgraph.ai.resumes.messaging;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;

class ResumeJobConsumerTest {

    private final ResumeMessageCodec codec = new ResumeMessageCodec(4096);
    private final ResumeDeliveryRouter router = mock(ResumeDeliveryRouter.class);
    private final Channel channel = mock(Channel.class);
    private final ResumeJobConsumer consumer = new ResumeJobConsumer(codec, router);

    @Test
    void poisonIsSanitizedBeforeAck() throws Exception {
        var message = new Message(new byte[4097]);
        message.getMessageProperties().setDeliveryTag(8);
        consumer.onMessage(message, channel);
        var order = inOrder(router, channel);
        var dead = ArgumentCaptor.forClass(DeadLetterEvent.class);
        order.verify(router).dead(dead.capture());
        order.verify(channel).basicAck(8, false);
        assertThat(dead.getValue().jobId()).isNull();
        assertThat(dead.getValue().reason()).isEqualTo(DeadLetterEvent.Reason.INVALID_ENVELOPE);
        assertThat(MDC.get("correlationId")).isNull();
    }

    @Test
    void untrustedTypeIsIgnoredAndCorrelationCleared() throws Exception {
        var job = ResumeMessageCodecTest.sample();
        var raw = new Message(codec.encode(job));
        raw.getMessageProperties().setHeader("__TypeId__", "untrusted");
        doAnswer(call -> {
            assertThat(MDC.get("correlationId")).isEqualTo(job.correlationId().toString());
            return null;
        })
            .when(router)
            .route(eq(job), isNull());
        consumer.onMessage(raw, channel);
        verify(router).route(eq(job), isNull());
        verify(channel).basicAck(0, false);
        assertThat(MDC.get("correlationId")).isNull();
    }
}
