package com.talentgraph.ai.identity;

import java.util.*;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.*;

final class RoutePolicy {
    enum Guard { Public, Refresh, Session, Candidate, Self, Recruiter, Company, Eligible, Admin }
    record Route(String template, PathPattern pattern, Guard guard) {}
    private final Map<String,List<Route>> routes = new HashMap<>();

    RoutePolicy() {
        add("GET", Guard.Public,
                "/health",
                "/ready",
                "/companies/{companyId}",
                "/jobs",
                "/jobs/{jobId}");
        add("POST", Guard.Public,
                "/auth/registrations",
                "/auth/sessions");
        add("POST", Guard.Refresh,
                "/auth/sessions/refresh");
        add("DELETE", Guard.Session,
                "/auth/sessions/current");
        add("GET", Guard.Session,
                "/me");
        add("POST", Guard.Candidate,
                "/profile");
        add("GET", Guard.Self,
                "/profile",
                "/saved-jobs",
                "/me/applications",
                "/me/applications/{applicationId}",
                "/me/dashboard",
                "/resumes",
                "/resumes/{resumeId}",
                "/resumes/{resumeId}/screening",
                "/processing-jobs/{jobId}",
                "/resumes/{resumeId}/extraction",
                "/search/jobs",
                "/recommendations/jobs",
                "/recommendations/jobs/{jobId}/explanation");
        add("PATCH", Guard.Self,
                "/profile");
        add("POST", Guard.Self,
                "/profile/facts",
                "/jobs/{jobId}/applications",
                "/resumes");
        add("PUT", Guard.Self,
                "/profile/facts/{factId}",
                "/saved-jobs/{jobId}");
        add("DELETE", Guard.Self,
                "/profile/facts/{factId}",
                "/saved-jobs/{jobId}");
        add("DELETE", Guard.Candidate,
                "/profile",
                "/resumes/{resumeId}");
        add("GET", Guard.Candidate,
                "/cleanups",
                "/cleanups/{cleanupId}");
        add("POST", Guard.Recruiter,
                "/companies");
        add("PATCH", Guard.Company,
                "/companies/{companyId}");
        add("GET", Guard.Recruiter,
                "/me/companies");
        add("POST", Guard.Company,
                "/companies/{companyId}/jobs",
                "/companies/{companyId}/jobs/{jobId}/publish",
                "/companies/{companyId}/jobs/{jobId}/close",
                "/companies/{companyId}/applications/{applicationId}/stages");
        add("GET", Guard.Company,
                "/companies/{companyId}/jobs",
                "/companies/{companyId}/jobs/{jobId}",
                "/companies/{companyId}/jobs/{jobId}/screening-summary",
                "/companies/{companyId}/applications",
                "/companies/{companyId}/applications/{applicationId}",
                "/companies/{companyId}/dashboard",
                "/companies/{companyId}/shortlist",
                "/companies/{companyId}/search/profiles");
        add("PUT", Guard.Company,
                "/companies/{companyId}/jobs/{jobId}");
        add("PUT", Guard.Eligible,
                "/companies/{companyId}/shortlist/{profileId}");
        add("DELETE", Guard.Company,
                "/companies/{companyId}/shortlist/{profileId}");
        add("GET", Guard.Eligible,
                "/companies/{companyId}/profiles/{profileId}");
        add("PATCH", Guard.Admin,
                "/admin/accounts/{accountId}",
                "/admin/companies/{companyId}");
        add("POST", Guard.Admin,
                "/admin/jobs/{jobId}/clearance",
                "/admin/jobs/{jobId}/suppression",
                "/admin/screening/{resumeId}/decision");
        add("GET", Guard.Admin,
                "/admin/moderation/jobs",
                "/admin/moderation/accounts",
                "/admin/moderation/companies",
                "/admin/screening/summary",
                "/admin/screening/review-queue",
                "/admin/processing-jobs",
                "/admin/cleanups",
                "/admin/audit-events",
                "/admin/ai-usage",
                "/admin/ai-usage/entries");
    }

    private void add(String method, Guard guard, String... paths) {
        for (var path : paths) {
            String full = "/api/v1"+path;
            routes.computeIfAbsent(method,k->new ArrayList<>()).add(
                    new Route(full,PathPatternParser.defaultInstance.parse(full),guard));
        }
    }

    static AccessTokens.Role family(String path) {
        if (!path.startsWith("/api/v1/")) return null;
        String relative = path.substring("/api/v1/".length());
        String first = relative.split("/", 2)[0];
        return switch (first) {
            case "admin" -> AccessTokens.Role.ADMIN;
            case "companies" -> AccessTokens.Role.RECRUITER;
            case "profile", "cleanups", "saved-jobs", "resumes", "processing-jobs", "recommendations" -> AccessTokens.Role.CANDIDATE;
            default -> null;
        };
    }

    Route find(String method, String path) {
        var parsed = PathContainer.parsePath(path);
        return routes.getOrDefault(method,List.of()).stream().filter(r->r.pattern().matches(parsed)).findFirst().orElse(null);
    }
}
