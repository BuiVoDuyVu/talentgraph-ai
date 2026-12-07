package com.talentgraph.ai.resumes.extraction;

import java.util.List;
import java.util.UUID;

record ExtractionView(
    String schemaVersion,
    UUID extractionId,
    long sourceRevision,
    String promptVersion,
    String modelVersion,
    String taxonomyVersion,
    List<Suggestion> suggestions,
    List<String> unknownFields
) {
    record Suggestion(
        String factType,
        String value,
        String originalTerm,
        UUID canonicalSkillId,
        String taxonomyVersion,
        String ambiguityStatus,
        List<EvidenceOffsetResolver.Span> evidence
    ) {}
}
