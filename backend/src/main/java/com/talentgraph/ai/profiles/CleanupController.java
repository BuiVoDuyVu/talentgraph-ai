package com.talentgraph.ai.profiles;

import static com.talentgraph.ai.shared.api.ApiErrorCode.INVALID_REQUEST;
import static com.talentgraph.ai.shared.api.ContractValidation.parseUuidParam;
import static com.talentgraph.ai.shared.api.ContractValidation.requireEmptyBody;
import static com.talentgraph.ai.shared.api.ContractValidation.requireOnlyQueryParams;

import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.profiles.CleanupModels.CleanupReceiptView;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.PageResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Candidate deletion & cleanup receipt routes (FR-18 / UC-14, Guard.Candidate).
 */
@RestController
@RequestMapping("/api/v1")
class CleanupController {
    private static final Set<String> CLEANUPS_LIST_PARAMS = Set.of("cursor", "limit", "targetScope", "targetId");

    private final CleanupService cleanups;

    CleanupController(CleanupService cleanups) {
        this.cleanups = cleanups;
    }

    @DeleteMapping("/profile")
    ResponseEntity<CleanupReceiptView> deleteProfile(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @RequestHeader(value = "X-Profile-Id", required = false) String rawProfileId) {
        requireOnlyQueryParams(request, Set.of());
        requireEmptyBody(request);
        UUID targetProfileId = parseRequiredHeaderUuid(rawProfileId);
        var outcome = cleanups.requestProfileDeletion(principal, targetProfileId);
        return ResponseEntity.status(outcome.completed() ? HttpStatus.OK : HttpStatus.ACCEPTED)
                .cacheControl(CacheControl.noStore())
                .body(outcome.receipt());
    }

    @DeleteMapping("/resumes/{resumeId}")
    ResponseEntity<CleanupReceiptView> deleteResume(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID resumeId) {
        requireOnlyQueryParams(request, Set.of());
        requireEmptyBody(request);
        var outcome = cleanups.requestResumeDeletion(principal, resumeId);
        return ResponseEntity.status(outcome.completed() ? HttpStatus.OK : HttpStatus.ACCEPTED)
                .cacheControl(CacheControl.noStore())
                .body(outcome.receipt());
    }

    @GetMapping("/cleanups")
    ResponseEntity<PageResponse<CleanupReceiptView>> listCleanups(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @RequestParam(required = false) String targetScope,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        requireOnlyQueryParams(request, CLEANUPS_LIST_PARAMS);
        boolean hasScope = targetScope != null;
        boolean hasId = targetId != null;
        if (hasScope != hasId) {
            throw ApiException.invalidField(hasScope ? "targetId" : "targetScope");
        }
        String validatedScope = null;
        UUID validatedTargetId = null;
        if (hasScope) {
            if (!CleanupModels.TARGET_SCOPES.contains(targetScope)) {
                throw ApiException.invalidField("targetScope");
            }
            validatedScope = targetScope;
            validatedTargetId = parseUuidParam(targetId, "targetId");
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(cleanups.listCleanups(principal, validatedScope, validatedTargetId, cursor, limit));
    }

    @GetMapping("/cleanups/{cleanupId}")
    ResponseEntity<CleanupReceiptView> getCleanup(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID cleanupId) {
        requireOnlyQueryParams(request, Set.of());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(cleanups.getCleanup(principal, cleanupId));
    }

    private static UUID parseRequiredHeaderUuid(String raw) {
        if (raw == null) {
            throw new ApiException(INVALID_REQUEST, null);
        }
        try {
            UUID parsed = UUID.fromString(raw);
            if (!parsed.toString().equalsIgnoreCase(raw)) {
                throw new ApiException(INVALID_REQUEST, null);
            }
            return parsed;
        } catch (IllegalArgumentException invalid) {
            throw new ApiException(INVALID_REQUEST, null);
        }
    }
}
