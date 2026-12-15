package com.talentgraph.ai.recruitment;

import static com.talentgraph.ai.recruitment.RecruitmentModels.*;
import static com.talentgraph.ai.shared.api.ContractValidation.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.recruitment.CompanyAndJobService.*;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.PageResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class RecruitmentController {

    private static final Set<String> COMPANY_CREATE_FIELDS = Set.of("name", "description");
    private static final Set<String> COMPANY_PATCH_FIELDS = Set.of("expectedRevision", "name", "description");
    private static final Set<String> JOB_INPUT_FIELDS = Set.of(
        "title",
        "description",
        "requirementsText",
        "requirements",
        "location",
        "employmentType",
        "experienceBand"
    );
    private static final Set<String> JOB_EDIT_FIELDS = Set.of(
        "expectedRevision",
        "title",
        "description",
        "requirementsText",
        "requirements",
        "location",
        "employmentType",
        "experienceBand"
    );
    private static final Set<String> REQUIREMENT_FIELDS = Set.of(
        "canonicalSkillId",
        "taxonomyVersion",
        "priority",
        "minimumLevel"
    );
    private static final Set<String> REVISION_ONLY_FIELDS = Set.of("expectedRevision");
    private static final Set<String> PAGE_PARAMS = Set.of("cursor", "limit");
    private static final Set<String> BROWSE_PARAMS = Set.of(
        "query",
        "skills",
        "experienceBand",
        "location",
        "employmentType",
        "cursor",
        "limit"
    );

    private final CompanyAndJobService recruitment;

    RecruitmentController(CompanyAndJobService recruitment) {
        this.recruitment = recruitment;
    }

    @PostMapping(path = "/companies", consumes = "application/json")
    ResponseEntity<CompanyView> createCompany(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @RequestBody JsonNode body
    ) {
        requireOnlyQueryParams(request, Set.of());
        requireOnlyFields(body, COMPANY_CREATE_FIELDS);
        String name = requireText(body.get("name"), "name", 1, 200);
        String description = requireMultilineText(body.get("description"), "description", 1, 4000);
        var created = recruitment.createCompany(principal, name, description);
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(created);
    }

    @GetMapping("/companies/{companyId}")
    ResponseEntity<CompanyPublic> getPublicCompany(HttpServletRequest request, @PathVariable UUID companyId) {
        requireOnlyQueryParams(request, Set.of());
        return ResponseEntity.ok(recruitment.getPublicCompany(companyId));
    }

    @PatchMapping(path = "/companies/{companyId}", consumes = "application/json")
    ResponseEntity<CompanyView> patchCompany(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @PathVariable UUID companyId,
        @RequestBody JsonNode body
    ) {
        requireOnlyQueryParams(request, Set.of());
        requireOnlyFields(body, COMPANY_PATCH_FIELDS);
        long expectedRevision = requireNonNegativeLong(body.get("expectedRevision"), "expectedRevision");
        boolean hasName = body.has("name");
        boolean hasDescription = body.has("description");
        if (!hasName && !hasDescription) {
            throw new ApiException(ApiErrorCode.INVALID_VALUE, null);
        }
        String name = hasName ? requireText(body.get("name"), "name", 1, 200) : null;
        String description = hasDescription
            ? requireMultilineText(body.get("description"), "description", 1, 4000)
            : null;
        var updated = recruitment.patchCompany(
            principal,
            companyId,
            new CompanyPatchCommand(expectedRevision, hasName, name, hasDescription, description)
        );
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(updated);
    }

    @GetMapping("/me/companies")
    ResponseEntity<PageResponse<CompanyView>> listMyCompanies(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) Integer limit
    ) {
        requireOnlyQueryParams(request, PAGE_PARAMS);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(recruitment.listMyCompanies(principal, cursor, limit));
    }

    @PostMapping(path = "/companies/{companyId}/jobs", consumes = "application/json")
    ResponseEntity<JobView> createJob(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @PathVariable UUID companyId,
        @RequestBody JsonNode body
    ) {
        requireOnlyQueryParams(request, Set.of());
        requireOnlyFields(body, JOB_INPUT_FIELDS);
        var input = parseJobInput(body);
        var created = recruitment.createJob(principal, companyId, input);
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(created);
    }

    @GetMapping("/companies/{companyId}/jobs")
    ResponseEntity<PageResponse<JobView>> listCompanyJobs(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) Integer limit
    ) {
        requireOnlyQueryParams(request, PAGE_PARAMS);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(recruitment.listCompanyJobs(principal, companyId, cursor, limit));
    }

    @GetMapping("/companies/{companyId}/jobs/{jobId}")
    ResponseEntity<JobView> getCompanyJob(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID jobId
    ) {
        requireOnlyQueryParams(request, Set.of());
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(recruitment.getCompanyJob(principal, companyId, jobId));
    }

    @PutMapping(path = "/companies/{companyId}/jobs/{jobId}", consumes = "application/json")
    ResponseEntity<JobView> editJob(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID jobId,
        @RequestBody JsonNode body
    ) {
        requireOnlyQueryParams(request, Set.of());
        requireOnlyFields(body, JOB_EDIT_FIELDS);
        long expectedRevision = requireNonNegativeLong(body.get("expectedRevision"), "expectedRevision");
        var input = parseJobInput(body);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(recruitment.editJob(principal, companyId, jobId, expectedRevision, input));
    }

    @PostMapping(path = "/companies/{companyId}/jobs/{jobId}/publish", consumes = "application/json")
    ResponseEntity<JobView> publishJob(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID jobId,
        @RequestBody JsonNode body
    ) {
        requireOnlyQueryParams(request, Set.of());
        requireOnlyFields(body, REVISION_ONLY_FIELDS);
        long expectedRevision = requireNonNegativeLong(body.get("expectedRevision"), "expectedRevision");
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(recruitment.publishJob(principal, companyId, jobId, expectedRevision));
    }

    @PostMapping(path = "/companies/{companyId}/jobs/{jobId}/close", consumes = "application/json")
    ResponseEntity<JobView> closeJob(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID jobId,
        @RequestBody JsonNode body
    ) {
        requireOnlyQueryParams(request, Set.of());
        requireOnlyFields(body, REVISION_ONLY_FIELDS);
        long expectedRevision = requireNonNegativeLong(body.get("expectedRevision"), "expectedRevision");
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(recruitment.closeJob(principal, companyId, jobId, expectedRevision));
    }

    @GetMapping("/jobs")
    ResponseEntity<PageResponse<JobPublic>> browsePublicJobs(
        HttpServletRequest request,
        @RequestParam(required = false) String query,
        @RequestParam(required = false) String experienceBand,
        @RequestParam(required = false) String location,
        @RequestParam(required = false) String employmentType,
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) Integer limit
    ) {
        requireOnlyQueryParams(request, BROWSE_PARAMS, Set.of("skills"));
        String cleanQuery = query == null ? null : normalizeText(query, "query", 1, 200);
        String cleanLocation = location == null ? null : normalizeText(location, "location", 1, 200);
        String cleanBand = experienceBand == null
            ? null
            : validateExactEnumParam(experienceBand, "experienceBand", EXPERIENCE_BANDS);
        String cleanEmployment = employmentType == null
            ? null
            : validateExactEnumParam(employmentType, "employmentType", EMPLOYMENT_TYPES);
        List<UUID> skillIds = new ArrayList<>();
        String[] rawSkills = request.getParameterValues("skills");
        if (rawSkills != null) {
            if (rawSkills.length > 20) {
                throw ApiException.invalidField("skills");
            }
            for (String rawSkill : rawSkills) {
                skillIds.add(parseUuidParam(rawSkill, "skills"));
            }
        }
        try {
            return ResponseEntity.ok(
                recruitment.browsePublicJobs(
                    new BrowseFilters(
                        cleanQuery,
                        skillIds,
                        cleanBand,
                        cleanLocation,
                        cleanEmployment,
                        cursor,
                        limit
                    )
                )
            );
        } catch (DataAccessException | TransactionException failure) {
            throw new ApiException(ApiErrorCode.SEARCH_UNAVAILABLE, 5);
        }
    }

    @GetMapping("/jobs/{jobId}")
    ResponseEntity<JobPublic> getPublicJob(HttpServletRequest request, @PathVariable UUID jobId) {
        requireOnlyQueryParams(request, Set.of());
        return ResponseEntity.ok(recruitment.getPublicJob(jobId));
    }

    private static String validateExactEnumParam(String raw, String field, Set<String> allowed) {
        if (!allowed.contains(raw)) {
            throw ApiException.invalidField(field);
        }
        return raw;
    }

    private static JobInput parseJobInput(JsonNode body) {
        String title = requireText(body.get("title"), "title", 1, 200);
        String description = requireMultilineText(body.get("description"), "description", 1, 4000);
        String requirementsText = requireMultilineText(
            body.get("requirementsText"),
            "requirementsText",
            1,
            4000
        );
        JsonNode reqNode = body.get("requirements");
        if (reqNode == null || !reqNode.isArray() || reqNode.size() > 100) {
            throw ApiException.invalidField("requirements");
        }
        List<JobRequirement> requirements = new ArrayList<>(reqNode.size());
        Set<String> seenSkillKeys = new HashSet<>();
        for (JsonNode item : reqNode) {
            requireOnlyFields(item, REQUIREMENT_FIELDS);
            UUID skillId = requireUuid(item.get("canonicalSkillId"), "canonicalSkillId");
            String taxonomyVersion = requireTaxonomyVersion(item.get("taxonomyVersion"));
            // Reject duplicate (canonicalSkillId, taxonomyVersion) entries (TG19-M-1).
            if (!seenSkillKeys.add(skillId + "|" + taxonomyVersion)) {
                throw ApiException.invalidField("requirements");
            }
            String priority = requireEnum(item.get("priority"), "priority", REQUIREMENT_PRIORITIES);
            String minimumLevel = optionalText(item.get("minimumLevel"), "minimumLevel", 1, 200);
            requirements.add(new JobRequirement(skillId, taxonomyVersion, priority, minimumLevel));
        }
        String location = requireText(body.get("location"), "location", 1, 200);
        String employmentType = requireEnum(body.get("employmentType"), "employmentType", EMPLOYMENT_TYPES);
        String experienceBand = requireEnum(body.get("experienceBand"), "experienceBand", EXPERIENCE_BANDS);
        return new JobInput(
            title,
            description,
            requirementsText,
            requirements,
            location,
            employmentType,
            experienceBand
        );
    }
}
