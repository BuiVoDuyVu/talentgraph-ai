package com.talentgraph.ai.shared.health;

public interface ReadinessIndicator {
    String name();
    boolean isReady();
}
