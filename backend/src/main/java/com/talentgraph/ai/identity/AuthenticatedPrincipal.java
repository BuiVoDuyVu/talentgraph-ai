package com.talentgraph.ai.identity;

import java.util.UUID;

public record AuthenticatedPrincipal(ActorView actor, UUID sessionId, long epoch) {
    public UUID accountId() {
        return actor.accountId();
    }

    public ActorRole role() {
        return actor.role();
    }
}
