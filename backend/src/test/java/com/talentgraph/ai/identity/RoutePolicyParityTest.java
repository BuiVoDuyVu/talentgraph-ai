package com.talentgraph.ai.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RoutePolicyParityTest {

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping handlerMapping;

    @Autowired
    MockMvc mvc;

    @Autowired
    AccessTokens tokens;

    @MockitoBean
    IdentityService identity;

    @Test
    void routePolicyMatchesRegisteredApiControllersOneToOne() {
        Set<String> policyRoutes = new TreeSet<>();
        new RoutePolicy()
            .allRoutes()
            .forEach((method, routes) -> {
                for (RoutePolicy.Route route : routes) {
                    assertThat(policyRoutes.add(method + " " + route.template()))
                        .as("Duplicate RoutePolicy entry: %s %s", method, route.template())
                        .isTrue();
                }
            });

        Set<String> controllerRoutes = new TreeSet<>();
        for (RequestMappingInfo info : handlerMapping.getHandlerMethods().keySet()) {
            Set<String> patterns = info.getPatternValues();
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            for (String pattern : patterns) {
                if (!pattern.startsWith("/api/v1/")) {
                    continue;
                }
                assertThat(methods)
                    .as("Controller route must declare explicit HTTP method(s): %s", pattern)
                    .isNotEmpty();
                for (RequestMethod method : methods) {
                    assertThat(controllerRoutes.add(method.name() + " " + pattern))
                        .as("Duplicate controller mapping: %s %s", method.name(), pattern)
                        .isTrue();
                }
            }
        }

        assertThat(policyRoutes)
            .as("RoutePolicy must match RequestMappingHandlerMapping /api/v1/** routes 1-to-1")
            .containsExactlyElementsOf(controllerRoutes);
        assertThat(policyRoutes).doesNotContain(
            "GET /api/v1/admin/processing-jobs",
            "GET /api/v1/admin/cleanups"
        );
    }

    @Test
    void removedGhostAdminRoutesReturnCanonicalAuthAndNotFoundResponses() throws Exception {
        String adminToken = issueToken(AccessTokens.Role.ADMIN);
        String candidateToken = issueToken(AccessTokens.Role.CANDIDATE);
        String recruiterToken = issueToken(AccessTokens.Role.RECRUITER);

        for (String ghostPath : new String[] { "/api/v1/admin/processing-jobs", "/api/v1/admin/cleanups" }) {
            mvc
                .perform(get(ghostPath))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHENTICATED"));
            mvc
                .perform(get(ghostPath).header(HttpHeaders.AUTHORIZATION, "Bearer " + candidateToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));
            mvc
                .perform(get(ghostPath).header(HttpHeaders.AUTHORIZATION, "Bearer " + recruiterToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));
            mvc
                .perform(get(ghostPath).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
        }
    }

    private String issueToken(AccessTokens.Role role) {
        var principal = new AccessTokens.Principal(
            new AccessTokens.Actor(UUID.randomUUID(), role),
            UUID.randomUUID(),
            0L
        );
        return tokens.issue(principal, Instant.now().plusSeconds(900)).accessToken();
    }
}
