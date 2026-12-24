package com.talentgraph.ai.shared.ports;

import java.util.UUID;

public interface DiscoveryCacheInvalidationPort {
    void profile(UUID profileId);
    void company(UUID companyId);
    void account(UUID accountId);
    void membership(UUID companyId, UUID accountId);
    void corpus(boolean jobs);
    void replay();
}
