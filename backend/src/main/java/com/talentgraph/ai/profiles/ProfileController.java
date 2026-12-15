package com.talentgraph.ai.profiles;

import static com.talentgraph.ai.shared.api.ContractValidation.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.profiles.ProfileService.*;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/profile")
class ProfileController {

    private static final Set<String> CREATE_FIELDS = Set.of(
        "headline",
        "location",
        "experienceBand",
        "syntheticFixture"
    );
    private static final Set<String> PATCH_FIELDS = Set.of(
        "expectedRevision",
        "headline",
        "location",
        "experienceBand",
        "discoveryOptIn",
        "syntheticFixture"
    );
    private static final Set<String> FACT_FIELDS = Set.of(
        "expectedRevision",
        "action",
        "factType",
        "value",
        "assertionStatus",
        "canonicalSkillId",
        "taxonomyVersion",
        "extractionId",
        "evidencePath"
    );

    private final ProfileService profiles;

    ProfileController(ProfileService profiles) {
        this.profiles = profiles;
    }

    @PostMapping(consumes = "application/json")
    ResponseEntity<ProfileView> create(
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @RequestBody JsonNode body
    ) {
        requireOnlyFields(body, CREATE_FIELDS);
        String headline = requireText(body.get("headline"), "headline", 1, 200);
        String location = optionalText(body.get("location"), "location", 1, 200);
        String experienceBand = parseOptionalBand(body.get("experienceBand"));
        boolean syntheticDeclaration = requireBoolean(body.get("syntheticFixture"), "syntheticFixture");
        var created = profiles.createProfile(
            principal,
            headline,
            location,
            experienceBand,
            syntheticDeclaration
        );
        return ResponseEntity.status(HttpStatus.CREATED)
            .cacheControl(CacheControl.noStore())
            .header(HttpHeaders.ETAG, formatEtag(created.revision()))
            .body(created);
    }

    @GetMapping
    ResponseEntity<ProfileView> get(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal
    ) {
        requireOnlyQueryParams(request, Set.of());
        var view = profiles.getProfile(principal.accountId());
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .header(HttpHeaders.ETAG, formatEtag(view.revision()))
            .body(view);
    }

    @PatchMapping(consumes = "application/json")
    ResponseEntity<ProfileView> patch(
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @RequestBody JsonNode body
    ) {
        requireOnlyFields(body, PATCH_FIELDS);
        long expectedRevision = requireNonNegativeLong(body.get("expectedRevision"), "expectedRevision");
        boolean hasHeadline = body.has("headline");
        boolean hasLocation = body.has("location");
        boolean hasBand = body.has("experienceBand");
        boolean hasOptIn = body.has("discoveryOptIn");
        boolean hasSynthetic = body.has("syntheticFixture");
        if (!hasHeadline && !hasLocation && !hasBand && !hasOptIn && !hasSynthetic) {
            throw new ApiException(ApiErrorCode.INVALID_VALUE, null);
        }
        String headline = hasHeadline ? requireText(body.get("headline"), "headline", 1, 200) : null;
        String location = hasLocation ? optionalText(body.get("location"), "location", 1, 200) : null;
        String band = hasBand ? parseOptionalBand(body.get("experienceBand")) : null;
        Boolean optIn = hasOptIn ? requireBoolean(body.get("discoveryOptIn"), "discoveryOptIn") : null;
        Boolean synthetic = hasSynthetic
            ? requireBoolean(body.get("syntheticFixture"), "syntheticFixture")
            : null;
        var updated = profiles.patchProfile(
            principal,
            new ProfilePatchCommand(
                expectedRevision,
                hasHeadline,
                headline,
                hasLocation,
                location,
                hasBand,
                band,
                hasOptIn,
                optIn,
                hasSynthetic,
                synthetic
            )
        );
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .header(HttpHeaders.ETAG, formatEtag(updated.revision()))
            .body(updated);
    }

    @PostMapping(path = "/facts", consumes = "application/json")
    ResponseEntity<FactResultView> createFact(
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @RequestBody JsonNode body
    ) {
        var cmd = parseFactWrite(body);
        var result = profiles.createFact(principal, cmd);
        return ResponseEntity.status(HttpStatus.CREATED)
            .cacheControl(CacheControl.noStore())
            .header(HttpHeaders.ETAG, formatEtag(result.revision()))
            .body(result);
    }

    @PutMapping(path = "/facts/{factId}", consumes = "application/json")
    ResponseEntity<FactResultView> updateFact(
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @PathVariable UUID factId,
        @RequestBody JsonNode body
    ) {
        var cmd = parseFactWrite(body);
        var result = profiles.updateFact(principal, factId, cmd);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .header(HttpHeaders.ETAG, formatEtag(result.revision()))
            .body(result);
    }

    @DeleteMapping(path = "/facts/{factId}")
    ResponseEntity<Void> deleteFact(
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @PathVariable UUID factId,
        @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch
    ) {
        long expectedRevision = parseIfMatchRevision(ifMatch);
        long newRevision = profiles.deleteFact(principal, factId, expectedRevision);
        return ResponseEntity.noContent()
            .cacheControl(CacheControl.noStore())
            .header(HttpHeaders.ETAG, formatEtag(newRevision))
            .build();
    }

    private static String parseOptionalBand(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        return requireEnum(node, "experienceBand", ProfileService.BANDS);
    }

    private static FactWriteCommand parseFactWrite(JsonNode body) {
        requireOnlyFields(body, FACT_FIELDS);
        long expectedRevision = requireNonNegativeLong(body.get("expectedRevision"), "expectedRevision");
        String action = requireEnum(body.get("action"), "action", ProfileService.FACT_ACTIONS);
        String factType = requireEnum(body.get("factType"), "factType", ProfileService.FACT_TYPES);
        String value = requireText(body.get("value"), "value", 1, 200);
        String assertionStatus = requireEnum(
            body.get("assertionStatus"),
            "assertionStatus",
            ProfileService.ASSERTION_STATUSES
        );
        UUID canonicalSkillId = optionalUuid(body.get("canonicalSkillId"), "canonicalSkillId");
        String taxonomyVersion = optionalTaxonomyVersion(body.get("taxonomyVersion"));
        UUID extractionId = optionalUuid(body.get("extractionId"), "extractionId");
        String evidencePath = parseRawOptionalPointer(body.get("evidencePath"));
        return new FactWriteCommand(
            expectedRevision,
            action,
            factType,
            value,
            assertionStatus,
            canonicalSkillId,
            taxonomyVersion,
            extractionId,
            evidencePath
        );
    }

    private static String parseRawOptionalPointer(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (!node.isTextual()) {
            throw ApiException.invalidField("evidencePath");
        }
        String raw = node.textValue();
        if (
            raw.isEmpty() ||
            raw.codePoints().anyMatch(Character::isISOControl) ||
            raw.codePointCount(0, raw.length()) > 200
        ) {
            throw ApiException.invalidField("evidencePath");
        }
        return raw;
    }
}
