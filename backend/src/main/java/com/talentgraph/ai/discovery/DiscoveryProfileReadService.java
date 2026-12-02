package com.talentgraph.ai.discovery;

import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.shared.ports.CompanyScopeAuthorizer;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader.ProfileProjection;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DiscoveryProfileReadService {
    private final CompanyScopeAuthorizer companyScope;
    private final ProfileProjectionReader projections;

    public DiscoveryProfileReadService(CompanyScopeAuthorizer companyScope, ProfileProjectionReader projections) {
        this.companyScope = companyScope;
        this.projections = projections;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ProfileProjection getEligibleProfile(AuthenticatedPrincipal recruiter, UUID companyId, UUID profileId) {
        companyScope.requireActiveCompanyMember(companyId, recruiter.accountId());
        return projections.requireEligibleProjection(profileId);
    }
}
