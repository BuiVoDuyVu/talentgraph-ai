package com.talentgraph.ai.shared.health;

import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class ReadinessService {
    private final List<ReadinessIndicator> indicators;

    public ReadinessService(List<ReadinessIndicator> indicators) {
        this.indicators = List.copyOf(indicators);
    }

    public boolean isReady() {
        try {
            return indicators.stream().allMatch(ReadinessIndicator::isReady);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
