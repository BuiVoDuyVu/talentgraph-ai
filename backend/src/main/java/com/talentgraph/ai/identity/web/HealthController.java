package com.talentgraph.ai.identity.web;

import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.health.ReadinessService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class HealthController {
    private final ReadinessService readiness;

    public HealthController(ReadinessService readiness) {
        this.readiness = readiness;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }

    @GetMapping("/ready")
    public Map<String, String> ready() {
        if (!readiness.isReady()) {
            throw new ApiException(ApiErrorCode.TEMPORARILY_UNAVAILABLE, 5);
        }
        return Map.of("status", "READY");
    }
}
