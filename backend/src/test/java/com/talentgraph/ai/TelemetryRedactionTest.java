package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.Filter;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
class TelemetryRedactionTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockitoBean JdbcTemplate database;

    // A request-scoped positive control makes even a quiet success path observable.
    @TestConfiguration
    static class ProbeConfiguration {
        @Bean
        FilterRegistrationBean<Filter> telemetryProbe() {
            var registration = new FilterRegistrationBean<Filter>();
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 2);
            registration.setFilter((request, response, chain) -> {
                LoggerFactory.getLogger(TelemetryRedactionTest.class).info("NFR-08 request probe");
                chain.doFilter(request, response);
            });
            return registration;
        }
    }

    private void request(MockHttpServletRequestBuilder request, int expected,
                         ListAppender<ILoggingEvent> capture) throws Exception {
        int start = capture.list.size();
        var result = mvc.perform(request).andExpect(status().is(expected)).andReturn();
        String correlation = result.getResponse().getHeader("X-Correlation-Id");
        assertThat(correlation).isNotBlank();
        assertThat(capture.list.subList(start, capture.list.size()))
                .anyMatch(event -> correlation.equals(event.getMDCPropertyMap().get("correlationId")));
        assertThat(MDC.get("correlationId")).isNull();
    }

    @Test
    void credentialsStayOutOfRequestLogsAcrossSuccessAndDenials() throws Exception {
        var capture = new ListAppender<ILoggingEvent>() {
            @Override protected void append(ILoggingEvent event) {
                event.prepareForDeferredProcessing();
                super.append(event);
            }
        };
        List<Logger> loggers = List.of((Logger) LoggerFactory.getLogger("com.talentgraph.ai"),
                (Logger) LoggerFactory.getLogger("org.springframework.web"));
        String prefix = "tg17-private-" + UUID.randomUUID();
        String pass = prefix + "-pass";
        String signature = prefix + "-sig";
        String jwt = "eyJhbGciOiJIUzI1NiJ9.e30." + signature;
        String refresh = prefix + "-cookie";
        String origin = "http://localhost:5173";
        String sessions = "/api/v1/auth/sessions";
        String body = json.writeValueAsString(Map.of("login", "fixture-candidate", "password", pass));
        capture.start();
        loggers.forEach(logger -> logger.addAppender(capture));
        try {
            request(post("/api/v1/auth/registrations").contentType("application/json").content(body), 201, capture);
            request(post(sessions).header("Origin", origin).contentType("application/json").content(body), 401, capture);
            request(post(sessions).contentType("application/json").content(body), 403, capture);
            String invalid = json.writeValueAsString(Map.of("login", "?", "password", pass));
            request(post(sessions).header("Origin", origin).contentType("application/json").content(invalid), 422, capture);
            request(get("/api/v1/me").header("Authorization", "Bearer " + jwt), 401, capture);
            request(post(sessions + "/refresh").header("Origin", origin)
                    .cookie(new Cookie("tg_refresh", refresh)), 401, capture);
            request(get("/api/v1/health"), 200, capture);

            for (var event : capture.list) {
                String rendered = event.getFormattedMessage() + event.getMDCPropertyMap()
                        + event.getKeyValuePairs() + ThrowableProxyUtil.asString(event.getThrowableProxy());
                assertThat(rendered.contains(prefix)).as("marker in %s", event.getLoggerName()).isFalse();
            }
        } finally {
            loggers.forEach(logger -> logger.detachAppender(capture));
            capture.stop();
        }
    }
}
