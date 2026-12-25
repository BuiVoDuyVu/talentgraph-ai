package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import com.talentgraph.ai.resumes.messaging.OutboxWriter;
import com.talentgraph.ai.resumes.messaging.ResumeProcessingJobCreatedEvent;
import com.talentgraph.ai.shared.health.DatabaseReadinessIndicator;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.UUID;
import java.util.function.BiConsumer;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

@Tag("postgres-it")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
class PostgresSchemaAndFlywayIT {

    private static final String INSERT_ENVELOPE = """
        INSERT INTO budget_envelope(id, project_id, purpose, authorized_ceiling)
        VALUES (?, 1, ?, ?)
        """;
    private static final String INSERT_COST = """
        INSERT INTO cost_entry(id, project_id, operation_key, kind, state, reserved_max, actual_settled)
        VALUES (?, 1, ?, 'fixture', ?, ?, ?)
        """;
    private static final String V8_MIGRATION = "db/migration/V8__budget_cap_usd20.sql";

    static class TestDatabaseOnly implements ApplicationContextInitializer<ConfigurableApplicationContext> {

        public void initialize(ConfigurableApplicationContext context) {
            var env = context.getEnvironment();
            String localTest = "jdbc:postgresql://(?:localhost|127[.]0[.]0[.]1)(?::[0-9]+)?/talentgraph_test";
            for (String key : new String[] { "spring.datasource.url", "spring.flyway.url" }) {
                if (!env.getRequiredProperty(key).matches(localTest)) {
                    throw new IllegalStateException("Requires the dedicated local test database");
                }
            }
        }
    }

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource source;

    @Autowired
    Flyway flyway;

    @Autowired
    OutboxWriter outbox;

    @Autowired
    TransactionTemplate appTransaction;

    @Autowired
    DatabaseReadinessIndicator indicator;

    @Autowired
    TestRestTemplate http;

    @Test
    void validatesVersionsTablesSeedsAndForeignKeys() {
        assertThat(jdbc.queryForObject("SELECT current_database()", String.class)).isEqualTo(
            "talentgraph_test"
        );
        assertThat(jdbc.queryForObject("SHOW server_version_num", Integer.class)).isGreaterThanOrEqualTo(
            160000
        );
        flyway.validate();
        assertThat(flyway.info().applied())
            .extracting(m -> m.getVersion().toString())
            .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10");
        assertThat(
            jdbc.queryForList(
                """
                SELECT tablename FROM pg_tables WHERE schemaname = 'public'
                AND tablename <> 'flyway_schema_history'
                """,
                String.class
            )
        ).containsExactlyInAnyOrder(
            "account",
            "session",
            "profile",
            "profile_fact",
            "cleanup",
            "company",
            "membership",
            "job",
            "saved_job",
            "application",
            "stage_event",
            "shortlist",
            "resume",
            "processing_job",
            "outbox_event",
            "cv_screening_result",
            "extraction",
            "search_document",
            "embedding",
            "project_budget",
            "budget_envelope",
            "cost_entry",
            "revocation_cursor",
            "audit_event"
        );
        assertThat(
            jdbc.queryForObject(
                """
                SELECT cap_usd = 20.000000 AND NOT reconciled AND NOT execution_gate_enabled
                FROM project_budget WHERE id = 1
                """,
                Boolean.class
            )
        ).isTrue();
        assertThat(
            jdbc.queryForObject("SELECT last_sequence FROM revocation_cursor WHERE id = 1", Long.class)
        ).isZero();

        var keys = jdbc.queryForList(
            """
            SELECT c.conrelid::regclass::text || '.' || string_agg(a.attname, ',' ORDER BY k.pos)
                || '=' || c.confrelid::regclass::text || '.' || string_agg(b.attname, ',' ORDER BY k.pos)
            FROM pg_constraint c
            CROSS JOIN LATERAL unnest(c.conkey, c.confkey) WITH ORDINALITY k(src, dst, pos)
            JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = k.src
            JOIN pg_attribute b ON b.attrelid = c.confrelid AND b.attnum = k.dst
            WHERE c.contype = 'f' AND c.connamespace = 'public'::regnamespace
            GROUP BY c.oid, c.conrelid, c.confrelid
            """,
            String.class
        );
        assertThat(keys).containsExactlyInAnyOrder(
            """
            session.account_id=account.id
            profile.account_id=account.id
            profile_fact.profile_id=profile.id
            profile_fact.extraction_id=extraction.processing_job_id
            cleanup.owner_account_id=account.id
            cleanup.profile_id=profile.id
            cleanup.resume_id=resume.id
            cleanup.profile_id,resume_id=resume.profile_id,id
            membership.company_id=company.id
            membership.account_id=account.id
            job.company_id=company.id
            saved_job.profile_id=profile.id
            saved_job.job_id=job.id
            application.profile_id=profile.id
            application.job_id=job.id
            stage_event.application_id=application.id
            shortlist.company_id=company.id
            shortlist.profile_id=profile.id
            resume.profile_id=profile.id
            processing_job.resume_id=resume.id
            outbox_event.processing_job_id=processing_job.id
            cv_screening_result.resume_id,processing_job_id=processing_job.resume_id,id
            cv_screening_result.profile_id,resume_id=resume.profile_id,id
            cv_screening_result.profile_id,duplicate_of_resume_id=resume.profile_id,id
            cv_screening_result.reviewed_by_account_id=account.id
            extraction.processing_job_id=processing_job.id
            search_document.profile_id=profile.id
            search_document.job_id=job.id
            embedding.document_id=search_document.id
            budget_envelope.project_id=project_budget.id
            cost_entry.project_id=project_budget.id
            cost_entry.project_id,envelope_id=budget_envelope.project_id,id
            """.strip()
                .split("\n")
        );
    }

    private void assertOutboxIndexes() {
        var indexes = jdbc.queryForList(
            """
            SELECT indexdef FROM pg_indexes WHERE schemaname='public' AND tablename='outbox_event'
            """,
            String.class
        );
        assertThat(indexes)
            .anyMatch(
                i ->
                    i.contains("outbox_event_due") &&
                    i.contains("(next_attempt_at, id)") &&
                    i.contains("WHERE") &&
                    i.contains("'PENDING'")
            )
            .anyMatch(
                i ->
                    i.contains("outbox_event_expiry") &&
                    i.contains("(lease_until, id)") &&
                    i.contains("WHERE") &&
                    i.contains("'PUBLISHING'")
            )
            .anyMatch(i -> i.contains("outbox_event_job") && i.contains("(processing_job_id)"))
            .anyMatch(i -> i.contains("UNIQUE INDEX") && i.contains("(processing_job_id, event_type)"));
    }

    @Test
    void verifiesV10ExtensionsAndOptimizationIndexes() {
        assertThat(
            jdbc.queryForList(
                "SELECT extname FROM pg_extension WHERE extname IN ('vector', 'pg_trgm') ORDER BY extname",
                String.class
            )
        ).containsExactly("pg_trgm", "vector");
        var indexes = jdbc.queryForList(
            """
            SELECT indexname || ' => ' || indexdef
            FROM pg_indexes
            WHERE schemaname = 'public'
              AND tablename IN ('embedding', 'audit_event', 'search_document')
            """,
            String.class
        );
        assertThat(indexes)
            .anyMatch(
                i ->
                    i.startsWith("embedding_vec_hnsw_1536 => ") &&
                    i.contains("USING hnsw") &&
                    i.contains("vector_cosine_ops") &&
                    i.contains("dimensions = 1536")
            )
            .anyMatch(
                i ->
                    i.startsWith("embedding_model_dim_hash => ") &&
                    i.contains("(model_version, dimensions, content_hash)") &&
                    i.contains("INCLUDE (document_id)")
            )
            .anyMatch(
                i ->
                    i.startsWith("audit_event_redacted_action_id => ") &&
                    i.contains("(action_type, id)") &&
                    i.contains("reason_code IS NOT NULL")
            )
            .anyMatch(
                i ->
                    i.startsWith("audit_event_redacted_target_id => ") &&
                    i.contains("(target_ref, id)") &&
                    i.contains("reason_code IS NOT NULL")
            )
            .anyMatch(
                i ->
                    i.startsWith("audit_event_redacted_occurred_id => ") &&
                    i.contains("(occurred_at, id)") &&
                    i.contains("reason_code IS NOT NULL")
            )
            .anyMatch(
                i ->
                    i.startsWith("search_document_canonical_skills_gin => ") &&
                    i.contains("USING gin (canonical_skill_ids)")
            )
            .anyMatch(
                i ->
                    i.startsWith("search_document_location_trgm => ") &&
                    i.contains("USING gin") &&
                    i.contains("gin_trgm_ops") &&
                    i.contains("lower(location)") &&
                    i.contains("location IS NOT NULL")
            );
    }

    @Test
    void verifiesOutboxIndexesAndRuntimeGrants() {
        assertOutboxIndexes();
        assertThat(
            jdbc.queryForList(
                """
                SELECT privilege_type FROM information_schema.role_table_grants
                WHERE grantee='talentgraph_app' AND table_schema='public' AND table_name='outbox_event'
                """,
                String.class
            )
        ).containsExactlyInAnyOrder("SELECT", "INSERT", "UPDATE", "DELETE");
        assertThat(
            jdbc.queryForObject(
                """
                SELECT current_user = 'talentgraph_app' AND NOT has_table_privilege('outbox_event','TRUNCATE')
                    AND NOT has_schema_privilege('public','CREATE')
                """,
                Boolean.class
            )
        ).isTrue();
    }

    private UUID pendingJob() {
        var owner = UUID.randomUUID();
        var id = UUID.randomUUID();
        jdbc.update(
            "INSERT INTO account(id,login,password_digest,role) VALUES (?,?,'fixture','CANDIDATE')",
            owner,
            owner.toString()
        );
        jdbc.update("INSERT INTO profile(id,account_id,headline) VALUES (?,?,'fixture')", owner, owner);
        jdbc.update(
            """
            INSERT INTO resume(id,profile_id,request_key,object_key,content_digest,media_type,byte_size)
            VALUES (?,?,?,?,repeat('b',64),'application/pdf',1)
            """,
            owner,
            owner,
            UUID.randomUUID(),
            owner.toString()
        );
        jdbc.update(
            "INSERT INTO processing_job(id,resume_id,processing_version,state) VALUES (?,?,1,'PENDING')",
            id,
            owner
        );
        return id;
    }

    private int eventCount(UUID job) {
        return jdbc.queryForObject(
            "SELECT count(*) FROM outbox_event WHERE processing_job_id = ?",
            Integer.class,
            job
        );
    }

    @Test
    void outboxUsesTheJobTransactionAndRollsBack() {
        UUID job = appTransaction.execute(tx -> {
            UUID id = pendingJob();
            outbox.enqueue(ResumeProcessingJobCreatedEvent.upload(id));
            assertThat(eventCount(id)).isOne();
            tx.setRollbackOnly();
            return id;
        });
        assertThat(eventCount(job)).isZero();
        assertThat(
            jdbc.queryForObject("SELECT count(*) FROM processing_job WHERE id = ?", Integer.class, job)
        ).isZero();
    }

    private void insertOutbox(UUID job) {
        jdbc.update(
            """
            INSERT INTO outbox_event(id,processing_job_id,processing_version,event_type,schema_version,
                correlation_id,payload_json,state)
            VALUES (?,?,1,'RESUME_PROCESSING_REQUESTED','resume-job-v1',?,
                jsonb_build_object('schemaVersion','resume-job-v1','messageId',?::uuid,'jobId',?::uuid,
                    'processingVersion',1,'correlationId',?::uuid,'enqueuedAt','2026-12-23T00:00:00Z'),'PENDING')
            """,
            job,
            job,
            job,
            job,
            job,
            job
        );
    }

    @Test
    void outboxRejectsInvalidRowsAndCascades() {
        transaction().executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            UUID job = pendingJob();
            insertOutbox(job);
            UUID duplicateId = UUID.randomUUID();
            denied(
                tx,
                "23505",
                """
                INSERT INTO outbox_event(id,processing_job_id,processing_version,event_type,schema_version,
                    correlation_id,payload_json,state)
                SELECT ?::uuid, processing_job_id,processing_version,event_type,schema_version,correlation_id,
                    jsonb_set(payload_json,'{messageId}',to_jsonb(?::uuid)),state
                FROM outbox_event WHERE processing_job_id = ?
                """,
                duplicateId,
                duplicateId,
                job
            );
            denyInvalidOutboxUpdates(tx, job);
            jdbc.update("DELETE FROM processing_job WHERE id=?", job);
            assertThat(eventCount(job)).isZero();
        });
    }

    private void denyInvalidOutboxUpdates(TransactionStatus tx, UUID job) {
        for (String update : new String[] {
            "state='PUBLISHING',generation=1",
            "state='PUBLISHING',lease_until=clock_timestamp()",
            "state='PUBLISHED'",
            "lease_until=clock_timestamp()",
            "last_error_code='INVALID'",
            "state='INVALID'",
            "attempts=-1",
            "generation=-1",
            "event_type='INVALID'",
            "payload_json=jsonb_build_object('overflow',repeat('x',4097))",
            "payload_json=payload_json || jsonb_build_object('rawText','fixture')",
            "payload_json='[]'::jsonb",
            "processing_version=0",
        }) {
            denied(tx, "23514", "UPDATE outbox_event SET " + update + " WHERE processing_job_id=?", job);
        }
    }

    private void denied(TransactionStatus tx, String state, String sql, Object... args) {
        Object savepoint = tx.createSavepoint();
        DataAccessException failure = assertThrows(DataAccessException.class, () -> jdbc.update(sql, args));
        assertThat(failure.getMostSpecificCause()).isInstanceOf(SQLException.class);
        assertThat(((SQLException) failure.getMostSpecificCause()).getSQLState()).isEqualTo(state);
        tx.rollbackToSavepoint(savepoint);
        tx.releaseSavepoint(savepoint);
    }

    private TransactionTemplate transaction() {
        return new TransactionTemplate(new DataSourceTransactionManager(source));
    }

    @Test
    void enforcesTheV8BudgetCheckConstraints() {
        transaction().executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            jdbc.update(INSERT_ENVELOPE, UUID.randomUUID(), "cap-boundary", new BigDecimal("20.000000"));
            denied(tx, "23514", "UPDATE project_budget SET cap_usd=20.000001 WHERE id=1");
            denied(tx, "23514", "UPDATE project_budget SET cap_usd=0 WHERE id=1");
            denied(tx, "23514", "UPDATE project_budget SET cap_usd=-0.000001 WHERE id=1");
            denied(tx, "23514", "INSERT INTO project_budget(id, cap_usd) VALUES (2, 20.000000)");
            denied(
                tx,
                "23514",
                INSERT_ENVELOPE,
                UUID.randomUUID(),
                "overflow-envelope",
                new BigDecimal("20.000001")
            );
            denied(
                tx,
                "23514",
                INSERT_ENVELOPE,
                UUID.randomUUID(),
                "negative-envelope",
                new BigDecimal("-0.000001")
            );
        });
    }

    @ParameterizedTest
    @CsvSource(value = { "20.000001, NULL", "10.000000, 10.000001" }, nullValues = "NULL")
    void rejectsOverallocatedV7Budgets(BigDecimal primaryCeiling, BigDecimal secondaryCeiling)
        throws IOException {
        String migration = migrationSql();
        withV7Budget((owner, tx) -> {
            owner.update(INSERT_ENVELOPE, UUID.randomUUID(), "upgrade-preflight-a", primaryCeiling);
            if (secondaryCeiling != null) {
                owner.update(INSERT_ENVELOPE, UUID.randomUUID(), "upgrade-preflight-b", secondaryCeiling);
            }
            assertPreflightRefusal(
                owner,
                tx,
                migration,
                "Budget envelope allocation exceeds the USD 20.000000 cap"
            );
            assertBudgetCap(owner, "100.000000");
        });
    }

    @Test
    void refusesV8WhenTheBudgetSingletonIsMissing() throws IOException {
        String migration = migrationSql();
        withV7Budget((owner, tx) -> {
            assertThat(owner.update("DELETE FROM project_budget WHERE id = 1")).isEqualTo(1);
            assertPreflightRefusal(owner, tx, migration, "Project budget singleton is missing");
        });
    }

    @Test
    void refusesV8WhenCostExposureExceedsTheCap() throws IOException {
        String migration = migrationSql();
        withV7Budget((owner, tx) -> {
            insertCost(owner, "HELD", "10.000000", null);
            insertCost(owner, "SETTLED", "10.000001", null);
            assertPreflightRefusal(
                owner,
                tx,
                migration,
                "Project cost exposure exceeds the USD 20.000000 cap"
            );
            assertBudgetCap(owner, "100.000000");
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void ignoresReleasedCostsAndPreservesCompositeChecks(boolean atCap) throws IOException {
        String migration = migrationSql();
        withV7Budget((owner, tx) -> {
            if (atCap) {
                insertCost(owner, "SETTLED", "30.000000", new BigDecimal("18.000000"));
                insertCost(owner, "UNCERTAIN", "2.000000", null);
            }
            insertCost(owner, "RELEASED", "90.000000", null);
            owner.execute(
                """
                ALTER TABLE project_budget ADD CONSTRAINT project_budget_fixture_check CHECK (cap_usd >= id);
                ALTER TABLE budget_envelope ADD CONSTRAINT budget_envelope_fixture_check
                    CHECK (authorized_ceiling >= project_id - 1)
                """
            );
            owner.execute(migration);
            assertBudgetCap(owner, "20.000000");
            assertThat(
                owner.queryForList(
                    """
                    SELECT conname FROM pg_constraint WHERE conname IN
                        ('project_budget_fixture_check', 'budget_envelope_fixture_check')
                    """,
                    String.class
                )
            ).containsExactlyInAnyOrder("project_budget_fixture_check", "budget_envelope_fixture_check");
        });
    }

    private static String migrationSql() throws IOException {
        return new ClassPathResource(V8_MIGRATION).getContentAsString(StandardCharsets.UTF_8);
    }

    private static void insertCost(JdbcTemplate owner, String state, String reserved, BigDecimal settled) {
        owner.update(
            INSERT_COST,
            UUID.randomUUID(),
            "upgrade-preflight-" + state,
            state,
            new BigDecimal(reserved),
            settled
        );
    }

    private static void assertBudgetCap(JdbcTemplate owner, String cap) {
        assertThat(
            owner.queryForObject("SELECT cap_usd FROM project_budget WHERE id = 1", BigDecimal.class)
        ).isEqualByComparingTo(cap);
    }

    private static void assertPreflightRefusal(
        JdbcTemplate owner,
        TransactionStatus tx,
        String migration,
        String expectedMessage
    ) {
        Object savepoint = tx.createSavepoint();
        var failure = assertThrows(DataAccessException.class, () -> owner.execute(migration));
        assertThat(failure.getMostSpecificCause()).isInstanceOfSatisfying(SQLException.class, error -> {
            assertThat(error.getSQLState()).isEqualTo("P0001");
            assertThat(error.getMessage()).contains(expectedMessage);
        });
        tx.rollbackToSavepoint(savepoint);
        tx.releaseSavepoint(savepoint);
    }

    private void withV7Budget(BiConsumer<JdbcTemplate, TransactionStatus> test) {
        DataSource migrator = flyway.getConfiguration().getDataSource();
        var owner = new JdbcTemplate(migrator);
        new TransactionTemplate(new DataSourceTransactionManager(migrator)).executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            restoreV7BudgetChecks(owner);
            test.accept(owner, tx);
        });
    }

    private static void restoreV7BudgetChecks(JdbcTemplate owner) {
        owner.execute(
            """
            ALTER TABLE project_budget DROP CONSTRAINT project_budget_cap_usd_v21_check,
                ADD CONSTRAINT project_budget_cap_usd_v2_check CHECK (cap_usd > 0 AND cap_usd <= 100.000000)
            """
        );
        owner.execute(
            """
            ALTER TABLE budget_envelope DROP CONSTRAINT budget_envelope_ceiling_v21_check,
                ADD CONSTRAINT budget_envelope_ceiling_v2_check CHECK (authorized_ceiling BETWEEN 0 AND 100.000000)
            """
        );
        owner.update("UPDATE project_budget SET cap_usd = 100.000000 WHERE id = 1");
    }

    @Test
    void runtimeCanAppendAuditAndReadOnlyTheRedactedProjection() {
        transaction().executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            assertThat(jdbc.queryForObject("SELECT current_user", String.class)).isEqualTo("talentgraph_app");
            UUID id = UUID.randomUUID();
            jdbc.update(
                "INSERT INTO audit_event(id, action_type, correlation_id) VALUES (?, 'fixture', ?)",
                id,
                id
            );
            assertThat(
                jdbc.queryForObject(
                    "SELECT action_type FROM audit_event_redacted WHERE id=?",
                    String.class,
                    id
                )
            ).isEqualTo("fixture");
            assertThat(
                jdbc.queryForList(
                    """
                    SELECT column_name FROM information_schema.columns
                    WHERE table_schema='public' AND table_name='audit_event_redacted'
                    """,
                    String.class
                )
            ).containsExactlyInAnyOrder(
                "id",
                "action_type",
                "reason_code",
                "occurred_at",
                "correlation_id",
                "actor_ref",
                "target_type",
                "target_ref"
            );
            var failure = assertThrows(DataAccessException.class, () ->
                jdbc.queryForList("SELECT id FROM audit_event")
            );
            assertThat(((SQLException) failure.getMostSpecificCause()).getSQLState()).isEqualTo("42501");
        });
        transaction().executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            denied(tx, "42501", "UPDATE audit_event SET action_type='fixture' WHERE false");
            denied(tx, "42501", "DELETE FROM audit_event WHERE false");
        });
    }

    @Test
    void enforcesPrivacyBudgetAndSearchContracts() {
        transaction().executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            UUID account = UUID.randomUUID(),
                profile = UUID.randomUUID(),
                company = UUID.randomUUID();
            UUID job = UUID.randomUUID(),
                application = UUID.randomUUID(),
                doc = UUID.randomUUID();
            jdbc.update(
                "INSERT INTO account(id,login,password_digest,role) VALUES (?,?, 'fixture','CANDIDATE')",
                account,
                account.toString()
            );
            assertThat(
                jdbc.update(
                    """
                    INSERT INTO profile(id,account_id,headline,location,experience_band)
                    VALUES (?,?,'fixture',NULL,NULL)
                    """,
                    profile,
                    account
                )
            ).isEqualTo(1);
            denied(tx, "23514", "UPDATE profile SET discovery_opt_in=true WHERE id=?", profile);
            String fact = """
                INSERT INTO profile_fact(id,profile_id,fact_type,assertion_status,value,provenance_kind,evidence_path)
                VALUES (?,?,'PROJECT','SUPPORTED','fixture',?,?)
                """;
            denied(tx, "23514", fact, UUID.randomUUID(), profile, "OWNER_AUTHORED", "source");
            denied(tx, "23514", fact, UUID.randomUUID(), profile, "EXTRACTION_ACCEPTED", null);
            jdbc.update(fact, UUID.randomUUID(), profile, "OWNER_AUTHORED", null);
            UUID resume = UUID.randomUUID(),
                extraction = UUID.randomUUID(),
                extractedFact = UUID.randomUUID();
            jdbc.update(
                """
                INSERT INTO resume(id,profile_id,request_key,object_key,content_digest,media_type,byte_size)
                VALUES (?,?,?,?,repeat('a',64),'application/pdf',1)
                """,
                resume,
                profile,
                UUID.randomUUID(),
                resume.toString()
            );
            jdbc.update(
                """
                INSERT INTO processing_job(id,resume_id,processing_version,state) VALUES (?,?,1,'COMPLETED')
                """,
                extraction,
                resume
            );
            jdbc.update(
                """
                INSERT INTO extraction(processing_job_id,schema_version,prompt_version,model_version,taxonomy_version,payload_json)
                VALUES (?,'fixture','fixture','fixture','fixture','{}')
                """,
                extraction
            );
            jdbc.update(
                """
                INSERT INTO profile_fact(id,profile_id,extraction_id,fact_type,assertion_status,value,provenance_kind,evidence_path)
                VALUES (?,?,?,'PROJECT','SUPPORTED','fixture','EXTRACTION_ACCEPTED','source')
                """,
                extractedFact,
                profile,
                extraction
            );
            denied(
                tx,
                "23514",
                "UPDATE profile_fact SET assertion_status='CONFIRMED_MISSING' WHERE id=?",
                extractedFact
            );
            // V7 Stage 1 CV Screening invariants: stage2_eligible requires VALID, no self-duplicate, no cross-owner duplicate.
            denied(
                tx,
                "23514",
                """
                INSERT INTO cv_screening_result(processing_job_id, profile_id, resume_id,
                                                screening_status, stage2_eligible)
                VALUES (?, ?, ?, 'SUSPECTED_SPAM', TRUE)
                """,
                extraction,
                profile,
                resume
            );
            denied(
                tx,
                "23514",
                """
                INSERT INTO cv_screening_result(processing_job_id, profile_id, resume_id,
                                                screening_status, duplicate_of_resume_id)
                VALUES (?, ?, ?, 'DUPLICATE', ?)
                """,
                extraction,
                profile,
                resume,
                resume
            );
            UUID otherAccount = UUID.randomUUID(),
                otherProfile = UUID.randomUUID(),
                otherResume = UUID.randomUUID();
            jdbc.update(
                "INSERT INTO account(id,login,password_digest,role) VALUES (?,?, 'fixture','CANDIDATE')",
                otherAccount,
                otherAccount.toString()
            );
            jdbc.update(
                "INSERT INTO profile(id,account_id,headline) VALUES (?,?,'other')",
                otherProfile,
                otherAccount
            );
            jdbc.update(
                """
                INSERT INTO resume(id,profile_id,request_key,object_key,content_digest,media_type,byte_size)
                VALUES (?,?,?,?,repeat('b',64),'application/pdf',1)
                """,
                otherResume,
                otherProfile,
                UUID.randomUUID(),
                otherResume.toString()
            );
            denied(
                tx,
                "23503",
                """
                INSERT INTO cv_screening_result(processing_job_id, profile_id, resume_id,
                                                screening_status, duplicate_of_resume_id)
                VALUES (?, ?, ?, 'DUPLICATE', ?)
                """,
                extraction,
                profile,
                resume,
                otherResume
            );
            denied(
                tx,
                "23514",
                """
                INSERT INTO cv_screening_result(processing_job_id, profile_id, resume_id,
                                                screening_status, review_decision)
                VALUES (?, ?, ?, 'NEEDS_REVIEW', 'APPROVE_FOR_STAGE2')
                """,
                extraction,
                profile,
                resume
            );
            jdbc.update(
                """
                INSERT INTO cv_screening_result(processing_job_id, profile_id, resume_id,
                                                screening_status, reason_codes, evidence_summary,
                                                quality_score, confidence_level, stage2_eligible,
                                                normalized_text_sha256, simhash64)
                VALUES (?, ?, ?, 'VALID', ARRAY['LEGITIMATE_RESUME_VERIFIED'],
                        'Readable synthetic resume.', 92, 'HIGH', TRUE, repeat('c',64), 42)
                """,
                extraction,
                profile,
                resume
            );

            jdbc.update("INSERT INTO company(id,name,description) VALUES (?,'fixture','fixture')", company);
            jdbc.update(
                """
                INSERT INTO job(id,company_id,title,description,requirements_text,location,employment_type,
                                experience_band,state)
                VALUES (?,?,'fixture','fixture','fixture','fixture','INTERN','ENTRY','DRAFT')
                """,
                job,
                company
            );
            jdbc.update(
                """
                INSERT INTO application(id,profile_id,job_id,stage,submission_intent_digest)
                VALUES (?,?,?,'SUBMITTED','fixture')
                """,
                application,
                profile,
                job
            );
            denied(
                tx,
                "23514",
                "UPDATE application SET submission_intent_digest=NULL WHERE id=?",
                application
            );
            jdbc.update(
                """
                UPDATE application SET profile_id=NULL, submission_intent_digest=NULL, subject_revoked=true
                WHERE id=?
                """,
                application
            );
            assertThat(
                jdbc.queryForObject(
                    """
                    SELECT profile_id IS NULL AND submission_intent_digest IS NULL AND stage='SUBMITTED'
                    FROM application WHERE id=?
                    """,
                    Boolean.class,
                    application
                )
            ).isTrue();

            jdbc.update(
                """
                INSERT INTO search_document(id,job_id,authorized_text,content_hash,fts_vector,projection_version)
                VALUES (?,?,'postgres fixture','a',to_tsvector('simple','postgres fixture'),'v1')
                """,
                doc,
                job
            );
            String search = """
                SELECT id FROM search_document WHERE job_id IS NOT NULL
                AND fts_vector @@ plainto_tsquery('simple','postgres')
                """;
            assertThat(jdbc.queryForList(search, UUID.class)).contains(doc);
            var gin = jdbc.queryForList(
                """
                SELECT pg_get_expr(i.indpred, i.indrelid) FROM pg_index i
                JOIN pg_class idx ON idx.oid=i.indexrelid JOIN pg_am am ON am.oid=idx.relam
                JOIN pg_attribute a ON a.attrelid=i.indrelid AND a.attnum=i.indkey[0]
                WHERE i.indrelid='search_document'::regclass AND am.amname='gin'
                AND i.indisvalid AND a.attname='fts_vector'
                """,
                String.class
            );
            assertThat(gin).containsExactlyInAnyOrder("(job_id IS NOT NULL)", "(profile_id IS NOT NULL)");
            String embed = """
                INSERT INTO embedding(document_id,model_version,content_hash,vec,dimensions)
                VALUES (?,'fixture','a','[1,0]',?)
                """;
            denied(tx, "23514", embed, doc, 3);
            jdbc.update(embed, doc, 2);
            assertThat(
                jdbc.queryForObject(
                    """
                    SELECT vec <=> '[0,1]'::vector FROM embedding WHERE document_id=?
                    """,
                    Double.class,
                    doc
                )
            ).isEqualTo(1.0);
        });
    }

    @Test
    void liveReadinessUsesDatabaseIndicator() {
        assertThat(indicator.isReady()).isTrue();
        var response = http.getForEntity("/api/v1/ready", JsonNode.class);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody().path("status").asText()).isEqualTo("READY");
    }
}
