package com.talentgraph.ai.discovery;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

final class MatchingModels {

    static final String SCORING_VERSION = "match-v1";

    private MatchingModels() {}

    enum ComponentStatus {
        AVAILABLE,
        UNKNOWN,
        UNAVAILABLE,
    }

    enum GapStatus {
        SUPPORTED,
        CONFIRMED_MISSING,
        UNKNOWN,
    }

    record Component(ComponentStatus status, BigDecimal score, String reason, List<String> evidence) {
        Component {
            evidence = evidence == null ? List.of() : List.copyOf(evidence);
        }

        static Component available(BigDecimal score, String reason, List<String> evidence) {
            return new Component(ComponentStatus.AVAILABLE, score, reason, evidence);
        }

        static Component unknown(String reason) {
            return new Component(ComponentStatus.UNKNOWN, null, reason, List.of());
        }

        static Component unavailable(String reason) {
            return new Component(ComponentStatus.UNAVAILABLE, null, reason, List.of());
        }
    }

    record Components(Component skill, Component semantic, Component experience, Component other) {}

    record SkillGap(
        UUID canonicalSkillId,
        String taxonomyVersion,
        GapStatus status,
        String reason,
        String learningDirection
    ) {}

    record Recommendation(JobPublic job, Component fit, String scoringVersion) {}

    record Explanation(UUID jobId, String scoringVersion, Components components, List<SkillGap> gaps) {
        Explanation {
            gaps = gaps == null ? List.of() : List.copyOf(gaps);
        }
    }

    record MatchEvaluation(Component fit, Components components, List<SkillGap> gaps, int availableWeight) {}
}
