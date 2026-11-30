package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.talentgraph.ai.shared.web.CorrelationIdFilter;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {
    @Test
    void removesCorrelationAfterAnUnhandledDownstreamFailure() {
        var filter = new CorrelationIdFilter();
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        assertThatThrownBy(() -> filter.doFilter(request, response, (req, res) -> {
            assertThat(MDC.get("correlationId")).isEqualTo(response.getHeader("X-Correlation-Id"));
            assertThat(req.getAttribute("correlationId").toString()).isEqualTo(MDC.get("correlationId"));
            throw new ServletException("test");
        })).isInstanceOf(ServletException.class);
        assertThat(MDC.get("correlationId")).isNull();
    }
}
