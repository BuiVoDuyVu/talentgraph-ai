package com.talentgraph.ai.discovery;

import static com.talentgraph.ai.shared.api.ContractValidation.requireOnlyQueryParams;

import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader.ProfileProjection;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class DiscoveryController {
    private final DiscoveryProfileReadService profileReads;

    DiscoveryController(DiscoveryProfileReadService profileReads) {
        this.profileReads = profileReads;
    }

    @GetMapping("/companies/{companyId}/profiles/{profileId}")
    ResponseEntity<ProfileProjection> getEligibleProfile(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID companyId,
            @PathVariable UUID profileId) {
        requireOnlyQueryParams(request, Set.of());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(profileReads.getEligibleProfile(principal, companyId, profileId));
    }
}
