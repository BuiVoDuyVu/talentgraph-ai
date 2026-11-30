package com.talentgraph.ai.shared.web;

import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.shared.api.ApiErrorResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.cors.DefaultCorsProcessor;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import com.talentgraph.ai.shared.config.AppProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class CorsConfig implements WebMvcConfigurer {
    private final AppProperties properties;

    public CorsConfig(AppProperties properties) {
        this.properties = properties;
    }

    @Bean
    SmartInitializingSingleton corsRejectionHandler(RequestMappingHandlerMapping mapping, ObjectMapper mapper, Clock clock) {
        return () -> mapping.setCorsProcessor(new DefaultCorsProcessor() {
            @Override
            protected void rejectRequest(ServerHttpResponse response) throws IOException {
                var attributes = RequestContextHolder.getRequestAttributes();
                Object requestId = attributes instanceof ServletRequestAttributes servlet
                        ? servlet.getRequest().getAttribute(CorrelationIdFilter.ATTRIBUTE) : null;
                UUID correlationId = requestId instanceof UUID id ? id : UUID.randomUUID();
                response.setStatusCode(HttpStatus.FORBIDDEN);
                response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                response.getHeaders().setCacheControl("no-store");
                mapper.writeValue(response.getBody(), new ApiErrorResponse(
                        403, ApiErrorCode.ROLE_DENIED, "Forbidden", correlationId,
                        clock.instant(), "/api/v1", false, List.of()));
                response.flush();
            }
        });
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/v1/**")
                .allowedOrigins(properties.allowedOrigins().toArray(String[]::new))
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("Authorization", "Content-Type", "Idempotency-Key", "If-Match", "X-Profile-Id")
                .exposedHeaders("ETag", "Retry-After", "X-Correlation-Id")
                .allowCredentials(true);
    }
}
