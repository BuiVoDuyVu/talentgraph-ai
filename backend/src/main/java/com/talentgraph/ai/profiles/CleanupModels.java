package com.talentgraph.ai.profiles;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class CleanupModels {
    public static final Set<String> TARGET_SCOPES = Set.of("PROFILE", "RESUME");

    private CleanupModels() {}

    public record CleanupStepView(String name, String status) {}

    public record CleanupReceiptView(
            UUID cleanupId,
            String targetScope,
            UUID targetId,
            String state,
            List<CleanupStepView> steps,
            Instant requestedAt,
            Instant completedAt) {}

    public record DeletionOutcome(CleanupReceiptView receipt, boolean completed) {}
}
