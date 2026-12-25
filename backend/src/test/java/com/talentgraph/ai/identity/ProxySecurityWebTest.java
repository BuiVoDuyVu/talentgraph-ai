package com.talentgraph.ai.identity;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = "app.security.trusted-proxies=10.7.0.0/16")
@ActiveProfiles("test")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class ProxySecurityWebTest {

    private static final String HSTS = "Strict-Transport-Security";

    @Autowired
    MockMvc mvc;

    @Autowired
    RateLimits limits;

    private MockHttpServletRequestBuilder viaProxy() {
        return get("/api/v1/health").with(req -> {
            req.setRemoteAddr("10.7.1.1");
            return req;
        });
    }

    @Test
    void multiFieldForwardingSelectsTheNearestUntrustedSource() throws Exception {
        for (int i = 0; i < 10; i++) limits.take("auth/198.51.100.4", 10);
        var req = post("/api/v1/auth/sessions")
            .with(r -> {
                r.setRemoteAddr("10.7.1.1");
                return r;
            })
            .header("X-Forwarded-For", "127.0.0.1, 10.7.2.1", "198.51.100.4, 10.7.3.2");
        mvc
            .perform(req)
            .andExpect(status().isTooManyRequests())
            .andExpect(header().exists("Retry-After"))
            .andExpect(header().stringValues("Cache-Control", "no-store"))
            .andExpect(header().stringValues("Content-Security-Policy", "default-src 'none'"))
            .andExpect(jsonPath("$.errorCode").value("RATE_LIMITED"));
    }

    @Test
    void trustsOnlyAnUnambiguousHttpsHeader() throws Exception {
        mvc
            .perform(viaProxy().header("X-Forwarded-Proto", "https"))
            .andExpect(status().isOk())
            .andExpect(header().stringValues(HSTS, "max-age=31536000"))
            .andExpect(
                header().stringValues("Permissions-Policy", "camera=(), microphone=(), geolocation=()")
            );
        mvc
            .perform(viaProxy().header("X-Forwarded-Proto", "https", "https"))
            .andExpect(header().doesNotExist(HSTS));
        mvc
            .perform(viaProxy().header("X-Forwarded-Proto", "https, http"))
            .andExpect(header().doesNotExist(HSTS));
        mvc
            .perform(get("/api/v1/health").header("X-Forwarded-Proto", "https"))
            .andExpect(header().doesNotExist(HSTS));
        mvc
            .perform(get("/api/v1/health").secure(true))
            .andExpect(header().stringValues(HSTS, "max-age=31536000"));
    }
}
