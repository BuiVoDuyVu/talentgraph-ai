package com.talentgraph.ai.resumes.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
record DeadLetterEvent(
    String schemaVersion,
    UUID messageId,
    UUID jobId,
    Integer processingVersion,
    UUID correlationId,
    Reason reason,
    int attempts,
    Instant deadLetteredAt
) {
    enum Reason {
        INVALID_ENVELOPE,
        ATTEMPTS_EXHAUSTED,
        UNEXPECTED_CONSUMER_ERROR,
    }

    static DeadLetterEvent poison(UUID correlation) {
        return new DeadLetterEvent(
            "resume-dead-v1",
            UUID.randomUUID(),
            null,
            null,
            correlation,
            Reason.INVALID_ENVELOPE,
            0,
            Instant.now()
        );
    }

    static DeadLetterEvent failed(ResumeProcessingMessage message, Reason reason, int attempts) {
        return new DeadLetterEvent(
            "resume-dead-v1",
            message.messageId(),
            message.jobId(),
            message.processingVersion(),
            message.correlationId(),
            reason,
            attempts,
            Instant.now()
        );
    }
}
