package com.talentgraph.ai.shared.ports;

import java.util.UUID;

/**
 * Shared SPI for recording transactional redacted audit events and generating opaque actor/target tokens
 * without introducing circular package dependencies between feature modules and Administration.
 */
public interface AuditEventRecorder {
    String opaqueToken(String domain, UUID id);

    UUID recordEvent(
            String action,
            String reasonCode,
            UUID correlationId,
            UUID actorAccountId,
            String targetKind,
            UUID targetId);
}
