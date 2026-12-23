package com.talentgraph.ai.resumes.messaging;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public class OutboxWriter {

    record Pending(UUID outboxEventId) {}

    private final OutboxRepository repository;
    private final ResumeMessageCodec codec;
    private final ApplicationEventPublisher events;

    OutboxWriter(OutboxRepository repository, ResumeMessageCodec codec, ApplicationEventPublisher events) {
        this.repository = repository;
        this.codec = codec;
        this.events = events;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(ResumeProcessingJobCreatedEvent job) {
        var message = ResumeProcessingMessage.create(job);
        repository.insert(message, new String(codec.encode(message), StandardCharsets.UTF_8));
        events.publishEvent(new Pending(message.messageId()));
    }
}
