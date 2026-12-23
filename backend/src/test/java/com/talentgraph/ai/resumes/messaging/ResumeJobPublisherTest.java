package com.talentgraph.ai.resumes.messaging;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Return;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

class ResumeJobPublisherTest {

    private final RabbitTemplate template = mock(RabbitTemplate.class);
    private final RabbitMqProperties props = RabbitMqPropertiesTest.defaults();
    private final ResumeJobPublisher publisher = new ResumeJobPublisher(
        template,
        props,
        new ResumeMessageCodec(4096)
    );

    private void confirm(boolean ack) {
        doAnswer(call -> {
            CorrelationData correlation = call.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(ack, null));
            return null;
        })
            .when(template)
            .send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    }

    @Test
    void negativeAckAndMandatoryReturnAreDistinct() {
        var message = ResumeMessageCodecTest.sample();
        confirm(false);
        assertThat(publisher.publishOutbox(message)).isEqualTo(ResumeJobPublisher.Outcome.BROKER_UNCONFIRMED);
        doAnswer(call -> {
            CorrelationData correlation = call.getArgument(3);
            correlation.setReturned(
                new org.springframework.amqp.core.ReturnedMessage(
                    call.getArgument(2),
                    312,
                    "NO_ROUTE",
                    props.exchange(),
                    RabbitMqProperties.RUN
                )
            );
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        })
            .when(template)
            .send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
        assertThat(publisher.publishOutbox(message)).isEqualTo(ResumeJobPublisher.Outcome.BROKER_UNROUTED);
        verify(template, times(2)).send(
            eq(props.exchange()),
            eq(RabbitMqProperties.RUN),
            any(Message.class),
            any(CorrelationData.class)
        );
    }

    @Test
    void mandatoryReturnLogsOnlySafeStatusAndCodeAtInfo() {
        var broker = new RabbitMqConfiguration().resumeTemplate(mock(CachingConnectionFactory.class));
        var root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        var logs = new ListAppender<ILoggingEvent>();
        logs.start();
        root.addAppender(logs);
        try {
            broker.handleReturn(unroutableMessage());
        } finally {
            root.detachAppender(logs);
            logs.stop();
        }
        assertThat(logs.list)
            .filteredOn(e -> e.getLevel().isGreaterOrEqual(Level.INFO))
            .singleElement()
            .satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.INFO);
                assertThat(event.getFormattedMessage()).isEqualTo(
                    "resume_broker_publish status=RETURNED replyCode=312"
                );
            });
    }

    private Return unroutableMessage() {
        var headers = new HashMap<String, Object>(Map.of("private", "unsafeHeader"));
        // Incoming AMQP tables are mutable. The outbound builder wraps headers in an unmodifiable map.
        var properties = mock(AMQP.BasicProperties.class);
        when(properties.getHeaders()).thenReturn(headers);
        return new Return(
            312,
            "unsafeText",
            "unsafeExchange",
            "unsafeRoute",
            properties,
            "unsafeBody".getBytes(StandardCharsets.UTF_8)
        );
    }

    @Test
    void retryQueuesCarryOnlyBoundedCounters() {
        confirm(true);
        for (int attempts : new int[] { 1, 2 }) {
            publisher.retry(ResumeMessageCodecTest.sample(), attempts, 3, 0);
            var arg = ArgumentCaptor.forClass(Message.class);
            verify(template).send(
                eq(props.retryExchange()),
                eq("resume.processing.retry." + attempts),
                arg.capture(),
                any(CorrelationData.class)
            );
            assertThat(arg.getValue().getMessageProperties().getHeaders()).containsOnly(
                entry("x-tg-attempt", 3),
                entry("x-tg-defer-count", 0)
            );
        }
    }
}
