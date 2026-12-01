package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.shared.health.ReadinessIndicator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({HealthAndErrorContractWebTest.Probe.class, HealthAndErrorContractWebTest.Checks.class})
class HealthAndErrorContractWebTest {
    static class Indicator implements ReadinessIndicator {
        boolean healthy = true;
        public String name() { return "internal-test-dependency"; }
        public boolean isReady() { return healthy; }
    }

    @TestConfiguration
    static class Checks {
        // Isolate MVC error-contract probes from the production route catalogue.
        @Bean
        @org.springframework.core.annotation.Order(1)
        org.springframework.security.web.SecurityFilterChain probes(org.springframework.security.config.annotation.web.builders.HttpSecurity http) throws Exception {
            return http.securityMatcher("/api/v1/test-probe/*", "/api/v1/test-crash", "/api/v1/unknown-resource")
                    .csrf(c -> c.disable()).authorizeHttpRequests(a -> a.anyRequest().permitAll()).build();
        }

        @Bean
        Indicator indicator() { return new Indicator(); }
    }

    record Input(@Size(max = 4) String label) {}

    @RestController
    @TestComponent
    static class Probe {
        @PostMapping("/api/v1/test-probe/{id}")
        void probe(@RequestBody @Valid Input input) {}

        @GetMapping("/api/v1/test-crash")
        void crash() {
            throw new IllegalStateException("private diagnostic");
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired Indicator indicator;

    @Test
    void livenessUsesFreshServerUuidAndSecurityHeaders() throws Exception {
        String supplied = UUID.randomUUID().toString();
        var result = mvc.perform(get("/api/v1/health").header("X-Correlation-Id", supplied))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"UP\"}", JsonCompareMode.STRICT))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "no-referrer")).andReturn();
        var actual = result.getResponse().getHeader("X-Correlation-Id");
        assertThat(UUID.fromString(actual).toString()).isNotEqualTo(supplied);
        assertThat(MDC.get("correlationId")).isNull();
    }

    @Test
    void readinessAggregatesIndicatorsWithoutPublishingNames() throws Exception {
        mvc.perform(get("/api/v1/ready")).andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"READY\"}", JsonCompareMode.STRICT));
        indicator.healthy = false;
        try {
            var response = mvc.perform(get("/api/v1/ready")).andExpect(status().isServiceUnavailable())
                    .andExpect(header().string("Retry-After", "5"))
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(content().contentType("application/json")).andReturn().getResponse();
            JsonNode body = json.readTree(response.getContentAsString());
            assertThat(body.size()).isEqualTo(7);
            assertThat(body.path("status").asInt()).isEqualTo(503);
            assertThat(body.path("errorCode").asText()).isEqualTo("TEMPORARILY_UNAVAILABLE");
            assertThat(body.path("retryable").asBoolean()).isTrue();
            assertThat(body.path("message").asText()).isEqualTo("Service Unavailable");
            assertThat(body.path("path").asText()).isEqualTo("/api/v1/ready");
            String id = UUID.fromString(body.path("correlationId").asText()).toString();
            assertThat(id).isEqualTo(response.getHeader("X-Correlation-Id"));
            String timestamp = body.path("timestamp").asText();
            assertThat(Instant.parse(timestamp).toString()).isEqualTo(timestamp);
            assertThat(body.toString()).doesNotContain(indicator.name());
        } finally {
            indicator.healthy = true;
        }
    }

    @Test
    void missingRouteReturnsSanitizedJsonEvenForBrowser() throws Exception {
        var response = mvc.perform(get("/api/v1/unknown-resource").param("q", "private-query").accept("text/html"))
                .andExpect(status().isNotFound()).andExpect(content().contentType("application/json"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.errorCode").value("NOT_FOUND")).andReturn().getResponse();
        assertThat(response.getContentAsString()).doesNotContain("unknown-resource", "private-query", "<html");
    }

    @Test
    void rejectsUnknownProperties() throws Exception {
        var response = mvc.perform(post("/api/v1/test-probe/private-id").contentType("application/json")
                        .content("{\"unknown-private-key\":true}"))
                .andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.path").value("/api/v1/test-probe/{id}")).andReturn().getResponse();
        assertThat(response.getContentAsString()).doesNotContain("unknown-private-key", "private-id");
    }

    @Test
    void invalidValueReturnsOnlySafeFieldDetails() throws Exception {
        var response = mvc.perform(post("/api/v1/test-probe/private-id").contentType("application/json")
                        .content("{\"label\":\"synthetic-private-value\"}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.errorCode").value("INVALID_VALUE"))
                .andExpect(jsonPath("$.path").value("/api/v1/test-probe/{id}")).andReturn().getResponse();
        assertThat(json.readTree(response.getContentAsString()).get("fieldErrors"))
                .isEqualTo(json.readTree("[{\"field\":\"label\",\"code\":\"INVALID_VALUE\"}]"));
        assertThat(response.getContentAsString()).doesNotContain("synthetic-private-value", "private-id");
    }

    @Test
    void unexpectedErrorsHideDiagnostics() throws Exception {
        var response = mvc.perform(get("/api/v1/test-crash")).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Unexpected server error"))
                .andExpect(jsonPath("$.retryable").value(false)).andReturn().getResponse();
        assertThat(response.getContentAsString()).doesNotContain("private diagnostic", "IllegalStateException");
        assertThat(MDC.get("correlationId")).isNull();
    }

    @Test
    void allowedPreflightUsesExplicitHeaders() throws Exception {
        String headers = "Authorization, Content-Type, Idempotency-Key, If-Match, X-Profile-Id";
        mvc.perform(options("/api/v1/health").header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET").header("Access-Control-Request-Headers", headers))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"))
                .andExpect(header().string("Access-Control-Allow-Methods", "GET,POST,PUT,PATCH,DELETE,OPTIONS"))
                .andExpect(header().string("Access-Control-Allow-Headers", headers))
                .andExpect(header().string("Access-Control-Expose-Headers", "ETag, Retry-After, X-Correlation-Id"));
    }

    @Test
    void foreignPreflightDenied() throws Exception {
        var response = mvc.perform(options("/api/v1/health").header("Origin", "https://evil.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType("application/json"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Forbidden"))
                .andExpect(jsonPath("$.path").value("/api/v1"))
                .andExpect(jsonPath("$.retryable").value(false))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin")).andReturn().getResponse();
        JsonNode body = json.readTree(response.getContentAsString());
        assertThat(body.path("correlationId").asText()).isEqualTo(response.getHeader("X-Correlation-Id"));
        Instant.parse(body.path("timestamp").asText());
    }
}
