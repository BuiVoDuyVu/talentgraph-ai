package com.talentgraph.ai.resumes.messaging;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

class OutboxRepository {

    record Claim(
        UUID id,
        UUID jobId,
        int version,
        UUID correlationId,
        String payload,
        int attempts,
        long generation
    ) {}

    private final JdbcTemplate db;
    private final OutboxProperties props;

    OutboxRepository(JdbcTemplate db, OutboxProperties props) {
        this.db = db;
        this.props = props;
    }

    void insert(ResumeProcessingMessage event, String json) {
        int rows = db.update(
            """
            INSERT INTO outbox_event(id, processing_job_id, processing_version, event_type,
                                     schema_version, correlation_id, payload_json, state)
            VALUES (?, ?, ?, 'RESUME_PROCESSING_REQUESTED', ?, ?, CAST(? AS jsonb), 'PENDING')
            """,
            event.messageId(),
            event.jobId(),
            event.processingVersion(),
            event.schemaVersion(),
            event.correlationId(),
            json
        );
        if (rows != 1) throw new IllegalStateException("Outbox insert failed");
    }

    void reclaimExpired() {
        db.update(
            """
            WITH expired AS (
                SELECT id, attempts FROM outbox_event
                WHERE state = 'PUBLISHING' AND lease_until <= clock_timestamp()
                ORDER BY id ASC LIMIT ? FOR UPDATE SKIP LOCKED
            )
            UPDATE outbox_event oe SET
                state = CASE WHEN e.attempts >= ? THEN 'FAILED' ELSE 'PENDING' END,
                generation = oe.generation + 1,
                lease_until = NULL,
                next_attempt_at = clock_timestamp() + (
                    CASE WHEN e.attempts >= ? THEN 0::bigint
                         ELSE LEAST(
                             CAST(? AS bigint),
                             CAST(? AS bigint) * (1::bigint << LEAST(GREATEST(e.attempts - 1, 0), ?))
                         )
                    END
                ) * interval '1 millisecond',
                last_error_code = CASE WHEN e.attempts >= ? THEN 'ATTEMPTS_EXHAUSTED' ELSE 'BROKER_UNCONFIRMED' END,
                updated_at = clock_timestamp()
            FROM expired e
            WHERE oe.id = e.id AND oe.state = 'PUBLISHING' AND oe.lease_until <= clock_timestamp()
            """,
            props.batchSize(),
            props.maxAttempts(),
            props.maxAttempts(),
            (long) props.maxBackoffMs(),
            (long) props.baseBackoffMs(),
            props.maxAttempts() - 1,
            props.maxAttempts()
        );
    }

    void failExhaustedPending() {
        // A lower retry limit after restart can make a pending row permanently unclaimable.
        db.update(
            """
            WITH exhausted AS (
                SELECT id FROM outbox_event
                WHERE state = 'PENDING' AND attempts >= ?
                ORDER BY id ASC LIMIT ? FOR UPDATE SKIP LOCKED
            )
            UPDATE outbox_event SET state = 'FAILED', last_error_code = 'ATTEMPTS_EXHAUSTED',
                generation = generation + 1, updated_at = clock_timestamp()
            WHERE id IN (SELECT id FROM exhausted)
            """,
            props.maxAttempts(),
            props.batchSize()
        );
    }

    void cancelObsolete() {
        db.update(
            """
            WITH obsolete AS (
                SELECT oe.id FROM outbox_event oe
                JOIN processing_job pj ON pj.id = oe.processing_job_id
                JOIN resume r ON r.id = pj.resume_id JOIN profile p ON p.id = r.profile_id
                WHERE oe.state = 'PENDING' AND (pj.state IN ('COMPLETED', 'FAILED', 'CANCELLED')
                    OR pj.processing_version <> oe.processing_version
                    OR r.revoked_at IS NOT NULL OR p.revoked_at IS NOT NULL)
                ORDER BY oe.id ASC LIMIT ? FOR UPDATE OF oe SKIP LOCKED
            )
            UPDATE outbox_event SET state = 'CANCELLED', last_error_code = 'JOB_NOT_PENDING',
                updated_at = clock_timestamp() WHERE id IN (SELECT id FROM obsolete)
            """,
            props.batchSize()
        );
    }

    private static final String CLAIM = """
        WITH candidate AS (
            SELECT oe.id FROM outbox_event oe
            JOIN processing_job pj ON pj.id = oe.processing_job_id AND pj.processing_version = oe.processing_version
            JOIN resume r ON r.id = pj.resume_id JOIN profile p ON p.id = r.profile_id
            WHERE oe.state = 'PENDING' AND oe.attempts < ? AND oe.next_attempt_at <= clock_timestamp()
              AND pj.state = 'PENDING' AND r.revoked_at IS NULL AND p.revoked_at IS NULL
              AND (CAST(? AS uuid) IS NULL OR oe.id = ?)
            ORDER BY oe.next_attempt_at, oe.id LIMIT 1 FOR UPDATE OF oe SKIP LOCKED
        )
        UPDATE outbox_event SET state = 'PUBLISHING', generation = generation + 1, attempts = attempts + 1,
            lease_until = clock_timestamp() + make_interval(secs => ?), updated_at = clock_timestamp()
        WHERE id IN (SELECT id FROM candidate)
        RETURNING id, processing_job_id, processing_version, correlation_id, payload_json::text, attempts, generation
        """;

    Claim claimNextDueEvent() {
        return claim(null);
    }

    Claim claimEventById(UUID outboxId) {
        return claim(java.util.Objects.requireNonNull(outboxId));
    }

    private Claim claim(UUID id) {
        return db
            .query(
                CLAIM,
                (rs, i) ->
                    new Claim(
                        rs.getObject("id", UUID.class),
                        rs.getObject("processing_job_id", UUID.class),
                        rs.getInt("processing_version"),
                        rs.getObject("correlation_id", UUID.class),
                        rs.getString("payload_json"),
                        rs.getInt("attempts"),
                        rs.getLong("generation")
                    ),
                props.maxAttempts(),
                id,
                id,
                props.leaseSeconds()
            )
            .stream()
            .findFirst()
            .orElse(null);
    }

    boolean finish(Claim row, String state, String code, long delay) {
        return (
            db.update(
                """
                UPDATE outbox_event SET state = ?, lease_until = NULL, last_error_code = ?,
                    published_at = CASE WHEN ? = 'PUBLISHED' THEN clock_timestamp() END,
                    next_attempt_at = clock_timestamp() + ? * interval '1 millisecond',
                    updated_at = clock_timestamp()
                WHERE id = ? AND state = 'PUBLISHING' AND generation = ? AND lease_until > clock_timestamp()
                """,
                state,
                code,
                state,
                delay,
                row.id(),
                row.generation()
            ) ==
            1
        );
    }
}
