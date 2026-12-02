package com.talentgraph.ai.shared.ports;

import java.util.UUID;

/**
 * Shared SPI verifying active company enablement and active recruiter membership inside an existing read transaction.
 */
public interface CompanyScopeAuthorizer {
    void requireActiveCompanyMember(UUID companyId, UUID recruiterAccountId);
}
