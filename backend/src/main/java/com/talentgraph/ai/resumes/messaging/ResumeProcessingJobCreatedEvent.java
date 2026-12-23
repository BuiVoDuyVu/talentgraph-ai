package com.talentgraph.ai.resumes.messaging;

import com.talentgraph.ai.shared.web.CorrelationIdFilter;
import java.util.UUID;
import org.slf4j.MDC;

public record ResumeProcessingJobCreatedEvent(UUID jobId, int processingVersion, String correlationId) {
    public static ResumeProcessingJobCreatedEvent upload(UUID jobId) {
        String correlation = MDC.get(CorrelationIdFilter.ATTRIBUTE);
        return new ResumeProcessingJobCreatedEvent(
            jobId,
            1,
            correlation == null ? UUID.randomUUID().toString() : correlation
        );
    }
}
