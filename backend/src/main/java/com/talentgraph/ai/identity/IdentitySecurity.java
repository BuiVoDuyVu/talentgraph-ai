package com.talentgraph.ai.identity;

import static com.talentgraph.ai.identity.RoutePolicy.Guard.*;
import static com.talentgraph.ai.shared.api.ApiErrorCode.*;

import com.talentgraph.ai.shared.api.*;
import com.talentgraph.ai.shared.web.ClientAddressResolver;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.*;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.*;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.transaction.TransactionException;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.*;

@Configuration
class IdentitySecurity {

    private static final String NO_STORE = "no-store";

    @Bean
    SecurityFilterChain identityChain(
        HttpSecurity http,
        AccessTokens tokens,
        IdentityService identity,
        RateLimits limits,
        RefreshCookie cookie,
        ClientAddressResolver addresses,
        org.springframework.core.env.Environment env,
        @Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors
    ) throws Exception {
        var routes = new RoutePolicy();
        int uploadPerMin = Math.max(
            1,
            env.getProperty("app.rate-limits.upload-per-minute", Integer.class, 3)
        );
        boolean publicDemoReadOnly = env.getProperty(
            "app.storage.public-demo-readonly",
            Boolean.class,
            false
        );
        var guard = new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(
                HttpServletRequest req,
                HttpServletResponse res,
                FilterChain chain
            ) throws IOException, ServletException {
                String path = req.getRequestURI().substring(req.getContextPath().length());
                String method = req.getMethod();
                var route = routes.find(method, path);
                HttpServletResponse response = deduplicateNoStore(res);
                try {
                    if (!(method.equals("OPTIONS") && path.startsWith("/api/v1/"))) {
                        if (route != null) req.setAttribute(
                            HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,
                            route.template()
                        );
                        authorize(
                            req,
                            response,
                            path,
                            route,
                            tokens,
                            identity,
                            limits,
                            cookie,
                            addresses,
                            uploadPerMin,
                            publicDemoReadOnly
                        );
                    }
                    req.setAttribute("routeAuthorized", Boolean.TRUE);
                } catch (ApiException failure) {
                    errors.resolveException(req, response, null, failure);
                    return;
                } catch (DataAccessException | TransactionException failure) {
                    var unavailable = isDiscoverySearchRoute(route)
                        ? ApiException.keywordSearchUnavailable()
                        : new ApiException(TEMPORARILY_UNAVAILABLE, 5);
                    errors.resolveException(req, response, null, unavailable);
                    return;
                }
                chain.doFilter(req, response);
            }
        };
        return http
            .csrf(c -> c.disable())
            .cors(c -> c.disable())
            .formLogin(c -> c.disable())
            .httpBasic(c -> c.disable())
            .logout(c -> c.disable())
            .requestCache(c -> c.disable())
            .headers(c -> c.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .addFilterBefore(guard, AuthorizationFilter.class)
            .authorizeHttpRequests(a ->
                a
                    .anyRequest()
                    .access((auth, ctx) ->
                        new AuthorizationDecision(
                            Boolean.TRUE.equals(ctx.getRequest().getAttribute("routeAuthorized"))
                        )
                    )
            )
            .build();
    }

    private static boolean isDiscoverySearchRoute(RoutePolicy.Route route) {
        return (
            route != null &&
            (route.template().equals("/api/v1/search/jobs") ||
                route.template().equals("/api/v1/companies/{companyId}/search/profiles") ||
                route.template().equals("/api/v1/recommendations/jobs"))
        );
    }

    private static HttpServletResponse deduplicateNoStore(HttpServletResponse response) {
        return new HttpServletResponseWrapper(response) {
            @Override
            public void addHeader(String name, String value) {
                // The controller declares the same cache policy as the authorization filter.
                if (
                    HttpHeaders.CACHE_CONTROL.equalsIgnoreCase(name) &&
                    NO_STORE.equals(value) &&
                    getHeaders(name).contains(NO_STORE)
                ) return;
                super.addHeader(name, value);
            }
        };
    }

    private static void authorize(
        HttpServletRequest req,
        HttpServletResponse res,
        String path,
        RoutePolicy.Route route,
        AccessTokens tokens,
        IdentityService identity,
        RateLimits limits,
        RefreshCookie cookie,
        ClientAddressResolver addresses,
        int uploadPerMin,
        boolean publicDemoReadOnly
    ) throws IOException {
        var guard = route == null ? null : route.guard();
        String peer = addresses.clientAddress(req);
        if (
            guard == Public &&
            (path.equals("/api/v1/health") || path.equals("/api/v1/ready")) &&
            addresses.directLoopback(req)
        ) return;
        res.setHeader(HttpHeaders.CACHE_CONTROL, NO_STORE);
        String template = route == null ? path : route.template();
        if (template.startsWith("/api/v1/auth/")) limits.take("auth/" + peer, 10);
        if (guard == Public || guard == Refresh) {
            limits.take("anonymous/" + peer, 120);
            if (guard == Refresh || template.equals("/api/v1/auth/sessions")) cookie.requireOrigin(req);
            if (guard == Refresh) {
                String type = req.getContentType();
                if (
                    type != null &&
                    Set.of("application/x-www-form-urlencoded", "multipart/form-data", "text/plain").contains(
                        type.split(";", 2)[0].strip().toLowerCase(Locale.ROOT)
                    )
                ) throw new ApiException(UNSUPPORTED_MEDIA, null);
                if (req.getInputStream().read() != -1) throw new ApiException(INVALID_REQUEST, null);
            }
            return;
        }
        String bearer = req.getHeader("Authorization");
        AccessTokens.Principal principal;
        try {
            if (bearer == null || !bearer.startsWith("Bearer ")) throw AccessTokens.denied();
            principal = tokens.decode(bearer.substring(7));
        } catch (ApiException failure) {
            limits.take("anonymous/" + peer, 120);
            throw failure;
        }
        limits.take("account/" + principal.actor().accountId(), 120);
        identity.requireLive(principal);
        var role = principal.actor().role();
        if (guard == null) {
            var family = RoutePolicy.family(path);
            if (family != null && role != family) throw new ApiException(ROLE_DENIED, null);
            throw new ApiException(NOT_FOUND, null);
        }
        var required = switch (guard) {
            case Candidate, Self -> AccessTokens.Role.CANDIDATE;
            case Company, Eligible, Recruiter -> AccessTokens.Role.RECRUITER;
            case Admin -> AccessTokens.Role.ADMIN;
            default -> null;
        };
        if (required != null && role != required) throw new ApiException(ROLE_DENIED, null);
        boolean isResumeUpload = "POST".equals(req.getMethod()) && "/api/v1/resumes".equals(template);
        if (isResumeUpload && publicDemoReadOnly) throw new ApiException(ROLE_DENIED, null);
        if (guard == Self) identity.requireProfile(principal);
        if (isResumeUpload) limits.take("upload/" + principal.actor().accountId(), uploadPerMin);
        var authentication =
            org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(
                principal,
                null,
                List.of(
                    new org.springframework.security.core.authority.SimpleGrantedAuthority(
                        "ROLE_" + role.name()
                    )
                )
            );
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
            authentication
        );
        req.setAttribute("livePrincipal", principal);
        req.setAttribute(
            "authenticatedPrincipal",
            new AuthenticatedPrincipal(
                new ActorView(principal.actor().accountId(), ActorRole.valueOf(role.name())),
                principal.sid(),
                principal.epoch()
            )
        );
    }
}
