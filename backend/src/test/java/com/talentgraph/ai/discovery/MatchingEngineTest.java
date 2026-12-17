package com.talentgraph.ai.discovery;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentgraph.ai.discovery.MatchingEngine.CandidateEvidence;
import com.talentgraph.ai.discovery.MatchingEngine.CandidateSkillFact;
import com.talentgraph.ai.discovery.MatchingEngine.JobCandidate;
import com.talentgraph.ai.discovery.MatchingEngine.SkillKey;
import com.talentgraph.ai.discovery.MatchingModels.ComponentStatus;
import com.talentgraph.ai.discovery.MatchingModels.GapStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MatchingEngineTest {

    private static final String MODEL = "mock:hash-1536:v1:1536";
    private static final UUID PROFILE = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final UUID JOB = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final UUID COMPANY = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final UUID SKILL_SQL = UUID.fromString("00000000-0000-4000-8000-000000000004");
    private static final UUID SKILL_INDEX = UUID.fromString("00000000-0000-4000-8000-000000000005");
    private static final UUID SKILL_MODEL = UUID.fromString("00000000-0000-4000-8000-000000000006");

    @Test
    void matchesFrozenContractExampleWithoutScoringUnknownSkillsOrMissingComponentsAsZero() {
        // 1 SUPPORTED (SQL), 1 CONFIRMED_MISSING (indexing), 1 UNKNOWN (data modeling) -> 1/2 = 0.500000
        // semantic = UNAVAILABLE (null vector), experience = UNKNOWN (null), other = UNKNOWN (null)
        // Aggregate fit MUST renormalize over available skill weight (45/45) = 0.500000, NOT 0.225!
        var candidate = new CandidateEvidence(
            PROFILE,
            1L,
            null,
            null,
            Map.of(
                new SkillKey(SKILL_SQL, "demo-1"),
                new CandidateSkillFact(SKILL_SQL, "demo-1", "SUPPORTED", "SQL"),
                new SkillKey(SKILL_INDEX, "demo-1"),
                new CandidateSkillFact(SKILL_INDEX, "demo-1", "CONFIRMED_MISSING", "indexing")
            )
        );
        var job = job(
            List.of(
                new JobPublic.Requirement(SKILL_SQL, "demo-1", "REQUIRED", null),
                new JobPublic.Requirement(SKILL_INDEX, "demo-1", "REQUIRED", null),
                new JobPublic.Requirement(SKILL_MODEL, "demo-1", "PREFERRED", null)
            ),
            "Da Nang",
            "MID"
        );

        var eval = MatchingEngine.evaluate(candidate, new JobCandidate(job, null), MODEL);

        assertThat(eval.components().skill().status()).isEqualTo(ComponentStatus.AVAILABLE);
        assertThat(eval.components().skill().score()).isEqualByComparingTo("0.500000");
        assertThat(eval.components().skill().evidence()).containsExactly("Owner-confirmed SQL");

        assertThat(eval.components().semantic().status()).isEqualTo(ComponentStatus.UNAVAILABLE);
        assertThat(eval.components().semantic().score()).isNull();
        assertThat(eval.components().experience().status()).isEqualTo(ComponentStatus.UNKNOWN);
        assertThat(eval.components().experience().score()).isNull();
        assertThat(eval.components().other().status()).isEqualTo(ComponentStatus.UNKNOWN);
        assertThat(eval.components().other().score()).isNull();

        assertThat(eval.availableWeight()).isEqualTo(45);
        assertThat(eval.fit().status()).isEqualTo(ComponentStatus.AVAILABLE);
        assertThat(eval.fit().score()).isEqualByComparingTo("0.500000");
        assertThat(eval.fit().reason()).contains("not scored as zero", "not a hiring probability");

        assertThat(eval.gaps()).hasSize(3);
        assertThat(eval.gaps().get(0).status()).isEqualTo(GapStatus.SUPPORTED);
        assertThat(eval.gaps().get(0).learningDirection()).isNull();
        assertThat(eval.gaps().get(1).status()).isEqualTo(GapStatus.CONFIRMED_MISSING);
        assertThat(eval.gaps().get(1).learningDirection()).isNotBlank();
        assertThat(eval.gaps().get(2).status()).isEqualTo(GapStatus.UNKNOWN);
        assertThat(eval.gaps().get(2).learningDirection()).isNull();
    }

    @Test
    void computesFullFourComponentWeightedScoreWithHypothesisWeights45_30_20_5() {
        var candidate = new CandidateEvidence(
            PROFILE,
            2L,
            "Da Nang",
            "ENTRY",
            Map.of(
                new SkillKey(SKILL_SQL, "mvp-1"),
                new CandidateSkillFact(SKILL_SQL, "mvp-1", "SUPPORTED", "SQL")
            )
        );
        var job = job(
            List.of(new JobPublic.Requirement(SKILL_SQL, "mvp-1", "REQUIRED", null)),
            "Da Nang",
            "MID"
        );
        // skill=1.0 (45), semantic=1-0.25=0.75 (30), experience=0.5 (20), other=1.0 (5)
        // weighted = (45*1.0 + 30*0.75 + 20*0.5 + 5*1.0) / 100 = (45 + 22.5 + 10 + 5) / 100 = 0.825000
        var eval = MatchingEngine.evaluate(
            candidate,
            new JobCandidate(job, new BigDecimal("0.250000")),
            MODEL
        );

        assertThat(eval.availableWeight()).isEqualTo(100);
        assertThat(eval.fit().status()).isEqualTo(ComponentStatus.AVAILABLE);
        assertThat(eval.fit().score()).isEqualByComparingTo("0.825000");
        assertThat(eval.fit().reason()).contains("45/30/20/5", "not a hiring probability");
        assertThat(eval.components().semantic().score()).isEqualByComparingTo("0.750000");
        assertThat(eval.components().experience().score()).isEqualByComparingTo("0.500000");
        assertThat(eval.components().other().score()).isEqualByComparingTo("1.000000");
    }

    @Test
    void returnsUnknownFitWhenAllComponentsLackEvidenceAndSeparatesTaxonomies() {
        // Candidate has SQL in demo-1, job requires SQL in mvp-1 -> MUST stay UNKNOWN!
        var candidate = new CandidateEvidence(
            PROFILE,
            1L,
            null,
            null,
            Map.of(
                new SkillKey(SKILL_SQL, "demo-1"),
                new CandidateSkillFact(SKILL_SQL, "demo-1", "SUPPORTED", "SQL")
            )
        );
        var job = job(
            List.of(new JobPublic.Requirement(SKILL_SQL, "mvp-1", "REQUIRED", null)),
            "Hanoi",
            "SENIOR"
        );

        var eval = MatchingEngine.evaluate(candidate, new JobCandidate(job, null), MODEL);

        assertThat(eval.components().skill().status()).isEqualTo(ComponentStatus.UNKNOWN);
        assertThat(eval.components().skill().score()).isNull();
        assertThat(eval.availableWeight()).isZero();
        assertThat(eval.fit().status()).isEqualTo(ComponentStatus.UNKNOWN);
        assertThat(eval.fit().score()).isNull();
        assertThat(eval.gaps())
            .singleElement()
            .satisfies(g -> assertThat(g.status()).isEqualTo(GapStatus.UNKNOWN));
    }

    @Test
    void clampsNegativeCosineSimilarityToZeroDeduplicatesRequirementsAndRedactsContactPii() {
        var candidate = new CandidateEvidence(
            PROFILE,
            3L,
            "Remote demo@example.invalid",
            "SENIOR",
            Map.of(
                new SkillKey(SKILL_SQL, "mvp-1"),
                new CandidateSkillFact(SKILL_SQL, "mvp-1", "SUPPORTED", "SQL demo@example.invalid")
            )
        );
        var job = job(
            List.of(
                new JobPublic.Requirement(SKILL_SQL, "mvp-1", "REQUIRED", null),
                new JobPublic.Requirement(SKILL_SQL, "mvp-1", "PREFERRED", null)
            ),
            "Ho Chi Minh City",
            "ENTRY"
        );

        // cosineDistance=1.6 -> 1 - 1.6 = -0.6 clamped to 0.000000
        // experience SENIOR vs ENTRY (diff=2) -> 0.000000
        // other Remote vs HCMC -> 0.500000
        var eval = MatchingEngine.evaluate(
            candidate,
            new JobCandidate(job, new BigDecimal("1.600000")),
            MODEL
        );

        assertThat(eval.gaps()).hasSize(1);
        assertThat(eval.components().skill().score()).isEqualByComparingTo("1.000000");
        assertThat(eval.components().skill().evidence().toString()).doesNotContain("demo@example.invalid");
        assertThat(eval.components().semantic().score()).isEqualByComparingTo("0.000000");
        assertThat(eval.components().experience().score()).isEqualByComparingTo("0.000000");
        assertThat(eval.components().other().score()).isEqualByComparingTo("0.500000");
        assertThat(eval.components().other().evidence().toString()).doesNotContain("demo@example.invalid");
        // (45*1 + 30*0 + 20*0 + 5*0.5)/100 = 47.5 / 100 = 0.475000
        assertThat(eval.fit().score()).isEqualByComparingTo("0.475000");
    }

    @Test
    void handlesEmptyRequirementsAllConfirmedMissingBlankRedactedLocationAstralTruncationAndSemanticBounds() {
        String longAstral = "\uD83E\uDDEA".repeat(130);
        var candidate = new CandidateEvidence(
            PROFILE,
            4L,
            "demo@example.invalid",
            "MID",
            Map.of(
                new SkillKey(SKILL_SQL, "mvp-1"),
                new CandidateSkillFact(SKILL_SQL, "mvp-1", "CONFIRMED_MISSING", longAstral)
            )
        );
        // Empty requirements -> skill UNKNOWN; redacted-empty location -> other UNKNOWN;
        // negative cosineDistance -> clamped to 1.000000; blank activeModelSpace -> semantic UNAVAILABLE.
        var noReqJob = job(List.of(), "Da Nang", "MID");
        var noReqEval = MatchingEngine.evaluate(
            candidate,
            new JobCandidate(noReqJob, new BigDecimal("-0.050000")),
            MODEL
        );
        assertThat(noReqEval.components().skill().status()).isEqualTo(ComponentStatus.UNKNOWN);
        assertThat(noReqEval.components().skill().score()).isNull();
        assertThat(noReqEval.components().other().status()).isEqualTo(ComponentStatus.UNKNOWN);
        assertThat(noReqEval.components().other().score()).isNull();
        assertThat(noReqEval.components().semantic().status()).isEqualTo(ComponentStatus.AVAILABLE);
        assertThat(noReqEval.components().semantic().score()).isEqualByComparingTo("1.000000");

        var blankModelEval = MatchingEngine.evaluate(
            candidate,
            new JobCandidate(
                job(
                    List.of(new JobPublic.Requirement(SKILL_SQL, "mvp-1", "REQUIRED", null)),
                    "Da Nang",
                    "MID"
                ),
                BigDecimal.ZERO
            ),
            "   "
        );
        assertThat(blankModelEval.components().semantic().status()).isEqualTo(ComponentStatus.UNAVAILABLE);
        assertThat(blankModelEval.components().semantic().score()).isNull();
        assertThat(blankModelEval.components().skill().status()).isEqualTo(ComponentStatus.AVAILABLE);
        assertThat(blankModelEval.components().skill().score()).isEqualByComparingTo("0.000000");
        assertThat(blankModelEval.components().skill().evidence()).isEmpty();
        assertThat(blankModelEval.gaps())
            .singleElement()
            .satisfies(gap -> {
                assertThat(gap.status()).isEqualTo(GapStatus.CONFIRMED_MISSING);
                assertThat(gap.reason().codePointCount(0, gap.reason().length())).isLessThan(160);
                // Ensure zero broken UTF-16 surrogate pairs from code-point truncation.
                for (int i = 0; i < gap.reason().length(); i++) {
                    char ch = gap.reason().charAt(i);
                    if (Character.isHighSurrogate(ch)) {
                        assertThat(i + 1).isLessThan(gap.reason().length());
                        assertThat(Character.isLowSurrogate(gap.reason().charAt(++i))).isTrue();
                    } else {
                        assertThat(Character.isLowSurrogate(ch)).isFalse();
                    }
                }
            });
    }

    private static JobPublic job(List<JobPublic.Requirement> requirements, String location, String band) {
        return new JobPublic(
            JOB,
            COMPANY,
            "Synthetic Backend Role",
            "Synthetic job description",
            "Synthetic requirements",
            requirements,
            location,
            "FULL_TIME",
            band,
            Instant.EPOCH,
            1L
        );
    }
}
