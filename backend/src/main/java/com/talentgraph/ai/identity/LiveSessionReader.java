package com.talentgraph.ai.identity;

import org.springframework.stereotype.Service;

/** Allows callers to recheck account and session liveness in their read-only snapshot. */
@Service
public class LiveSessionReader {

    private final IdentityService identity;

    LiveSessionReader(IdentityService identity) {
        this.identity = identity;
    }

    public void requireLive(AuthenticatedPrincipal principal) {
        identity.requireLive(principal);
    }
}
