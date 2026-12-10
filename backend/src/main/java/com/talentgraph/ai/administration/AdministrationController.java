package com.talentgraph.ai.administration;

import static com.talentgraph.ai.shared.api.ContractValidation.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.talentgraph.ai.administration.AdministrationService.*;
import com.talentgraph.ai.administration.AuditTrailService.AuditView;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.recruitment.RecruitmentModels;
import com.talentgraph.ai.recruitment.RecruitmentModels.CompanyControlView;
import com.talentgraph.ai.recruitment.RecruitmentModels.JobView;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.PageResponse;
import com.talentgraph.ai.shared.ports.AiUsageAdminPort.CostEntry;
import com.talentgraph.ai.shared.ports.ScreeningAdminPort;
import com.talentgraph.ai.shared.ports.ScreeningAdminPort.ScreeningReviewItem;
import com.talentgraph.ai.shared.ports.ScreeningAdminPort.ScreeningSummary;
import com.talentgraph.ai.shared.web.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin")
class AdministrationController {

    private static final Set<String> ACCOUNT_CONTROL_FIELDS = Set.of(
        "enabled",
        "expectedSessionEpoch",
        "reasonCode"
    );
    private static final Set<String> COMPANY_CONTROL_FIELDS = Set.of(
        "enabled",
        "expectedRevision",
        "reasonCode"
    );
    private static final Set<String> MODERATE_JOB_FIELDS = Set.of(
        "expectedRevision",
        "contentRevision",
        "reasonCode"
    );
    private static final Set<String> SCREENING_DECISION_FIELDS = Set.of(
        "expectedProcessingJobId",
        "decision",
        "reasonCode"
    );
    private static final Set<String> PAGE_ONLY_PARAMS = Set.of("cursor", "limit");
    private static final String USAGE_PAGE_LIMIT = "(?:[1-9][0-9]?|100)";
    private static final Set<String> JOB_MOD_PARAMS = Set.of("state", "cursor", "limit");
    private static final Set<String> SCREENING_QUEUE_PARAMS = Set.of("status", "cursor", "limit");
    private static final Set<String> AUDIT_LIST_PARAMS = Set.of(
        "action",
        "targetToken",
        "from",
        "to",
        "cursor",
        "limit"
    );
    private static final Set<String> REASON_CODES = Set.of(
        "POLICY_VIOLATION",
        "SYNTHETIC_CHECK_FAILED",
        "CONTENT_REVIEW_CLEARED",
        "ACCESS_RESTORED"
    );
    private static final Set<String> ALL_SCREENING_REASON_CODES = Set.of(
        "HUMAN_VERIFIED_VALID",
        "CONTENT_REVIEW_CLEARED",
        "CONFIRMED_SPAM",
        "CONFIRMED_UNSAFE",
        "CONFIRMED_INVALID_FILE",
        "CONFIRMED_NON_RESUME",
        "POLICY_VIOLATION",
        "SYNTHETIC_CHECK_FAILED"
    );

    private final AdministrationService adminService;
    private final AuditTrailService auditService;

    AdministrationController(AdministrationService adminService, AuditTrailService auditService) {
        this.adminService = adminService;
        this.auditService = auditService;
    }

    @GetMapping("/ai-usage")
    ResponseEntity<AiUsageSummaryView> getAiUsage(HttpServletRequest request) {
        requireAiUsageQueryParams(request, Set.of());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(adminService.getAiUsage());
    }

    @GetMapping("/ai-usage/entries")
    ResponseEntity<PageResponse<CostEntry>> listAiUsageEntries(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal
    ) {
        requireAiUsageQueryParams(request, PAGE_ONLY_PARAMS);
        String rawLimit = request.getParameter("limit");
        if (rawLimit != null && !rawLimit.matches(USAGE_PAGE_LIMIT)) throw ApiException.invalidField("limit");
        Integer limit = rawLimit == null ? null : Integer.valueOf(rawLimit);
        var page = adminService.listAiUsageEntries(principal, request.getParameter("cursor"), limit);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page);
    }

    private static void requireAiUsageQueryParams(HttpServletRequest request, Set<String> allowed) {
        try {
            requireOnlyQueryParams(request, allowed);
        } catch (ApiException invalid) {
            if (invalid.code() != ApiErrorCode.INVALID_REQUEST) throw invalid;
            throw ApiException.invalidField("query");
        }
    }

    @GetMapping("/moderation/accounts")
    ResponseEntity<PageResponse<AccountControlView>> listAccounts(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) Integer limit
    ) {
        requireOnlyQueryParams(request, PAGE_ONLY_PARAMS);
        var page = adminService.listAccounts(principal, cursor, limit);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page);
    }

    @PatchMapping(path = "/accounts/{accountId}", consumes = "application/json")
    ResponseEntity<AccountResultView> moderateAccount(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @RequestAttribute(CorrelationIdFilter.ATTRIBUTE) UUID correlationId,
        @PathVariable UUID accountId,
        @RequestBody JsonNode body
    ) {
        requireOnlyQueryParams(request, Set.of());
        requireOnlyFields(body, ACCOUNT_CONTROL_FIELDS);
        boolean enabled = requireBoolean(body.get("enabled"), "enabled");
        long expectedSessionEpoch = requireNonNegativeLong(
            body.get("expectedSessionEpoch"),
            "expectedSessionEpoch"
        );
        String reasonCode = requireEnum(body.get("reasonCode"), "reasonCode", REASON_CODES);
        var result = adminService.moderateAccount(
            principal,
            accountId,
            enabled,
            expectedSessionEpoch,
            reasonCode,
            correlationId
        );
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }

    @GetMapping("/moderation/companies")
    ResponseEntity<PageResponse<CompanyControlView>> listCompanies(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) Integer limit
    ) {
        requireOnlyQueryParams(request, PAGE_ONLY_PARAMS);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(adminService.listCompanies(principal, cursor, limit));
    }

    @PatchMapping(path = "/companies/{companyId}", consumes = "application/json")
    ResponseEntity<CompanyResultView> moderateCompany(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @RequestAttribute(CorrelationIdFilter.ATTRIBUTE) UUID correlationId,
        @PathVariable UUID companyId,
        @RequestBody JsonNode body
    ) {
        requireOnlyQueryParams(request, Set.of());
        requireOnlyFields(body, COMPANY_CONTROL_FIELDS);
        boolean enabled = requireBoolean(body.get("enabled"), "enabled");
        long expectedRevision = requireNonNegativeLong(body.get("expectedRevision"), "expectedRevision");
        String reasonCode = requireEnum(body.get("reasonCode"), "reasonCode", REASON_CODES);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                adminService.moderateCompany(
                    principal,
                    companyId,
                    enabled,
                    expectedRevision,
                    reasonCode,
                    correlationId
                )
            );
    }

    @GetMapping("/moderation/jobs")
    ResponseEntity<PageResponse<JobView>> listJobs(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @RequestParam(required = false) String state,
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) Integer limit
    ) {
        requireOnlyQueryParams(request, JOB_MOD_PARAMS);
        String cleanState = null;
        if (state != null) {
            if (!RecruitmentModels.JOB_STATES.contains(state)) {
                throw ApiException.invalidField("state");
            }
            cleanState = state;
        }
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(adminService.listJobs(principal, cleanState, cursor, limit));
    }

    @PostMapping(path = "/jobs/{jobId}/clearance", consumes = "application/json")
    ResponseEntity<JobModerationResultView> clearJob(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @RequestAttribute(CorrelationIdFilter.ATTRIBUTE) UUID correlationId,
        @PathVariable UUID jobId,
        @RequestBody JsonNode body
    ) {
        requireOnlyQueryParams(request, Set.of());
        requireOnlyFields(body, MODERATE_JOB_FIELDS);
        long expectedRevision = requireNonNegativeLong(body.get("expectedRevision"), "expectedRevision");
        long contentRevision = requireNonNegativeLong(body.get("contentRevision"), "contentRevision");
        String reasonCode = requireEnum(body.get("reasonCode"), "reasonCode", REASON_CODES);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                adminService.clearJob(
                    principal,
                    jobId,
                    expectedRevision,
                    contentRevision,
                    reasonCode,
                    correlationId
                )
            );
    }

    @PostMapping(path = "/jobs/{jobId}/suppression", consumes = "application/json")
    ResponseEntity<JobModerationResultView> suppressJob(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @RequestAttribute(CorrelationIdFilter.ATTRIBUTE) UUID correlationId,
        @PathVariable UUID jobId,
        @RequestBody JsonNode body
    ) {
        requireOnlyQueryParams(request, Set.of());
        requireOnlyFields(body, MODERATE_JOB_FIELDS);
        long expectedRevision = requireNonNegativeLong(body.get("expectedRevision"), "expectedRevision");
        long contentRevision = requireNonNegativeLong(body.get("contentRevision"), "contentRevision");
        String reasonCode = requireEnum(body.get("reasonCode"), "reasonCode", REASON_CODES);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                adminService.suppressJob(
                    principal,
                    jobId,
                    expectedRevision,
                    contentRevision,
                    reasonCode,
                    correlationId
                )
            );
    }

    @GetMapping("/audit-events")
    ResponseEntity<PageResponse<AuditView>> listAuditEvents(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @RequestParam(required = false) String action,
        @RequestParam(required = false) String targetToken,
        @RequestParam(required = false) String from,
        @RequestParam(required = false) String to,
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) Integer limit
    ) {
        requireOnlyQueryParams(request, AUDIT_LIST_PARAMS);
        String cleanAction = action == null ? null : normalizeText(action, "action", 1, 200);
        String cleanToken = targetToken == null ? null : normalizeText(targetToken, "targetToken", 1, 200);
        Instant fromInstant = parseBoundedOptionalInstant(from, "from");
        Instant toInstant = parseBoundedOptionalInstant(to, "to");
        var page = auditService.listRedacted(
            principal.accountId(),
            cleanAction,
            cleanToken,
            fromInstant,
            toInstant,
            cursor,
            limit
        );
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page);
    }

    @GetMapping("/screening/summary")
    ResponseEntity<ScreeningSummary> getScreeningSummary(HttpServletRequest request) {
        requireOnlyQueryParams(request, Set.of());
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(adminService.getScreeningSummary());
    }

    @GetMapping("/screening/review-queue")
    ResponseEntity<PageResponse<ScreeningReviewItem>> listScreeningReviewQueue(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @RequestParam(required = false) String status,
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) Integer limit
    ) {
        requireOnlyQueryParams(request, SCREENING_QUEUE_PARAMS);
        String cleanStatus = null;
        if (status != null) {
            if (!ScreeningAdminPort.SCREENING_STATUSES.contains(status)) {
                throw ApiException.invalidField("status");
            }
            cleanStatus = status;
        }
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(adminService.listScreeningReviewQueue(principal, cleanStatus, cursor, limit));
    }

    @PostMapping(path = "/screening/{resumeId}/decision", consumes = "application/json")
    ResponseEntity<ScreeningReviewItem> decideScreening(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @RequestAttribute(CorrelationIdFilter.ATTRIBUTE) UUID correlationId,
        @PathVariable UUID resumeId,
        @RequestBody JsonNode body
    ) {
        requireOnlyQueryParams(request, Set.of());
        requireOnlyFields(body, SCREENING_DECISION_FIELDS);
        UUID expectedProcessingJobId = requireUuid(
            body.get("expectedProcessingJobId"),
            "expectedProcessingJobId"
        );
        String decision = requireEnum(
            body.get("decision"),
            "decision",
            ScreeningAdminPort.SCREENING_DECISIONS
        );
        String reasonCode = requireEnum(body.get("reasonCode"), "reasonCode", ALL_SCREENING_REASON_CODES);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                adminService.decideScreening(
                    principal,
                    resumeId,
                    expectedProcessingJobId,
                    decision,
                    reasonCode,
                    correlationId
                )
            );
    }
}
