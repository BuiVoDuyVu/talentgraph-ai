package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentgraph.ai.shared.health.ReadinessService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class TalentGraphApplicationTests {
    @Test
    void startsWithoutExternalDependencies(@Autowired ReadinessService readiness) {
        assertThat(readiness.isReady()).isTrue();
    }
}
