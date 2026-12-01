package com.talentgraph.ai.shared.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiErrorResponse;
import com.talentgraph.ai.shared.config.AppProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.cors.DefaultCorsProcessor;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
public class CorsConfig {
    @Bean
    FilterRegistrationBean<OncePerRequestFilter> apiCors(AppProperties properties, ObjectMapper json, Clock clock) {
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(properties.allowedOrigins());
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key", "If-Match", "X-Profile-Id"));
        cors.setExposedHeaders(List.of("ETag", "Retry-After", "X-Correlation-Id"));
        cors.setAllowCredentials(true);
        cors.setMaxAge(1800L);
        var processor = new DefaultCorsProcessor() {
            @Override protected void rejectRequest(ServerHttpResponse response) {
                // Render the common error contract below, using the server-generated request ID.
            }
        };
        var registration = new FilterRegistrationBean<OncePerRequestFilter>();
        registration.setFilter(new OncePerRequestFilter() {
            @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                    FilterChain chain) throws ServletException, IOException {
                boolean preflight = CorsUtils.isPreFlightRequest(request);
                if (!processor.processRequest(cors, request, response)) {
                    response.setStatus(403);
                    response.setContentType("application/json");
                    response.setHeader("Cache-Control", "no-store");
                    String path = request.getRequestURI();
                    if (preflight || !Set.of("/api/v1/auth/sessions", "/api/v1/auth/sessions/refresh").contains(path))
                        path = "/api/v1";
                    json.writeValue(response.getOutputStream(), new ApiErrorResponse(403, ApiErrorCode.ROLE_DENIED,
                            "Forbidden", (UUID)request.getAttribute(CorrelationIdFilter.ATTRIBUTE),
                            clock.instant(), path, false, List.of()));
                    return;
                }
                if (!preflight) chain.doFilter(request, response);
            }
        });
        registration.addUrlPatterns("/api/v1/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 2);
        return registration;
    }
}
