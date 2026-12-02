package com.talentgraph.ai.resumes.parsing;

import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Privacy-preserving owner-scoped exact & near-duplicate detector (FR-27, ADR-016).
 * Every SQL query filters strictly by profile_id = ?, r.revoked_at IS NULL, and the latest
 * processing_job.processing_version per resume — cross-owner duplicate comparison or stale-version
 * matching is structurally impossible.
 */
@Component
public class OwnerDuplicateDetector {
    private static final String LATEST_VERSION_FILTER = """
            AND NOT EXISTS (
                SELECT 1
                FROM processing_job pj_cur
                JOIN processing_job pj_newer
                  ON pj_newer.resume_id = pj_cur.resume_id
                 AND pj_newer.processing_version > pj_cur.processing_version
                WHERE pj_cur.id = s.processing_job_id
            )
            """;

    public enum MatchKind {
        EXACT_BINARY,
        EXACT_NORMALIZED_TEXT,
        NEAR_DUPLICATE
    }

    public record DuplicateMatch(MatchKind kind, UUID priorResumeId, String reasonCode, Integer hammingDistance) {
        public boolean isExactDuplicate() {
            return kind == MatchKind.EXACT_BINARY || kind == MatchKind.EXACT_NORMALIZED_TEXT;
        }

        public boolean isNearDuplicate() {
            return kind == MatchKind.NEAR_DUPLICATE;
        }
    }

    private final JdbcTemplate db;
    private final ParserProperties props;

    public OwnerDuplicateDetector(@Lazy JdbcTemplate db, ParserProperties props) {
        this.db = db;
        this.props = props;
    }

    /**
     * Checks prior non-revoked resumes belonging EXCLUSIVELY to profileId (never cross-owner),
     * matching strictly against each prior resume's latest processing_version screening result = VALID.
     */
    public DuplicateMatch findOwnerDuplicate(
            UUID profileId,
            UUID currentResumeId,
            String binaryContentDigestSha256,
            String normalizedTextSha256,
            Long simhash64) {
        if (profileId == null || currentResumeId == null) {
            return null;
        }

        // 1. Same-profile exact binary SHA-256 match against a prior latest-version VALID non-revoked resume.
        if (binaryContentDigestSha256 != null && !binaryContentDigestSha256.isBlank()) {
            var binaryMatches = db.queryForList("""
                    SELECT r.id
                    FROM resume r
                    JOIN cv_screening_result s ON s.profile_id = r.profile_id AND s.resume_id = r.id
                    WHERE r.profile_id = ?
                      AND r.id <> ?
                      AND r.revoked_at IS NULL
                      AND r.content_digest = ?
                      AND s.screening_status = 'VALID'
                    """ + LATEST_VERSION_FILTER + """
                    ORDER BY r.uploaded_at ASC, r.id ASC
                    LIMIT 1
                    """, UUID.class, profileId, currentResumeId, binaryContentDigestSha256);
            if (!binaryMatches.isEmpty()) {
                return new DuplicateMatch(
                        MatchKind.EXACT_BINARY, binaryMatches.getFirst(), "EXACT_BINARY_DUPLICATE", 0);
            }
        }

        // 2. Same-profile exact normalized-text SHA-256 match (uses cv_screening_owner_norm_hash index).
        if (normalizedTextSha256 != null && !normalizedTextSha256.isBlank()) {
            var normMatches = db.queryForList("""
                    SELECT s.resume_id
                    FROM cv_screening_result s
                    JOIN resume r ON r.profile_id = s.profile_id AND r.id = s.resume_id
                    WHERE s.profile_id = ?
                      AND s.normalized_text_sha256 = ?
                      AND s.resume_id <> ?
                      AND s.screening_status = 'VALID'
                      AND r.revoked_at IS NULL
                    """ + LATEST_VERSION_FILTER + """
                    ORDER BY r.uploaded_at ASC, r.id ASC
                    LIMIT 1
                    """, UUID.class, profileId, normalizedTextSha256, currentResumeId);
            if (!normMatches.isEmpty()) {
                return new DuplicateMatch(
                        MatchKind.EXACT_NORMALIZED_TEXT, normMatches.getFirst(), "EXACT_NORMALIZED_TEXT_DUPLICATE", 0);
            }
        }

        // 3. Same-profile 64-bit SimHash near-duplicate revision check (strictly profile_id scoped & latest version).
        if (simhash64 != null) {
            List<SimHashCandidate> candidates = db.query("""
                    SELECT s.resume_id, s.simhash64
                    FROM cv_screening_result s
                    JOIN resume r ON r.profile_id = s.profile_id AND r.id = s.resume_id
                    WHERE s.profile_id = ?
                      AND s.simhash64 IS NOT NULL
                      AND s.resume_id <> ?
                      AND s.screening_status = 'VALID'
                      AND r.revoked_at IS NULL
                    """ + LATEST_VERSION_FILTER + """
                    ORDER BY r.uploaded_at DESC, r.id ASC
                    LIMIT 100
                    """, (rs, i) -> new SimHashCandidate(
                    rs.getObject("resume_id", UUID.class),
                    rs.getLong("simhash64")), profileId, currentResumeId);

            SimHashCandidate best = null;
            int bestDistance = Integer.MAX_VALUE;
            for (SimHashCandidate cand : candidates) {
                int dist = SimHash64.hammingDistance(simhash64, cand.simhash64());
                if (dist <= props.nearDuplicateMaxHamming() && dist < bestDistance) {
                    best = cand;
                    bestDistance = dist;
                }
            }
            if (best != null) {
                return new DuplicateMatch(
                        MatchKind.NEAR_DUPLICATE, best.resumeId(), "NEAR_DUPLICATE_REVISION", bestDistance);
            }
        }

        return null;
    }

    private record SimHashCandidate(UUID resumeId, long simhash64) {}
}
