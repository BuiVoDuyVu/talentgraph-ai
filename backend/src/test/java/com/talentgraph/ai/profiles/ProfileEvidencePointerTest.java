package com.talentgraph.ai.profiles;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class ProfileEvidencePointerTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PAYLOAD = """
            {
              "suggestions": [
                {
                  "factType": "SKILL",
                  "value": "Docker",
                  "evidence": [
                    {"path": "/text", "start": 0, "end": 6}
                  ]
                }
              ]
            }
            """;

    @Test
    void validatesTg006AndTg007JsonPointerStrictly() {
        assertThat(ProfileService.evidencePathPresent(JSON, PAYLOAD, "/suggestions/0/evidence/0")).isTrue();
        assertThat(ProfileService.evidencePathPresent(JSON, PAYLOAD, "/text")).isFalse();
        assertThat(ProfileService.evidencePathPresent(JSON, PAYLOAD, "/suggestions/1/evidence/0")).isFalse();
        assertThat(ProfileService.evidencePathPresent(JSON, PAYLOAD, "/suggestions/0/evidence/1")).isFalse();
        assertThat(ProfileService.evidencePathPresent(JSON, PAYLOAD, "/suggestions/00/evidence/0")).isFalse();
        assertThat(ProfileService.evidencePathPresent(JSON, PAYLOAD, " /suggestions/0/evidence/0 ")).isFalse();
        assertThat(ProfileService.evidencePathPresent(JSON, PAYLOAD, "skills[0]")).isFalse();
        assertThat(ProfileService.evidencePathPresent(JSON, "{\"suggestions\":[{\"evidence\":[{\"path\":\"/text\",\"start\":5,\"end\":5}]}]}", "/suggestions/0/evidence/0")).isFalse();
    }
}
