package com.talentgraph.ai.resumes.extraction;

import com.talentgraph.ai.resumes.Stage2ExtractionHook.Stage2Input;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class ExtractionRepository {

    private final JdbcTemplate jdbc;

    ExtractionRepository(@Lazy JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record Fixture(String mediaType, int size, String digest) {}

    record Stored(String state, String payload) {}

    Optional<Fixture> liveFixture(Stage2Input input) {
        return jdbc
            .query(
                """
                SELECT r.media_type,r.byte_size,r.content_digest FROM resume r
                JOIN profile p ON p.id=r.profile_id
                JOIN processing_job j ON j.resume_id=r.id
                WHERE j.id=? AND r.id=? AND p.id=? AND j.processing_version=?
                  AND r.source_revision=? AND j.generation=?
                  AND j.state='PROCESSING' AND j.lease_until>clock_timestamp()
                  AND r.revoked_at IS NULL AND p.revoked_at IS NULL
                """,
                (rs, n) -> new Fixture(rs.getString(1), rs.getInt(2), rs.getString(3)),
                input.jobId(),
                input.resumeId(),
                input.profileId(),
                input.processingVersion(),
                input.sourceRevision(),
                input.generation()
            )
            .stream()
            .findFirst();
    }

    boolean hasLiveProfile(UUID account) {
        return Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM profile WHERE account_id=? AND revoked_at IS NULL)",
                Boolean.class,
                account
            )
        );
    }

    Optional<Stored> findOwned(UUID account, UUID resume) {
        return jdbc
            .query(
                """
                SELECT j.state,e.payload_json::text FROM resume r JOIN profile p ON p.id=r.profile_id
                LEFT JOIN LATERAL (SELECT id,state FROM processing_job WHERE resume_id=r.id
                                   ORDER BY processing_version DESC LIMIT 1) j ON TRUE
                LEFT JOIN extraction e ON e.processing_job_id=j.id AND e.source_revision=r.source_revision
                WHERE r.id=? AND p.account_id=? AND r.revoked_at IS NULL AND p.revoked_at IS NULL
                """,
                (rs, n) -> new Stored(rs.getString(1), rs.getString(2)),
                resume,
                account
            )
            .stream()
            .findFirst();
    }
}
