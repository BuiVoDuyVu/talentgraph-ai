package com.talentgraph.ai.resumes;

import com.talentgraph.ai.resumes.parsing.SafeDocumentParser;
import java.util.UUID;

/**
 * Extension hook allowing TG-026/TG-027 (Tiered AI Provider + Structured Extraction Validator)
 * to plug directly into ProcessingJobWorker's fenced claim/publish pipeline strictly for
 * Stage-1-eligible (VALID / human-approved) resumes.
 */
public interface Stage2ExtractionHook {
    record Stage2Input(
            UUID jobId,
            UUID profileId,
            UUID resumeId,
            long sourceRevision,
            int processingVersion,
            SafeDocumentParser.ParseResult parseResult) {}

    record Stage2Result(
            boolean success,
            boolean retryEligible,
            String safeFailureReason,
            String extractionPayloadJson,
            String schemaVersion,
            String promptVersion,
            String modelVersion,
            String taxonomyVersion) {

        public static Stage2Result stage1OnlyPassThrough() {
            return new Stage2Result(true, false, null, null, null, null, null, null);
        }
    }

    Stage2Result execute(Stage2Input input);
}
