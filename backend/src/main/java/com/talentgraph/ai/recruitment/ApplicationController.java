package com.talentgraph.ai.recruitment;

import static com.talentgraph.ai.shared.api.ContractValidation.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.recruitment.ApplicationModels.*;
import com.talentgraph.ai.recruitment.RecruitmentModels.JobPublic;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.PageResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class ApplicationController {
    private static final Set<String> APPLY_FIELDS = Set.of("contentRevision");
    private static final Set<String> PAGE_PARAMS = Set.of("cursor", "limit");
    private static final Set<String> MY_APPS_PARAMS = Set.of("stage", "cursor", "limit");

    private final ApplicationService applications;

    ApplicationController(ApplicationService applications) {
        this.applications = applications;
    }

    @PutMapping("/saved-jobs/{jobId}")
    ResponseEntity<Void> saveJob(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID jobId) {
        requireOnlyQueryParams(request, Set.of());
        requireEmptyBody(request);
        applications.saveJob(principal, jobId);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @DeleteMapping("/saved-jobs/{jobId}")
    ResponseEntity<Void> unsaveJob(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID jobId) {
        requireOnlyQueryParams(request, Set.of());
        requireEmptyBody(request);
        applications.unsaveJob(principal, jobId);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping("/saved-jobs")
    ResponseEntity<PageResponse<JobPublic>> listSavedJobs(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        requireOnlyQueryParams(request, PAGE_PARAMS);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(applications.listSavedJobs(principal, cursor, limit));
    }

    @PostMapping(path = "/jobs/{jobId}/applications", consumes = "application/json")
    ResponseEntity<ApplicationView> submitApplication(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID jobId,
            @RequestHeader(value = "Idempotency-Key", required = false) String rawIdempotencyKey,
            @RequestBody JsonNode body) {
        requireOnlyQueryParams(request, Set.of());
        UUID idempotencyKey = parseIdempotencyHeader(rawIdempotencyKey);
        requireOnlyFields(body, APPLY_FIELDS);
        long contentRevision = requireNonNegativeLong(body.get("contentRevision"), "contentRevision");
        var outcome = applications.submitApplication(principal, jobId, idempotencyKey, contentRevision);
        return ResponseEntity.status(outcome.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .cacheControl(CacheControl.noStore())
                .body(outcome.application());
    }

    @GetMapping("/me/applications")
    ResponseEntity<PageResponse<ApplicationView>> listMyApplications(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @RequestParam(required = false) String stage,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        requireOnlyQueryParams(request, MY_APPS_PARAMS);
        String cleanStage = null;
        if (stage != null) {
            if (!ApplicationModels.STAGES.contains(stage)) {
                throw ApiException.invalidField("stage");
            }
            cleanStage = stage;
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(applications.listMyApplications(principal, cleanStage, cursor, limit));
    }

    @GetMapping("/me/applications/{applicationId}")
    ResponseEntity<ApplicationView> getMyApplication(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID applicationId) {
        requireOnlyQueryParams(request, Set.of());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(applications.getMyApplication(principal, applicationId));
    }

    @GetMapping("/me/dashboard")
    ResponseEntity<DashboardCounts> getMyDashboard(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal) {
        requireOnlyQueryParams(request, Set.of());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(applications.getMyDashboard(principal));
    }

    private static UUID parseIdempotencyHeader(String raw) {
        if (raw == null) {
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
