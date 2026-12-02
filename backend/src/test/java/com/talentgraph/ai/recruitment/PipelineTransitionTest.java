package com.talentgraph.ai.recruitment;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class PipelineTransitionTest {
    @Test
    void enforcesExactTg003ApplicationTransitionGraph() {
        assertThat(PipelineService.isLegalTransition("SUBMITTED", "IN_REVIEW")).isTrue();
        assertThat(PipelineService.isLegalTransition("SUBMITTED", "REJECTED")).isTrue();
        assertThat(PipelineService.isLegalTransition("IN_REVIEW", "OFFERED")).isTrue();
        assertThat(PipelineService.isLegalTransition("IN_REVIEW", "REJECTED")).isTrue();

        for (var illegal : List.of(
                List.of("SUBMITTED", "OFFERED"),
                List.of("SUBMITTED", "SUBMITTED"),
                List.of("IN_REVIEW", "SUBMITTED"),
                List.of("IN_REVIEW", "IN_REVIEW"),
                List.of("OFFERED", "SUBMITTED"),
                List.of("OFFERED", "IN_REVIEW"),
                List.of("OFFERED", "OFFERED"),
                List.of("OFFERED", "REJECTED"),
                List.of("REJECTED", "SUBMITTED"),
                List.of("REJECTED", "IN_REVIEW"),
                List.of("REJECTED", "OFFERED"),
                List.of("REJECTED", "REJECTED"))) {
            assertThat(PipelineService.isLegalTransition(illegal.get(0), illegal.get(1)))
                    .as("Expected illegal edge %s -> %s", illegal.get(0), illegal.get(1))
                    .isFalse();
        }
    }
}
