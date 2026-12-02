package com.talentgraph.ai.recruitment;

import static com.talentgraph.ai.shared.api.ContractValidation.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.recruitment.ApplicationModels.*;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.PageResponse;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader.ProfileProjection;
import com.talentgraph.ai.shared.web.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/companies/{companyId}")
class PipelineController {
    private static final Set<String> APPS_PARAMS = Set.of("jobId", "stage", "cursor", "limit");
    private static final Set<String> PAGE_PARAMS = Set.of("cursor", "limit");
    private static final Set<String> STAGE_COMMAND_FIELDS = Set.of("commandId", "expectedRevision", "targetStage");

    private final PipelineService pipeline;

    PipelineController(PipelineService pipeline) {
        this.pipeline = pipeline;
    }

    @GetMapping("/applications")
    ResponseEntity<PageResponse<ApplicationView>> listApplications(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID companyId,
            @RequestParam(required = false) String jobId,
            @RequestParam(required = false) String stage,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        requireOnlyQueryParams(request, APPS_PARAMS);
        UUID parsedJobId = jobId == null ? null : parseUuidParam(jobId, "jobId");
        String cleanStage = null;
        if (stage != null) {
            if (!ApplicationModels.STAGES.contains(stage)) {
                throw ApiException.invalidField("stage");
            }
            cleanStage = stage;
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(pipeline.listCompanyApplications(principal, companyId, parsedJobId, cleanStage, cursor, limit));
    }

    @GetMapping("/applications/{applicationId}")
    ResponseEntity<ApplicationView> getApplication(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID companyId,
            @PathVariable UUID applicationId) {
        requireOnlyQueryParams(request, Set.of());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(pipeline.getCompanyApplication(principal, companyId, applicationId));
    }

    @PostMapping(path = "/applications/{applicationId}/stages", consumes = "application/json")
    ResponseEntity<StageEventView> transitionStage(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @RequestAttribute(CorrelationIdFilter.ATTRIBUTE) UUID correlationId,
            @PathVariable UUID companyId,
            @PathVariable UUID applicationId,
            @RequestBody JsonNode body) {
        requireOnlyQueryParams(request, Set.of());
        requireOnlyFields(body, STAGE_COMMAND_FIELDS);
        UUID commandId = requireUuid(body.get("commandId"), "commandId");
        long expectedRevision = requireNonNegativeLong(body.get("expectedRevision"), "expectedRevision");
        String targetStage = requireEnum(body.get("targetStage"), "targetStage", ApplicationModels.STAGES);

        var outcome = pipeline.transitionStage(
                principal, companyId, applicationId, commandId, expectedRevision, targetStage, correlationId);
        HttpStatus status = outcome.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(outcome.event());
    }

    @GetMapping("/dashboard")
    ResponseEntity<DashboardCounts> getDashboard(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID companyId) {
        requireOnlyQueryParams(request, Set.of());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(pipeline.getCompanyDashboard(principal, companyId));
    }

    @GetMapping("/jobs/{jobId}/screening-summary")
    ResponseEntity<JobScreeningSummary> getJobScreeningSummary(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID companyId,
            @PathVariable UUID jobId) {
        requireOnlyQueryParams(request, Set.of());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(pipeline.getJobScreeningSummary(principal, companyId, jobId));
    }

    @GetMapping("/shortlist")
    ResponseEntity<PageResponse<ProfileProjection>> listShortlist(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID companyId,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        requireOnlyQueryParams(request, PAGE_PARAMS);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(pipeline.listShortlist(principal, companyId, cursor, limit));
    }

    @PutMapping("/shortlist/{profileId}")
    ResponseEntity<Void> addToShortlist(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID companyId,
            @PathVariable UUID profileId) {
        requireOnlyQueryParams(request, Set.of());
        requireEmptyBody(request);
        pipeline.addToShortlist(principal, companyId, profileId);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @DeleteMapping("/shortlist/{profileId}")
    ResponseEntity<Void> removeFromShortlist(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID companyId,
            @PathVariable UUID profileId) {
        requireOnlyQueryParams(request, Set.of());
        requireEmptyBody(request);
        pipeline.removeFromShortlist(principal, companyId, profileId);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
