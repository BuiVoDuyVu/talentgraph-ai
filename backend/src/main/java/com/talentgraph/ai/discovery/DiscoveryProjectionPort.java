package com.talentgraph.ai.discovery;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owning Discovery write boundary invoked synchronously inside Profile and Recruitment transactions
 * so opt-out, edits, closure, suppression, and company enable/disable update projections atomically.
 */
@Service
public class DiscoveryProjectionPort {
    public static final String PROJECTION_VERSION = "v1";

    private final JdbcTemplate db;

    public DiscoveryProjectionPort(@Lazy JdbcTemplate db) {
        this.db = db;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void invalidateProfileProjection(UUID profileId) {
        // embedding rows reference search_document(id) ON DELETE CASCADE.
        db.update("DELETE FROM search_document WHERE profile_id = ?", profileId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void upsertJobProjection(UUID jobId, long contentRevision, String authorizedText,
                                    List<UUID> canonicalSkillIds, String experienceBand,
                                    String location, String employmentType) {
        String skillsArrayLiteral = "{" + canonicalSkillIds.stream()
                .distinct()
                .sorted()
                .map(UUID::toString)
                .collect(Collectors.joining(",")) + "}";
        String contentHash = sha256Hex(PROJECTION_VERSION + "\n"
                + contentRevision + "\n"
                + skillsArrayLiteral + "\n"
                + experienceBand + "\n"
                + employmentType + "\n"
                + location + "\n"
                + authorizedText);
        UUID newDocId = UUID.randomUUID();
        var ids = db.query("""
                INSERT INTO search_document(
                    id, job_id, authorized_text, source_revision, content_hash,
                    fts_vector, projection_version, canonical_skill_ids,
                    experience_band, location, employment_type, updated_at)
                VALUES (?, ?, ?, ?, ?, to_tsvector('simple', ?), ?, ?::uuid[], ?, ?, ?, clock_timestamp())
                ON CONFLICT (job_id) WHERE job_id IS NOT NULL DO UPDATE
                SET authorized_text = EXCLUDED.authorized_text,
                    source_revision = EXCLUDED.source_revision,
                    content_hash = EXCLUDED.content_hash,
                    fts_vector = EXCLUDED.fts_vector,
                    projection_version = EXCLUDED.projection_version,
                    canonical_skill_ids = EXCLUDED.canonical_skill_ids,
                    experience_band = EXCLUDED.experience_band,
                    location = EXCLUDED.location,
                    employment_type = EXCLUDED.employment_type,
                    updated_at = clock_timestamp()
                RETURNING id
                """, (rs, i) -> rs.getObject(1, UUID.class),
                newDocId, jobId, authorizedText, contentRevision, contentHash,
                authorizedText, PROJECTION_VERSION, skillsArrayLiteral,
                experienceBand, location, employmentType);
        if (!ids.isEmpty()) {
            db.update("DELETE FROM embedding WHERE document_id = ? AND content_hash <> ?", ids.getFirst(), contentHash);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void invalidateJobProjection(UUID jobId) {
        db.update("DELETE FROM search_document WHERE job_id = ?", jobId);
    }

    /**
     * Invalidates search_document projections for pre-locked job IDs in deterministic search_document.id ASC order
     * without reading Recruitment's job table from Discovery (TG19-H-2).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void invalidateJobProjections(List<UUID> sortedJobIds) {
        if (sortedJobIds == null || sortedJobIds.isEmpty()) {
            return;
        }
        String arrayLiteral = "{" + sortedJobIds.stream()
                .distinct()
                .sorted()
                .map(UUID::toString)
                .collect(Collectors.joining(",")) + "}";
        var docIds = db.queryForList("""
                SELECT id FROM search_document
                WHERE job_id = ANY(?::uuid[])
                ORDER BY id ASC
                FOR UPDATE
                """, UUID.class, arrayLiteral);
        for (UUID docId : docIds) {
            db.update("DELETE FROM search_document WHERE id = ?", docId);
        }
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
