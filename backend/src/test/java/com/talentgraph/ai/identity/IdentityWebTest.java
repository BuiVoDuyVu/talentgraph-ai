package com.talentgraph.ai.identity;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.talentgraph.ai.shared.api.*;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class IdentityWebTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AccessTokens tokens;

    @Autowired
    RateLimits limits;

    @MockitoBean
    IdentityService identity;

    @MockitoBean
    com.talentgraph.ai.recruitment.CompanyAndJobService recruitment;

    private static final String ROOT = "/api/v1/auth/sessions";
    private static final String ORIGIN = "http://localhost:5173";

    private MockHttpServletRequestBuilder source(MockHttpServletRequestBuilder req, String peer) {
        return req.with(r -> {
            r.setRemoteAddr(peer);
            return r;
        });
    }

    @Test
    void rejectsOriginsBeforeCredentialParsingAndStrictlyChecksRefreshMedia() throws Exception {
        String peer = UUID.randomUUID().toString();
        for (String url : new String[] { ROOT, ROOT + "/refresh" }) {
            mvc
                .perform(source(post(url), peer).content("{"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));
            mvc.perform(source(post(url), peer).header("Origin", "null")).andExpect(status().isForbidden());
            mvc
                .perform(source(post(url), peer).header("Origin", "https://foreign.invalid"))
                .andExpect(status().isForbidden());
        }
        for (String type : new String[] {
            "text/plain; charset=UTF-8",
            "APPLICATION/X-WWW-FORM-URLENCODED",
            "multipart/form-data; boundary=a",
        })
            mvc
                .perform(source(post(ROOT + "/refresh"), peer).header("Origin", ORIGIN).contentType(type))
                .andExpect(status().isUnsupportedMediaType());
        mvc
            .perform(source(post(ROOT + "/refresh"), peer).header("Referer", ORIGIN + "/auth").content(" "))
            .andExpect(status().isBadRequest());
        verifyNoInteractions(identity);
    }

    @Test
    void returnsCanonicalBusyAndThrottledErrors() throws Exception {
        String peer = UUID.randomUUID().toString(),
            login = "fixture-" + UUID.randomUUID();
        when(identity.login(eq(login), any())).thenThrow(
            new ApiException(ApiErrorCode.TEMPORARILY_UNAVAILABLE, 1)
        );
        String body = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(
            java.util.Map.of("login", login, "password", UUID.randomUUID().toString())
        );
        for (int i = 0; i < 5; i++) mvc
            .perform(
                source(post(ROOT), peer)
                    .header("Referer", ORIGIN + "/auth")
                    .contentType("application/json")
                    .content(body)
            )
            .andExpect(status().isServiceUnavailable())
            .andExpect(header().string("Retry-After", "1"))
            .andExpect(jsonPath("$.path").value(ROOT))
            .andExpect(header().exists("X-Correlation-Id"));
        mvc
            .perform(
                source(post(ROOT), peer)
                    .header("Origin", ORIGIN)
                    .contentType("application/json")
                    .content(body)
            )
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.errorCode").value("RATE_LIMITED"))
            .andExpect(header().exists("Retry-After"))
            .andExpect(singleNoStore());
    }

    @Test
    void publicBrowseAndProtectedFailurePaths() throws Exception {
        when(recruitment.browsePublicJobs(any())).thenReturn(
            new PageResponse<>(java.util.List.of(), new PageResponse.PageMeta(20, false, null))
        );
        when(recruitment.getPublicJob(any())).thenThrow(new ApiException(ApiErrorCode.NOT_FOUND, null));
        when(recruitment.getPublicCompany(any())).thenThrow(new ApiException(ApiErrorCode.NOT_FOUND, null));
        mvc.perform(get("/api/v1/jobs")).andExpect(status().isOk());
        when(recruitment.browsePublicJobs(any())).thenThrow(
            new org.springframework.dao.DataAccessResourceFailureException("db down")
        );
        mvc
            .perform(get("/api/v1/jobs"))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.errorCode").value("SEARCH_UNAVAILABLE"))
            .andExpect(header().exists("Retry-After"));
        mvc.perform(get("/api/v1/jobs/" + UUID.randomUUID())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/companies/" + UUID.randomUUID())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/jobs/fixture")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/companies/fixture")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized()).andExpect(singleNoStore());
        var principal = new AccessTokens.Principal(
            new AccessTokens.Actor(UUID.randomUUID(), AccessTokens.Role.ADMIN),
            UUID.randomUUID(),
            0
        );
        var token = tokens.issue(principal, Instant.now().plusSeconds(900)).accessToken();
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("private diagnostic"))
            .when(identity)
            .requireLive(principal);
        mvc
            .perform(get("/api/v1/me").header("Authorization", "Bearer " + token))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.errorCode").value("TEMPORARILY_UNAVAILABLE"))
            .andExpect(header().exists("Retry-After"))
            .andExpect(singleNoStore());
    }

    @Test
    void keywordSearchFailureDuringAuthorizationReturnsExactlyOneNoStoreHeader() throws Exception {
        var principal = new AccessTokens.Principal(
            new AccessTokens.Actor(UUID.randomUUID(), AccessTokens.Role.CANDIDATE),
            UUID.randomUUID(),
            0
        );
        var token = tokens.issue(principal, Instant.now().plusSeconds(900)).accessToken();
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("private diagnostic"))
            .when(identity)
            .requireLive(principal);

        mvc
            .perform(get("/api/v1/search/jobs").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.errorCode").value("SEARCH_UNAVAILABLE"))
            .andExpect(jsonPath("$.message").value("Search temporarily unavailable."))
            .andExpect(singleNoStore());
    }

    @Test
    void recommendationsFailureDuringAuthorizationReturnsSearchUnavailableWithSingleNoStoreHeader()
        throws Exception {
        var principal = new AccessTokens.Principal(
            new AccessTokens.Actor(UUID.randomUUID(), AccessTokens.Role.CANDIDATE),
            UUID.randomUUID(),
            0
        );
        var token = tokens.issue(principal, Instant.now().plusSeconds(900)).accessToken();
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("private session outage"))
            .when(identity)
            .requireLive(principal);

        mvc
            .perform(get("/api/v1/recommendations/jobs").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.errorCode").value("SEARCH_UNAVAILABLE"))
            .andExpect(jsonPath("$.message").value("Search temporarily unavailable."))
            .andExpect(header().string("Retry-After", "5"))
            .andExpect(singleNoStore());

        org.mockito.Mockito.reset(identity);
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("private profile outage"))
            .when(identity)
            .requireProfile(principal);

        mvc
            .perform(get("/api/v1/recommendations/jobs").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.errorCode").value("SEARCH_UNAVAILABLE"))
            .andExpect(jsonPath("$.message").value("Search temporarily unavailable."))
            .andExpect(header().string("Retry-After", "5"))
            .andExpect(singleNoStore());
    }

    @Test
    void recommendationExplanationFailureDuringAuthorizationReturnsTemporarilyUnavailableWithSingleNoStore()
        throws Exception {
        String path = "/api/v1/recommendations/jobs/00000000-0000-4000-8000-000000000002/explanation";
        var principal = new AccessTokens.Principal(
            new AccessTokens.Actor(UUID.randomUUID(), AccessTokens.Role.CANDIDATE),
            UUID.randomUUID(),
            0
        );
        var token = tokens.issue(principal, Instant.now().plusSeconds(900)).accessToken();
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("private session outage"))
            .when(identity)
            .requireLive(principal);

        mvc
            .perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.errorCode").value("TEMPORARILY_UNAVAILABLE"))
            .andExpect(header().string("Retry-After", "5"))
            .andExpect(singleNoStore());

        org.mockito.Mockito.reset(identity);
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("private profile outage"))
            .when(identity)
            .requireProfile(principal);

        mvc
            .perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.errorCode").value("TEMPORARILY_UNAVAILABLE"))
            .andExpect(header().string("Retry-After", "5"))
            .andExpect(singleNoStore());
    }

    private static ResultMatcher singleNoStore() {
        return result ->
            assertThat(result.getResponse().getHeaders(HttpHeaders.CACHE_CONTROL)).containsExactly(
                "no-store"
            );
    }

    @Test
    void registrationRejectsExtraFields() throws Exception {
        mvc
            .perform(
                post("/api/v1/auth/registrations")
                    .contentType("application/json")
                    .content("{\"role\":\"ADMIN\"}")
            )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));
        verifyNoInteractions(identity);
    }

    @Test
    void sourceAndGeneralBucketsIgnoreForwardedAddresses() throws Exception {
        String peer = UUID.randomUUID().toString();
        for (int i = 0; i < 10; i++) mvc.perform(source(post(ROOT), peer)).andExpect(status().isForbidden());
        mvc
            .perform(source(post(ROOT), peer).header("X-Forwarded-For", "127.0.0.1"))
            .andExpect(status().isTooManyRequests())
            .andExpect(header().exists("Retry-After"));
        peer = UUID.randomUUID().toString();
        for (int i = 0; i < 120; i++) limits.take("anonymous/" + peer, 120);
        mvc
            .perform(source(get("/api/v1/health"), peer).header("X-Forwarded-For", "127.0.0.1"))
            .andExpect(status().isTooManyRequests());
        mvc.perform(source(get("/api/v1/health"), "127.0.0.1")).andExpect(status().isOk());
    }

    @Test
    void localHttpCookieIsScopedAndDeadlineBound() {
        var now = Instant.parse("2026-12-01T12:00:00Z");
        var cookie = new RefreshCookie(
            new com.talentgraph.ai.shared.config.AppProperties(java.util.List.of(ORIGIN)),
            "local-http",
            java.time.Clock.fixed(now, java.time.ZoneOffset.UTC)
        );
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        cookie.set(response, UUID.randomUUID().toString(), now.plusSeconds(60));
        assertThat(response.getHeader("Set-Cookie"))
            .startsWith("tg_dev_refresh=")
            .contains("HttpOnly", "SameSite=Strict", "Path=/api/v1/auth/sessions/refresh", "Max-Age=60")
            .doesNotContain("Secure", "Domain=");
    }

    @Test
    void insecureCookieRequiresLocalOrigin() {
        assertThatThrownBy(() ->
            new RefreshCookie(
                new com.talentgraph.ai.shared.config.AppProperties(
                    java.util.List.of("http://remote.invalid")
                ),
                "local-http",
                java.time.Clock.systemUTC()
            )
        ).isInstanceOf(IllegalStateException.class);
    }
}
