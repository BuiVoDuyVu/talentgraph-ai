package com.talentgraph.ai.discovery;

import com.talentgraph.ai.discovery.MatchingModels.Component;
import com.talentgraph.ai.discovery.MatchingModels.ComponentStatus;
import com.talentgraph.ai.discovery.MatchingModels.Components;
import com.talentgraph.ai.discovery.MatchingModels.GapStatus;
import com.talentgraph.ai.discovery.MatchingModels.MatchEvaluation;
import com.talentgraph.ai.discovery.MatchingModels.SkillGap;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class MatchingEngine {

    static final int WEIGHT_SKILL = 45;
    static final int WEIGHT_SEMANTIC = 30;
    static final int WEIGHT_EXPERIENCE = 20;
    static final int WEIGHT_OTHER = 5;
    private static final int TOTAL_WEIGHT = WEIGHT_SKILL + WEIGHT_SEMANTIC + WEIGHT_EXPERIENCE + WEIGHT_OTHER;
    private static final int SCALE = 6;
    private static final int MAX_EVIDENCE_CODE_POINTS = 120;
    private static final BigDecimal ZERO = new BigDecimal("0.000000");
    private static final BigDecimal HALF = new BigDecimal("0.500000");
    private static final BigDecimal ONE = new BigDecimal("1.000000");

    private MatchingEngine() {}

    record SkillKey(UUID canonicalSkillId, String taxonomyVersion) {}

    record CandidateSkillFact(
        UUID canonicalSkillId,
        String taxonomyVersion,
        String assertionStatus,
        String value
    ) {}

    record CandidateEvidence(
        UUID profileId,
        long revision,
        String location,
        String experienceBand,
        Map<SkillKey, CandidateSkillFact> skills
    ) {}

    record JobCandidate(JobPublic job, BigDecimal cosineDistance) {}

    static MatchEvaluation evaluate(
        CandidateEvidence candidate,
        JobCandidate jobCandidate,
        String activeModelSpace
    ) {
        List<SkillGap> gaps = new ArrayList<>();
        Component skill = evaluateSkill(candidate.skills(), jobCandidate.job().requirements(), gaps);
        Component semantic = evaluateSemantic(jobCandidate.cosineDistance(), activeModelSpace);
        Component experience = evaluateExperience(
            candidate.experienceBand(),
            jobCandidate.job().experienceBand()
        );
        Component other = evaluateOther(candidate.location(), jobCandidate.job().location());
        var components = new Components(skill, semantic, experience, other);
        var aggregated = aggregate(components);
        return new MatchEvaluation(
            aggregated.fit(),
            components,
            List.copyOf(gaps),
            aggregated.availableWeight()
        );
    }

    private static Component evaluateSkill(
        Map<SkillKey, CandidateSkillFact> candidateSkills,
        List<JobPublic.Requirement> rawRequirements,
        List<SkillGap> gaps
    ) {
        if (rawRequirements == null || rawRequirements.isEmpty()) {
            return Component.unknown("Job lists no structured skill requirements.");
        }
        Map<SkillKey, JobPublic.Requirement> unique = new LinkedHashMap<>();
        for (JobPublic.Requirement req : rawRequirements) {
            if (req == null || req.canonicalSkillId() == null || req.taxonomyVersion() == null) continue;
            unique.putIfAbsent(new SkillKey(req.canonicalSkillId(), req.taxonomyVersion()), req);
        }
        if (unique.isEmpty()) {
            return Component.unknown("Job lists no structured skill requirements.");
        }
        int supported = 0;
        int confirmedMissing = 0;
        List<String> evidence = new ArrayList<>();
        for (var entry : unique.entrySet()) {
            SkillKey key = entry.getKey();
            CandidateSkillFact fact = candidateSkills.get(key);
            if (fact == null) {
                gaps.add(
                    new SkillGap(
                        key.canonicalSkillId(),
                        key.taxonomyVersion(),
                        GapStatus.UNKNOWN,
                        "No owner assertion recorded for this skill and taxonomy version.",
                        null
                    )
                );
            } else if ("SUPPORTED".equals(fact.assertionStatus())) {
                supported++;
                String label = safeLabel(fact.value(), "skill");
                evidence.add("Owner-confirmed " + label);
                gaps.add(
                    new SkillGap(
                        key.canonicalSkillId(),
                        key.taxonomyVersion(),
                        GapStatus.SUPPORTED,
                        "Owner confirmed " + label + ".",
                        null
                    )
                );
            } else if ("CONFIRMED_MISSING".equals(fact.assertionStatus())) {
                confirmedMissing++;
                String label = safeLabel(fact.value(), "skill");
                gaps.add(
                    new SkillGap(
                        key.canonicalSkillId(),
                        key.taxonomyVersion(),
                        GapStatus.CONFIRMED_MISSING,
                        "Owner explicitly marked " + label + " as missing.",
                        "Build practical hands-on experience with " + label + " for this role's requirement."
                    )
                );
            } else {
                gaps.add(
                    new SkillGap(
                        key.canonicalSkillId(),
                        key.taxonomyVersion(),
                        GapStatus.UNKNOWN,
                        "No owner assertion recorded for this skill and taxonomy version.",
                        null
                    )
                );
            }
        }
        int assessed = supported + confirmedMissing;
        if (assessed == 0) {
            return Component.unknown("No candidate skill assertions match the job requirements.");
        }
        BigDecimal score = BigDecimal.valueOf(supported).divide(
            BigDecimal.valueOf(assessed),
            SCALE,
            RoundingMode.HALF_UP
        );
        int unknownCount = unique.size() - assessed;
        String reason = unknownCount == 0
            ? supported + " of " + assessed + " assessed skills are supported."
            : supported +
            " of " +
            assessed +
            " assessed skills are supported (" +
            unknownCount +
            " requirement(s) remain unknown and are not scored as zero).";
        return Component.available(score, reason, evidence);
    }

    private static Component evaluateSemantic(BigDecimal cosineDistance, String activeModelSpace) {
        if (cosineDistance == null || activeModelSpace == null || activeModelSpace.isBlank()) {
            return Component.unavailable("Compatible vector unavailable.");
        }
        BigDecimal similarity = ONE.subtract(cosineDistance);
        if (similarity.compareTo(ZERO) < 0) similarity = ZERO;
        else if (similarity.compareTo(ONE) > 0) similarity = ONE;
        similarity = similarity.setScale(SCALE, RoundingMode.HALF_UP);
        return Component.available(
            similarity,
            "Compatible profile and job vectors compared in active model space.",
            List.of("Model space: " + activeModelSpace)
        );
    }

    private static Component evaluateExperience(String profileBand, String jobBand) {
        Integer profileOrdinal = bandOrdinal(profileBand);
        Integer jobOrdinal = bandOrdinal(jobBand);
        if (profileOrdinal == null) {
            return Component.unknown("Experience evidence absent.");
        }
        if (jobOrdinal == null) {
            return Component.unknown("Job experience band absent.");
        }
        int diff = Math.abs(profileOrdinal - jobOrdinal);
        BigDecimal score = switch (diff) {
            case 0 -> ONE;
            case 1 -> HALF;
            default -> ZERO;
        };
        String reason = switch (diff) {
            case 0 -> "Profile experience band matches job band (" + jobBand + ").";
            case 1 -> "Profile experience band (" +
            profileBand +
            ") is adjacent to job band (" +
            jobBand +
            ").";
            default -> "Profile experience band (" +
            profileBand +
            ") differs from job band (" +
            jobBand +
            ").";
        };
        return Component.available(
            score,
            reason,
            List.of("Profile experience band: " + profileBand, "Job experience band: " + jobBand)
        );
    }

    private static Component evaluateOther(String profileLocation, String jobLocation) {
        String cleanProfile = cleanText(profileLocation);
        if (cleanProfile == null) {
            return Component.unknown("No other evidence.");
        }
        String cleanJob = cleanText(jobLocation);
        if (cleanJob == null) {
            return Component.unknown("Job location evidence absent.");
        }
        String normProfile = cleanProfile.toLowerCase(Locale.ROOT);
        String normJob = cleanJob.toLowerCase(Locale.ROOT);
        if (normProfile.equals(normJob) || normJob.contains(normProfile) || normProfile.contains(normJob)) {
            return Component.available(
                ONE,
                "Profile location aligns with job location.",
                List.of("Location match: " + cleanProfile)
            );
        }
        if (normProfile.contains("remote") || normJob.contains("remote")) {
            return Component.available(
                HALF,
                "Remote location preference provides partial alignment.",
                List.of("Profile location: " + cleanProfile, "Job location: " + cleanJob)
            );
        }
        return Component.available(
            ZERO,
            "Profile location differs from job location.",
            List.of("Profile location: " + cleanProfile, "Job location: " + cleanJob)
        );
    }

    private record Aggregated(Component fit, int availableWeight) {}

    private static Aggregated aggregate(Components c) {
        record Weighted(String name, int weight, Component component) {}
        List<Weighted> entries = List.of(
            new Weighted("skill", WEIGHT_SKILL, c.skill()),
            new Weighted("semantic", WEIGHT_SEMANTIC, c.semantic()),
            new Weighted("experience", WEIGHT_EXPERIENCE, c.experience()),
            new Weighted("other", WEIGHT_OTHER, c.other())
        );
        BigDecimal weightedSum = BigDecimal.ZERO;
        int availableWeight = 0;
        int availableCount = 0;
        List<String> evidence = new ArrayList<>(4);
        for (Weighted entry : entries) {
            if (
                entry.component().status() == ComponentStatus.AVAILABLE && entry.component().score() != null
            ) {
                weightedSum = weightedSum.add(
                    entry.component().score().multiply(BigDecimal.valueOf(entry.weight()))
                );
                availableWeight += entry.weight();
                availableCount++;
                evidence.add(
                    entry.name() +
                        ": " +
                        entry.component().score().toPlainString() +
                        " (weight " +
                        entry.weight() +
                        ")"
                );
            } else {
                evidence.add(entry.name() + ": " + entry.component().status().name());
            }
        }
        if (availableWeight == 0) {
            return new Aggregated(
                Component.unknown("Insufficient evidence to compute an advisory fit score."),
                0
            );
        }
        BigDecimal score = weightedSum.divide(
            BigDecimal.valueOf(availableWeight),
            SCALE,
            RoundingMode.HALF_UP
        );
        String reason = availableWeight == TOTAL_WEIGHT
            ? "Advisory fit over 4/4 available components (weights 45/30/20/5, uncalibrated hypothesis; not a hiring probability)."
            : "Advisory fit over " +
            availableCount +
            "/4 available components (weight coverage " +
            availableWeight +
            "/100; omitted unknown/unavailable components are not scored as zero; not a hiring probability).";
        return new Aggregated(Component.available(score, reason, evidence), availableWeight);
    }

    private static Integer bandOrdinal(String band) {
        if (band == null) return null;
        return switch (band) {
            case "ENTRY" -> 0;
            case "MID" -> 1;
            case "SENIOR" -> 2;
            default -> null;
        };
    }

    private static String safeLabel(String raw, String fallback) {
        String clean = cleanText(raw);
        return clean == null ? fallback : clean;
    }

    private static String cleanText(String raw) {
        String redacted = ProjectionText.searchable(raw);
        if (redacted == null || redacted.isBlank()) return null;
        if (redacted.codePointCount(0, redacted.length()) <= MAX_EVIDENCE_CODE_POINTS) return redacted;
        int endIndex = redacted.offsetByCodePoints(0, MAX_EVIDENCE_CODE_POINTS);
        return redacted.substring(0, endIndex).strip();
    }
}
