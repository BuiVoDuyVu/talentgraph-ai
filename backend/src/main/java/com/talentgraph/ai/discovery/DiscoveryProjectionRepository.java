package com.talentgraph.ai.discovery;

import com.talentgraph.ai.discovery.CanonicalProjectionSerializer.Document;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class DiscoveryProjectionRepository {

    private static final String UPSERT = """
        INSERT INTO search_document(
            id, %1$s, authorized_text, source_revision, content_hash,
            fts_vector, projection_version, canonical_skill_ids,
            experience_band, location, employment_type, updated_at)
        VALUES (?, ?, ?, ?, ?, to_tsvector('simple', ?), ?, ?::uuid[], ?, ?, ?, clock_timestamp())
        ON CONFLICT (%1$s) WHERE %1$s IS NOT NULL DO UPDATE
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
        """;

    enum Owner {
        PROFILE("profile_id"),
        JOB("job_id");

        private final String column;

        Owner(String column) {
            this.column = column;
        }
    }

    private final JdbcTemplate db;

    DiscoveryProjectionRepository(@Lazy JdbcTemplate db) {
        this.db = db;
    }

    void upsert(Owner owner, UUID ownerId, long revision, Document projection) {
        // The conflict target comes from the closed owner enum. All owner data remains bound.
        UUID documentId = db.queryForObject(
            UPSERT.formatted(owner.column),
            UUID.class,
            UUID.randomUUID(),
            ownerId,
            projection.authorizedText(),
            revision,
            projection.contentHash(),
            projection.ftsText(),
            DiscoveryProjectionPort.PROJECTION_VERSION,
            uuidArray(projection.canonicalSkillIds()),
            projection.experienceBand(),
            projection.location(),
            projection.employmentType()
        );
        db.update(
            "DELETE FROM embedding WHERE document_id = ? AND content_hash <> ?",
            documentId,
            projection.contentHash()
        );
    }

    void invalidate(Owner owner, UUID ownerId) {
        // Embeddings are removed by the foreign key's ON DELETE CASCADE.
        db.update("DELETE FROM search_document WHERE " + owner.column + " = ?", ownerId);
    }

    void invalidateJobs(List<UUID> jobIds) {
        var documentIds = db.queryForList(
            """
            SELECT id FROM search_document
            WHERE job_id = ANY(?::uuid[])
            ORDER BY id ASC
            FOR UPDATE
            """,
            UUID.class,
            uuidArray(jobIds)
        );
        for (UUID docId : documentIds) {
            db.update("DELETE FROM search_document WHERE id = ?", docId);
        }
    }

    private static String uuidArray(List<UUID> ids) {
        return ids
            .stream()
            .distinct()
            .sorted()
            .map(UUID::toString)
            .collect(Collectors.joining(",", "{", "}"));
    }
}
