package com.talentgraph.ai.resumes.parsing;

import java.nio.file.Path;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * End-to-end local Stage 1 CV Screening facade uniting safe parsing, NFC normalization, PII/secret
 * redaction, privacy-preserving owner-scoped duplicate detection, and deterministic quality screening.
 * Consumed by TG-025's persistent processing worker before any Stage 2 AI dispatch.
 */
@Service
public class Stage1ScreeningEvaluator {
    public record Stage1Evaluation(
            SafeDocumentParser.ParseResult parseResult,
            OwnerDuplicateDetector.DuplicateMatch duplicateMatch,
            Stage1CvQualityGate.ScreeningDecision decision) {}

    private final SafeDocumentParser parser;
    private final OwnerDuplicateDetector duplicateDetector;
    private final Stage1CvQualityGate qualityGate;

    public Stage1ScreeningEvaluator(
            SafeDocumentParser parser,
            OwnerDuplicateDetector duplicateDetector,
            Stage1CvQualityGate qualityGate) {
        this.parser = parser;
        this.duplicateDetector = duplicateDetector;
        this.qualityGate = qualityGate;
    }

    public Stage1Evaluation evaluateFile(
            UUID profileId,
            UUID resumeId,
            String mediaType,
            String binaryContentDigestSha256,
            Path committedObjectPath) {
        SafeDocumentParser.ParseResult parsed = parser.parseFile(committedObjectPath, mediaType);
        return finishEvaluation(profileId, resumeId, binaryContentDigestSha256, parsed);
    }

    public Stage1Evaluation evaluateBytes(
            UUID profileId,
            UUID resumeId,
            String mediaType,
            String binaryContentDigestSha256,
            byte[] bytes) {
        SafeDocumentParser.ParseResult parsed = parser.parseBytes(bytes, mediaType);
        return finishEvaluation(profileId, resumeId, binaryContentDigestSha256, parsed);
    }

    private Stage1Evaluation finishEvaluation(
            UUID profileId,
            UUID resumeId,
            String binaryContentDigestSha256,
            SafeDocumentParser.ParseResult parsed) {
        OwnerDuplicateDetector.DuplicateMatch dup = null;
        if (parsed.success()) {
            dup = duplicateDetector.findOwnerDuplicate(
                    profileId,
                    resumeId,
                    binaryContentDigestSha256,
                    parsed.normalizedTextSha256(),
                    parsed.simhash64());
        }
        Stage1CvQualityGate.ScreeningDecision decision = qualityGate.evaluate(parsed, dup);
        return new Stage1Evaluation(parsed, dup, decision);
    }
}
