package com.talentgraph.ai.discovery;

import static com.talentgraph.ai.shared.api.ContractValidation.requireOnlyQueryParams;

import com.talentgraph.ai.discovery.MatchingModels.Explanation;
import com.talentgraph.ai.discovery.MatchingModels.Recommendation;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.PageResponse;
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
    private final KeywordSearchService search;
    private final JobRecommendationService recommendations;

    DiscoveryController(
        DiscoveryProfileReadService profileReads,
        KeywordSearchService search,
        JobRecommendationService recommendations
    ) {
        this.profileReads = profileReads;
        this.search = search;
        this.recommendations = recommendations;
    }

    @GetMapping("/search/jobs")
    ResponseEntity<KeywordSearchResponse<JobPublic>> searchJobs(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(search.jobs(principal, request.getParameterMap()));
    }

    @GetMapping("/companies/{companyId}/search/profiles")
    ResponseEntity<KeywordSearchResponse<ProfileProjection>> searchProfiles(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @PathVariable UUID companyId
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(search.profiles(principal, companyId, request.getParameterMap()));
    }

    @GetMapping("/companies/{companyId}/profiles/{profileId}")
    ResponseEntity<ProfileProjection> getEligibleProfile(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID profileId
    ) {
        requireOnlyQueryParams(request, Set.of());
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(profileReads.getEligibleProfile(principal, companyId, profileId));
    }

    @GetMapping("/recommendations/jobs")
    ResponseEntity<PageResponse<Recommendation>> recommendJobs(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(recommendations.recommendJobs(principal, request.getParameterMap()));
    }

    @GetMapping("/recommendations/jobs/{jobId}/explanation")
    ResponseEntity<Explanation> explainJob(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @PathVariable String jobId
    ) {
        requireOnlyQueryParams(request, Set.of());
        UUID parsedJobId = parseCanonicalPathUuid(jobId);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(recommendations.explainJob(principal, parsedJobId));
    }

    private static UUID parseCanonicalPathUuid(String raw) {
        if (raw == null || raw.length() != 36) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST, null);
        }
        try {
            UUID parsed = UUID.fromString(raw);
            if (!parsed.toString().equalsIgnoreCase(raw)) {
                throw new ApiException(ApiErrorCode.INVALID_REQUEST, null);
            }
            return parsed;
        } catch (IllegalArgumentException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST, null);
        }
    }
}
