package com.talentgraph.ai.resumes.extraction;

import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.shared.api.ContractValidation;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
class ExtractionController {

    private final ExtractionReadService service;

    ExtractionController(ExtractionReadService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/resumes/{resumeId}/extraction")
    ExtractionView get(
        HttpServletRequest request,
        @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
        @PathVariable UUID resumeId
    ) {
        ContractValidation.requireOnlyQueryParams(request, Set.of());
        return service.read(principal.accountId(), resumeId);
    }
}
