package com.talentgraph.ai.administration;

import static com.talentgraph.ai.shared.api.ContractValidation.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.talentgraph.ai.administration.AdministrationService.*;
import com.talentgraph.ai.administration.AuditTrailService.AuditView;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.shared.api.PageResponse;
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
    private static final Set<String> ACCOUNT_CONTROL_FIELDS = Set.of("enabled", "expectedSessionEpoch", "reasonCode");
    private static final Set<String> ACCOUNT_LIST_PARAMS = Set.of("cursor", "limit");
    private static final Set<String> AUDIT_LIST_PARAMS = Set.of("action", "targetToken", "from", "to", "cursor", "limit");
    private static final Set<String> REASON_CODES = Set.of(
            "POLICY_VIOLATION", "SYNTHETIC_CHECK_FAILED", "CONTENT_REVIEW_CLEARED", "ACCESS_RESTORED");

    private final AdministrationService adminService;
    private final AuditTrailService auditService;

    AdministrationController(AdministrationService adminService, AuditTrailService auditService) {
        this.adminService = adminService;
        this.auditService = auditService;
    }

    @GetMapping("/moderation/accounts")
    ResponseEntity<PageResponse<AccountControlView>> listAccounts(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        requireOnlyQueryParams(request, ACCOUNT_LIST_PARAMS);
        var page = adminService.listAccounts(principal, cursor, limit);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page);
    }

    @PatchMapping(path = "/accounts/{accountId}", consumes = "application/json")
    ResponseEntity<AccountResultView> moderateAccount(
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @RequestAttribute(CorrelationIdFilter.ATTRIBUTE) UUID correlationId,
            @PathVariable UUID accountId,
            @RequestBody JsonNode body) {
        requireOnlyFields(body, ACCOUNT_CONTROL_FIELDS);
        boolean enabled = requireBoolean(body.get("enabled"), "enabled");
        long expectedSessionEpoch = requireNonNegativeLong(body.get("expectedSessionEpoch"), "expectedSessionEpoch");
        String reasonCode = requireEnum(body.get("reasonCode"), "reasonCode", REASON_CODES);
        var result = adminService.moderateAccount(
                principal, accountId, enabled, expectedSessionEpoch, reasonCode, correlationId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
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
            @RequestParam(required = false) Integer limit) {
        requireOnlyQueryParams(request, AUDIT_LIST_PARAMS);
        String cleanAction = action == null ? null : normalizeText(action, "action", 1, 200);
        String cleanToken = targetToken == null ? null : normalizeText(targetToken, "targetToken", 1, 200);
        Instant fromInstant = parseBoundedOptionalInstant(from, "from");
        Instant toInstant = parseBoundedOptionalInstant(to, "to");
        var page = auditService.listRedacted(principal.accountId(), cleanAction, cleanToken,
                fromInstant, toInstant, cursor, limit);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page);
    }
}
