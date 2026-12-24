package com.talentgraph.ai.discovery;

import com.talentgraph.ai.shared.ports.DiscoveryCacheInvalidationPort;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class EmbeddingMaterializationRepository {

    enum Owner {
        PROFILE,
        JOB,
    }

    enum Publication {
        CREATED,
        REUSED,
        STALE_OR_INELIGIBLE,
    }

    record Position(Instant updatedAt, UUID documentId) {}

    record Snapshot(
        UUID documentId,
        Owner owner,
        UUID ownerId,
        UUID authorityId,
        long sourceRevision,
        String contentHash,
        String authorizedText,
        String projectionVersion,
        boolean reused
    ) {}

    private static final String ELIGIBLE_DOCUMENTS = """
        FROM search_document sd
        LEFT JOIN profile p ON p.id = sd.profile_id
        LEFT JOIN account a ON a.id = p.account_id
        LEFT JOIN job j ON j.id = sd.job_id
        LEFT JOIN company c ON c.id = j.company_id
        WHERE sd.projection_version = ?
          AND (
              (sd.profile_id IS NOT NULL AND p.revoked_at IS NULL AND p.synthetic_fixture
               AND p.fixture_provenance_hash IS NOT NULL AND p.discovery_opt_in
               AND a.enabled AND a.role = 'CANDIDATE' AND sd.source_revision = p.revision)
              OR
              (sd.job_id IS NOT NULL AND c.enabled AND j.state = 'PUBLISHED'
               AND j.cleared_content_revision = j.content_revision AND sd.source_revision = j.content_revision)
          )
        """;

    private static final String COMPATIBLE_EXISTS = """
        EXISTS (
            SELECT 1 FROM embedding e
            WHERE e.document_id = sd.id AND e.content_hash = sd.content_hash
              AND e.model_version = ? AND e.dimensions = ?
        )
        """;

    private static final String PENDING =
        """
            SELECT sd.id, sd.updated_at
            """ +
        ELIGIBLE_DOCUMENTS +
        " AND NOT " +
        COMPATIBLE_EXISTS;

    private static final String PENDING_ORDER = " ORDER BY sd.updated_at ASC, sd.id ASC LIMIT ?";

    private static final String LOAD =
        """
            SELECT sd.id, sd.profile_id, sd.job_id, COALESCE(p.account_id, j.company_id) AS authority_id,
                   sd.source_revision, sd.content_hash, sd.authorized_text, sd.projection_version,
            """ +
        COMPATIBLE_EXISTS +
        " AS reused " +
        ELIGIBLE_DOCUMENTS +
        " AND sd.id = ?";

    private final JdbcTemplate db;

    private final DiscoveryCacheInvalidationPort invalidation;

    EmbeddingMaterializationRepository(DiscoveryCacheInvalidationPort invalidation, @Lazy JdbcTemplate db) {
        this.db = db;
        this.invalidation = invalidation;
    }

    List<Position> listPending(String space, int dimensions, int limit, Position after) {
        if (after == null) {
            return db.query(
                PENDING + PENDING_ORDER,
                this::position,
                DiscoveryProjectionPort.PROJECTION_VERSION,
                space,
                dimensions,
                limit
            );
        }
        return db.query(
            PENDING + " AND (sd.updated_at, sd.id) > (?, ?) " + PENDING_ORDER,
            this::position,
            DiscoveryProjectionPort.PROJECTION_VERSION,
            space,
            dimensions,
            OffsetDateTime.ofInstant(after.updatedAt(), ZoneOffset.UTC),
            after.documentId(),
            limit
        );
    }

    Optional<Snapshot> load(UUID documentId, String space, int dimensions) {
        return db
            .query(
                LOAD,
                this::snapshot,
                space,
                dimensions,
                DiscoveryProjectionPort.PROJECTION_VERSION,
                documentId
            )
            .stream()
            .findFirst();
    }

    Publication publish(
        Snapshot snapshot,
        String space,
        int dimensions,
        String vector,
        BooleanSupplier activeStillMatches
    ) {
        if (
            !lockOwner(snapshot) ||
            !lockPresent("SELECT id FROM search_document WHERE id = ? FOR UPDATE", snapshot.documentId())
        ) return Publication.STALE_OR_INELIGIBLE;
        var current = load(snapshot.documentId(), space, dimensions);
        if (current.isEmpty() || !matches(snapshot, current.get()) || !activeStillMatches.getAsBoolean()) {
            return Publication.STALE_OR_INELIGIBLE;
        }
        invalidation.corpus(snapshot.owner() == Owner.JOB);
        pruneDocument(snapshot, space, dimensions);
        return insert(snapshot, space, dimensions, vector) ? Publication.CREATED : Publication.REUSED;
    }

    int purge(String space, int dimensions) {
        List<UUID> locked = lockIncompatibleDocuments(space, dimensions);
        if (locked.isEmpty()) return 0;
        invalidation.corpus(true);
        invalidation.corpus(false);
        String ids = locked.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}"));
        // READ COMMITTED sees the current hash after any wait for a projection lock.
        return db.update(
            """
            DELETE FROM embedding e USING search_document sd
            WHERE e.document_id = sd.id AND sd.id = ANY(?::uuid[])
              AND (e.model_version <> ? OR e.dimensions <> ? OR e.content_hash <> sd.content_hash)
            """,
            ids,
            space,
            dimensions
        );
    }

    private Position position(ResultSet row, int index) throws SQLException {
        return new Position(
            row.getObject("updated_at", OffsetDateTime.class).toInstant(),
            row.getObject("id", UUID.class)
        );
    }

    private Snapshot snapshot(ResultSet row, int index) throws SQLException {
        UUID profileId = row.getObject("profile_id", UUID.class);
        return new Snapshot(
            row.getObject("id", UUID.class),
            profileId != null ? Owner.PROFILE : Owner.JOB,
            profileId != null ? profileId : row.getObject("job_id", UUID.class),
            row.getObject("authority_id", UUID.class),
            row.getLong("source_revision"),
            row.getString("content_hash"),
            row.getString("authorized_text"),
            row.getString("projection_version"),
            row.getBoolean("reused")
        );
    }

    private boolean lockOwner(Snapshot snapshot) {
        return switch (snapshot.owner()) {
            case PROFILE -> lockPresent(
                "SELECT id FROM account WHERE id = ? FOR SHARE",
                snapshot.authorityId()
            ) &&
            lockPresent(
                "SELECT id FROM profile WHERE id = ? AND account_id = ? FOR SHARE",
                snapshot.ownerId(),
                snapshot.authorityId()
            );
            case JOB -> lockPresent(
                "SELECT id FROM company WHERE id = ? FOR SHARE",
                snapshot.authorityId()
            ) &&
            lockPresent(
                "SELECT id FROM job WHERE id = ? AND company_id = ? FOR SHARE",
                snapshot.ownerId(),
                snapshot.authorityId()
            );
        };
    }

    private boolean lockPresent(String sql, UUID... ids) {
        return !db.queryForList(sql, UUID.class, (Object[]) ids).isEmpty();
    }

    private static boolean matches(Snapshot snapshot, Snapshot current) {
        return (
            snapshot.owner() == current.owner() &&
            snapshot.ownerId().equals(current.ownerId()) &&
            snapshot.authorityId().equals(current.authorityId()) &&
            snapshot.sourceRevision() == current.sourceRevision() &&
            snapshot.contentHash().equals(current.contentHash()) &&
            snapshot.authorizedText().equals(current.authorizedText()) &&
            snapshot.projectionVersion().equals(current.projectionVersion())
        );
    }

    private void pruneDocument(Snapshot snapshot, String space, int dimensions) {
        // Dimensions are not in the key, so remove an incompatible exact-key row before inserting.
        db.update(
            """
            DELETE FROM embedding WHERE document_id = ?
              AND (model_version <> ? OR dimensions <> ? OR content_hash <> ?)
            """,
            snapshot.documentId(),
            space,
            dimensions,
            snapshot.contentHash()
        );
    }

    private boolean insert(Snapshot snapshot, String space, int dimensions, String vector) {
        return (
            db.update(
                """
                INSERT INTO embedding (document_id, model_version, content_hash, vec, dimensions)
                VALUES (?, ?, ?, ?::vector, ?)
                ON CONFLICT (document_id, model_version, content_hash) DO NOTHING
                """,
                snapshot.documentId(),
                space,
                snapshot.contentHash(),
                vector,
                dimensions
            ) ==
            1
        );
    }

    private List<UUID> lockIncompatibleDocuments(String space, int dimensions) {
        return db.queryForList(
            """
            SELECT sd.id FROM search_document sd
            WHERE EXISTS (
                SELECT 1 FROM embedding e
                WHERE e.document_id = sd.id
                  AND (e.model_version <> ? OR e.dimensions <> ? OR e.content_hash <> sd.content_hash)
            )
            ORDER BY sd.id ASC FOR UPDATE OF sd
            """,
            UUID.class,
            space,
            dimensions
        );
    }
}
