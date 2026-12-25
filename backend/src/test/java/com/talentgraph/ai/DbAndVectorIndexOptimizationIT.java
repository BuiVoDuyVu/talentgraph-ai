package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentgraph.ai.discovery.SemanticSearchPlanProbe;
import com.talentgraph.ai.discovery.SemanticSearchPlanProbe.JobHit;
import com.talentgraph.ai.identity.ActorRole;
import com.talentgraph.ai.identity.ActorView;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.recruitment.ApplicationModels.JobScreeningSummary;
import com.talentgraph.ai.recruitment.PipelineScreeningPlanProbe;
import com.talentgraph.ai.recruitment.PipelineService;
import com.talentgraph.ai.shared.ports.ProfileScreeningSummaryPort;
import com.talentgraph.ai.shared.ports.ProfileScreeningSummaryPort.ApplicantScreeningBucket;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Tag("postgres-it")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
class DbAndVectorIndexOptimizationIT {

    private static final String MODEL = "mock:hash-1536:v1:1536";
    private static final String OTHER_MODEL = "mock:other-1536:v1:1536";
    private static final int DIMENSIONS = 1536;
    private static final String ZERO_TAIL_1534 = ",0".repeat(1534);
    private static final String QUERY_VEC = "[1,0" + ZERO_TAIL_1534 + "]";

    @DynamicPropertySource
    static void boundedPoolProps(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "4");
        registry.add("app.cleanup.scheduler-enabled", () -> "false");
        registry.add("app.storage.reaper-enabled", () -> "false");
        registry.add("app.processing.scheduler-enabled", () -> "false");
        registry.add("app.embedding.scheduler-enabled", () -> "false");
    }

    @Autowired
    JdbcTemplate db;

    @Autowired
    Flyway flyway;

    @Autowired
    PlatformTransactionManager txManager;

    @Autowired
    @Qualifier("jdbcSemanticSearchRepository")
    Object semanticRepo;

    @Autowired
    PipelineService pipelineService;

    @Autowired
    ProfileScreeningSummaryPort screeningSummaryPort;

    @Autowired
    AdminPopulationGuard adminGuard;

    private final List<UUID> ownedCompanies = new ArrayList<>();
    private final List<UUID> ownedAccounts = new ArrayList<>();
    private final List<UUID> ownedAuditCorrelations = new ArrayList<>();
    private JdbcTemplate migratorDb;

    @BeforeEach
    void setUp() {
        assertThat(db.queryForObject("SELECT current_database()", String.class)).isEqualTo(
            "talentgraph_test"
        );
        migratorDb = new JdbcTemplate(flyway.getConfiguration().getDataSource());
    }

    @AfterEach
    void cleanup() {
        for (UUID corrId : ownedAuditCorrelations) {
            migratorDb.update("DELETE FROM audit_event WHERE correlation_id = ?", corrId);
        }
        ownedAuditCorrelations.clear();
        for (UUID companyId : ownedCompanies) {
            db.update(
                """
                DELETE FROM stage_event WHERE application_id IN (
                    SELECT a.id FROM application a JOIN job j ON j.id = a.job_id WHERE j.company_id = ?)
                """,
                companyId
            );
            db.update(
                "DELETE FROM application WHERE job_id IN (SELECT id FROM job WHERE company_id = ?)",
                companyId
            );
            db.update(
                "DELETE FROM saved_job WHERE job_id IN (SELECT id FROM job WHERE company_id = ?)",
                companyId
            );
            db.update("DELETE FROM shortlist WHERE company_id = ?", companyId);
            db.update(
                "DELETE FROM search_document WHERE job_id IN (SELECT id FROM job WHERE company_id = ?)",
                companyId
            );
            db.update("DELETE FROM job WHERE company_id = ?", companyId);
            db.update("DELETE FROM membership WHERE company_id = ?", companyId);
            db.update("DELETE FROM company WHERE id = ?", companyId);
        }
        ownedCompanies.clear();
        for (UUID accountId : ownedAccounts) {
            db.update(
                """
                DELETE FROM outbox_event WHERE processing_job_id IN (
                    SELECT pj.id FROM processing_job pj
                    JOIN resume r ON r.id = pj.resume_id
                    JOIN profile p ON p.id = r.profile_id
                    WHERE p.account_id = ?)
                """,
                accountId
            );
            db.update(
                """
                DELETE FROM cv_screening_result WHERE profile_id IN (
                    SELECT id FROM profile WHERE account_id = ?)
                """,
                accountId
            );
            db.update(
                """
                DELETE FROM extraction WHERE processing_job_id IN (
                    SELECT pj.id FROM processing_job pj
                    JOIN resume r ON r.id = pj.resume_id
                    JOIN profile p ON p.id = r.profile_id
                    WHERE p.account_id = ?)
                """,
                accountId
            );
            db.update(
                """
                DELETE FROM processing_job WHERE resume_id IN (
                    SELECT r.id FROM resume r
                    JOIN profile p ON p.id = r.profile_id
                    WHERE p.account_id = ?)
                """,
                accountId
            );
            db.update(
                "DELETE FROM resume WHERE profile_id IN (SELECT id FROM profile WHERE account_id = ?)",
                accountId
            );
            db.update(
                "DELETE FROM search_document WHERE profile_id IN (SELECT id FROM profile WHERE account_id = ?)",
                accountId
            );
            db.update("DELETE FROM profile WHERE account_id = ?", accountId);
            db.update("DELETE FROM session WHERE account_id = ?", accountId);
            db.update("DELETE FROM account WHERE id = ?", accountId);
        }
        ownedAccounts.clear();
        migratorDb.execute("VACUUM ANALYZE public.embedding");
        migratorDb.execute("VACUUM ANALYZE public.search_document");
    }

    @Test
    void hnswIndexScanDrivesPoolAndKeysetPaginationAcrossTiedVectors() {
        UUID companyId = seedCompany("TG047 HNSW Corpus Co");
        int bulkCount = 1500;
        UUID rareSkill = UUID.fromString("47000000-0000-4000-8000-000000000099");

        // Bulk seed 1,500 published jobs + search_documents + 1536-dim embeddings with distinct angles in [0.15, 2.95] rad.
        // Cosine distance from [1, 0, ...] is 1 - cos(theta), cleanly separated from 0.0 (top) and 1.0 (tied cluster).
        db.update(
            """
            WITH gen AS (
                SELECT i,
                       gen_random_uuid() AS job_id,
                       gen_random_uuid() AS doc_id,
                       lpad(to_hex(i), 64, '0') AS chash,
                       CASE WHEN i <= 8 THEN ARRAY[?::uuid] ELSE ARRAY[gen_random_uuid()] END AS skills,
                       CASE WHEN i <= 8 THEN 'TG047 SaigonHub District ' || i ELSE 'Hanoi Zone ' || i END AS loc,
                       0.15 + ((i - 1) * 0.0018) AS theta
                FROM generate_series(1, ?) AS s(i)
            ),
            ins_job AS (
                INSERT INTO job(
                    id, company_id, title, description, requirements_text, requirements,
                    location, employment_type, experience_band, state,
                    published_at, content_revision, row_revision, cleared_content_revision
                )
                SELECT job_id, ?, 'Bulk Role ' || i, 'Synthetic desc', 'Java PostgreSQL', '[]'::jsonb,
                       loc, 'FULL_TIME', 'MID', 'PUBLISHED', CURRENT_TIMESTAMP, 1, 1, 1
                FROM gen
                RETURNING id
            ),
            ins_doc AS (
                INSERT INTO search_document(
                    id, job_id, authorized_text, source_revision, content_hash,
                    fts_vector, projection_version, canonical_skill_ids, experience_band, location, employment_type
                )
                SELECT doc_id, job_id,
                       'Bulk Role ' || i || ' ' || repeat('Java Spring Boot PostgreSQL pgvector microservices architecture ', 9),
                       1, chash,
                       to_tsvector('simple', 'bulk role ' || i), 'v2', skills, 'MID', loc, 'FULL_TIME'
                FROM gen
                RETURNING id
            )
            INSERT INTO embedding(document_id, model_version, content_hash, vec, dimensions)
            SELECT doc_id, ?, chash,
                   ('[' || round(cos(theta)::numeric, 6)::text || ',' || round(sin(theta)::numeric, 6)::text || ? || ']')::vector,
                   1536
            FROM gen
            """,
            rareSkill,
            bulkCount,
            companyId,
            MODEL,
            ZERO_TAIL_1534
        );

        // Seed 1 exact top match (distance = 0.000000) and 12 tied matches (distance = 1.000000) in shuffled insert order,
        // plus incompatible rows (other model, wrong dimensions=2, float32 underflow/overflow).
        UUID topJob = UUID.fromString("47000000-0000-4000-8000-000000000001");
        insertSingleJobWithEmbedding(companyId, topJob, MODEL, 1536, "[1,0" + ZERO_TAIL_1534 + "]");

        List<UUID> tiedIds = new ArrayList<>();
        for (int k = 1; k <= 12; k++) {
            tiedIds.add(new UUID(0x4700000000004000L, 0x8000000000001000L + k));
        }
        List<UUID> shuffledInsert = new ArrayList<>(tiedIds);
        Collections.reverse(shuffledInsert);
        for (int idx = 0; idx < shuffledInsert.size(); idx++) {
            String vec = (idx % 2 == 0) ? "[0,1" + ZERO_TAIL_1534 + "]" : "[0,-1" + ZERO_TAIL_1534 + "]";
            insertSingleJobWithEmbedding(companyId, shuffledInsert.get(idx), MODEL, 1536, vec);
        }
        // Incompatible rows must never leak into results and must not break HNSW.
        insertSingleJobWithEmbedding(
            companyId,
            UUID.randomUUID(),
            OTHER_MODEL,
            1536,
            "[1,0" + ZERO_TAIL_1534 + "]"
        );
        insertSingleJobWithEmbedding(companyId, UUID.randomUUID(), MODEL, 2, "[1,0]");
        insertSingleJobWithEmbedding(
            companyId,
            UUID.randomUUID(),
            MODEL,
            1536,
            "[1e-23,0" + ZERO_TAIL_1534 + "]"
        );
        insertSingleJobWithEmbedding(
            companyId,
            UUID.randomUUID(),
            MODEL,
            1536,
            "[1e20,0" + ZERO_TAIL_1534 + "]"
        );

        analyzeTables("embedding", "search_document", "job", "company");

        // 1. Verify EXPLAIN (ANALYZE, BUFFERS) on HNSW pool query, page 1 (after == null), and page 2 (after != null).
        var poolInput = SemanticSearchPlanProbe.jobPoolSql(MODEL, DIMENSIONS, QUERY_VEC, 20);
        String poolPlan = explainInReadOnlyTx(poolInput.sql(), poolInput.args(), true);
        assertThat(poolPlan)
            .contains("embedding_vec_hnsw_1536")
            .doesNotContain("Seq Scan on embedding")
            .doesNotContain("Materialize");

        var page1Input = SemanticSearchPlanProbe.jobPageSql(MODEL, DIMENSIONS, QUERY_VEC, 5, null, null);
        String page1Plan = explainInReadOnlyTx(page1Input.sql(), page1Input.args(), true);
        assertThat(page1Plan).contains("embedding_vec_hnsw_1536").doesNotContain("Seq Scan on embedding");

        // Run real page 1 and then EXPLAIN page 2 (after != null) using page 1's actual last key.
        List<JobHit> page1Hits = inReadOnlyTx(() ->
            SemanticSearchPlanProbe.fetchJobPage(semanticRepo, MODEL, DIMENSIONS, QUERY_VEC, 5, null, null)
        );
        assertThat(page1Hits).hasSize(6);
        assertThat(page1Hits.getFirst().id()).isEqualTo(topJob);
        assertThat(page1Hits.getFirst().distance()).isEqualByComparingTo("0.000000");

        JobHit cursorAfterPage1 = page1Hits.get(4);
        var page2Input = SemanticSearchPlanProbe.jobPageSql(
            MODEL,
            DIMENSIONS,
            QUERY_VEC,
            5,
            cursorAfterPage1.id(),
            cursorAfterPage1.distance()
        );
        assertThat(page2Input.usesHnsw()).isFalse();
        String page2Plan = explainInReadOnlyTx(page2Input.sql(), page2Input.args(), false);
        assertThat(page2Plan).doesNotContain("Materialize");

        // 2. Verify deterministic pagination across all 12 tied vectors (distance = 1.000000) with limit = 3.
        // Start right before the tied cluster at distance 0.999999 -> must yield all 12 tiedIds in exact UUID ASC order.
        UUID afterId = new UUID(0L, 0L);
        BigDecimal afterDist = new BigDecimal("0.999999");
        List<UUID> observedTies = new ArrayList<>();
        while (observedTies.size() < 12) {
            final UUID curId = afterId;
            final BigDecimal curDist = afterDist;
            List<JobHit> page = inReadOnlyTx(() ->
                SemanticSearchPlanProbe.fetchJobPage(
                    semanticRepo,
                    MODEL,
                    DIMENSIONS,
                    QUERY_VEC,
                    3,
                    curId,
                    curDist
                )
            );
            assertThat(page).isNotEmpty();
            List<JobHit> visible = page.size() > 3 ? page.subList(0, 3) : page;
            for (JobHit hit : visible) {
                if (hit.distance().compareTo(BigDecimal.ONE) == 0) {
                    observedTies.add(hit.id());
                }
            }
            JobHit last = visible.getLast();
            afterId = last.id();
            afterDist = last.distance();
            if (last.distance().compareTo(BigDecimal.ONE) > 0 || page.size() <= 3) {
                break;
            }
        }
        List<UUID> expectedTies = tiedIds.stream().sorted(Comparator.naturalOrder()).toList();
        assertThat(observedTies).containsExactlyElementsOf(expectedTies);

        // 3. Verify composite embedding index, GIN canonical_skill_ids index, and pg_trgm lower(location) index on the same 1,500-row corpus.
        String sampleHash = "0".repeat(63) + "5";
        String compositePlan = explainInReadOnlyTx(
            "SELECT document_id FROM embedding WHERE model_version = ? AND dimensions = ? AND content_hash = ?",
            List.of(MODEL, DIMENSIONS, sampleHash),
            false
        );
        assertThat(compositePlan).contains("embedding_model_dim_hash");

        String skillsPlan = explainInReadOnlyTx(
            "SELECT id FROM search_document WHERE canonical_skill_ids @> ?::uuid[]",
            List.of("{" + rareSkill + "}"),
            false
        );
        assertThat(skillsPlan)
            .contains("search_document_canonical_skills_gin")
            .doesNotContain("Seq Scan on search_document");

        String trgmPlan = explainInReadOnlyTx(
            "SELECT id FROM search_document WHERE lower(location) LIKE lower(?) ESCAPE '\\'",
            List.of("%saigonhub%"),
            false
        );
        assertThat(trgmPlan)
            .contains("search_document_location_trgm")
            .doesNotContain("Seq Scan on search_document");

        // 4. Verify secondary indexes on audit_event via audit_event_redacted.
        UUID corrId = UUID.randomUUID();
        ownedAuditCorrelations.add(corrId);
        db.update(
            """
            INSERT INTO audit_event(id, action_type, reason_code, occurred_at, correlation_id, actor_ref, target_type, target_ref, metadata_json)
            SELECT gen_random_uuid(),
                   'TG047_ACTION_' || (i % 50),
                   'SYNTHETIC_CHECK',
                   TIMESTAMPTZ '2026-01-01T00:00:00Z' + (i * interval '1 minute'),
                   ?,
                   'actor_tg047',
                   'JOB',
                   'target_tg047_' || i,
                   '{}'::jsonb
            FROM generate_series(1, 2000) AS s(i)
            """,
            corrId
        );
        analyzeTables("audit_event");

        String auditActionPlan = explainInReadOnlyTx(
            """
            SELECT id, action_type, reason_code, occurred_at, correlation_id, target_type, target_ref
            FROM audit_event_redacted
            WHERE reason_code IS NOT NULL AND action_type = ?
            ORDER BY id ASC LIMIT 20
            """,
            List.of("TG047_ACTION_7"),
            false
        );
        assertThat(auditActionPlan)
            .contains("audit_event_redacted_action_id")
            .doesNotContain("Seq Scan on audit_event");

        String auditTargetPlan = explainInReadOnlyTx(
            """
            SELECT id, action_type, reason_code, occurred_at, correlation_id, target_type, target_ref
            FROM audit_event_redacted
            WHERE reason_code IS NOT NULL AND target_ref = ?
            ORDER BY id ASC LIMIT 20
            """,
            List.of("target_tg047_42"),
            false
        );
        assertThat(auditTargetPlan)
            .contains("audit_event_redacted_target_id")
            .doesNotContain("Seq Scan on audit_event");

        String auditOccurredPlan = explainInReadOnlyTx(
            """
            SELECT id, action_type, reason_code, occurred_at, correlation_id, target_type, target_ref
            FROM audit_event_redacted
            WHERE reason_code IS NOT NULL
              AND occurred_at >= TIMESTAMPTZ '2026-01-01T05:00:00Z'
              AND occurred_at < TIMESTAMPTZ '2026-01-01T05:05:00Z'
            ORDER BY id ASC LIMIT 20
            """,
            List.of(),
            false
        );
        assertThat(auditOccurredPlan)
            .contains("audit_event_redacted_occurred_id")
            .doesNotContain("Seq Scan on audit_event");

        emitExplainEvidence("HNSW_POOL", poolPlan);
        emitExplainEvidence("HNSW_PAGE1", page1Plan);
        emitExplainEvidence("HNSW_PAGE2_AFTER", page2Plan);
        emitExplainEvidence("EMBEDDING_COMPOSITE", compositePlan);
        emitExplainEvidence("SKILLS_GIN", skillsPlan);
        emitExplainEvidence("LOCATION_TRGM", trgmPlan);
        emitExplainEvidence("AUDIT_ACTION", auditActionPlan);
        emitExplainEvidence("AUDIT_TARGET", auditTargetPlan);
        emitExplainEvidence("AUDIT_OCCURRED", auditOccurredPlan);
    }

    @Test
    void jobScreeningSummarySingleSqlAggregateMatchesSpiClassificationAcrossAllEdgeCases() {
        UUID recruiterAccountId = provisionAccount("rec-sum", "RECRUITER");
        UUID companyId = seedCompany("TG047 Summary Co");
        db.update(
            "INSERT INTO membership(company_id, account_id, active) VALUES (?, ?, TRUE)",
            companyId,
            recruiterAccountId
        );
        UUID jobId = UUID.randomUUID();
        db.update(
            """
            INSERT INTO job(
                id, company_id, title, description, requirements_text, requirements,
                location, employment_type, experience_band, state,
                published_at, content_revision, row_revision, cleared_content_revision
            ) VALUES (
                ?, ?, 'Summary Role', 'Desc', 'Req', '[]'::jsonb,
                'HCMC', 'INTERN', 'ENTRY', 'PUBLISHED',
                CURRENT_TIMESTAMP, 1, 1, 1
            )
            """,
            jobId,
            companyId
        );

        // 1. Live applicant with VALID stage2_eligible=true -> VALID
        UUID p1 = createApplicant(jobId, "cand-1", false, false);
        addResumeScreening(p1, false, List.of(new JobScreeningSpec(1, "VALID", true, false, false, null)));

        // 2. Live applicant with both VALID and NEEDS_REVIEW resumes -> VALID takes precedence
        UUID p2 = createApplicant(jobId, "cand-2", false, false);
        addResumeScreening(p2, false, List.of(new JobScreeningSpec(1, "VALID", true, false, false, null)));
        addResumeScreening(
            p2,
            false,
            List.of(new JobScreeningSpec(1, "NEEDS_REVIEW", false, true, false, null))
        );

        // 3. Live applicant with v1=VALID superseded by v2=QUARANTINED on same resume -> NON_ELIGIBLE
        UUID p3 = createApplicant(jobId, "cand-3", false, false);
        addResumeScreening(
            p3,
            false,
            List.of(
                new JobScreeningSpec(1, "VALID", true, false, false, null),
                new JobScreeningSpec(2, "QUARANTINED", false, false, false, null)
            )
        );

        // 4. Live applicant with NEEDS_REVIEW pending human decision -> PENDING_OR_REVIEW
        UUID p4 = createApplicant(jobId, "cand-4", false, false);
        addResumeScreening(
            p4,
            false,
            List.of(new JobScreeningSpec(1, "NEEDS_REVIEW", false, true, false, null))
        );

        // 5. Live applicant with PROCESSING_FAILED retry_eligible=true -> PENDING_OR_REVIEW
        UUID p5 = createApplicant(jobId, "cand-5", false, false);
        addResumeScreening(
            p5,
            false,
            List.of(new JobScreeningSpec(1, "PROCESSING_FAILED", false, false, true, null))
        );

        // 6. Live applicant with 0 resumes -> NON_ELIGIBLE
        UUID p6 = createApplicant(jobId, "cand-6", false, false);

        // 7. Live applicant whose only VALID resume was revoked -> NON_ELIGIBLE
        UUID p7 = createApplicant(jobId, "cand-7", false, false);
        addResumeScreening(p7, true, List.of(new JobScreeningSpec(1, "VALID", true, false, false, null)));

        // 8. Detached/revoked applicant (subject_revoked=true) even with VALID resume -> NON_ELIGIBLE_OR_DETACHED
        UUID p8 = createApplicant(jobId, "cand-8", true, false);
        addResumeScreening(p8, false, List.of(new JobScreeningSpec(1, "VALID", true, false, false, null)));

        // 9. Profile revoked (profile.revoked_at IS NOT NULL) -> NON_ELIGIBLE_OR_DETACHED
        UUID p9 = createApplicant(jobId, "cand-9", false, true);
        addResumeScreening(p9, false, List.of(new JobScreeningSpec(1, "VALID", true, false, false, null)));

        AuthenticatedPrincipal recruiter = new AuthenticatedPrincipal(
            new ActorView(recruiterAccountId, ActorRole.RECRUITER),
            UUID.randomUUID(),
            0L
        );
        JobScreeningSummary summary = pipelineService.getJobScreeningSummary(recruiter, companyId, jobId);
        assertThat(summary.jobId()).isEqualTo(jobId);
        assertThat(summary.totalApplications()).isEqualTo(9);
        assertThat(summary.validEligibleApplicantCount()).isEqualTo(2);
        assertThat(summary.pendingOrReviewCount()).isEqualTo(2);
        assertThat(summary.nonEligibleOrDetachedCount()).isEqualTo(5);

        // Cross-check parity with preserved ProfileScreeningSummaryPort (Decision 2A) over live non-revoked profiles p1..p7.
        Set<UUID> liveProfiles = new HashSet<>(List.of(p1, p2, p3, p4, p5, p6, p7));
        Map<UUID, ApplicantScreeningBucket> spiBuckets = screeningSummaryPort.classifyLatestByProfileIds(
            liveProfiles
        );
        long spiValid = spiBuckets
            .values()
            .stream()
            .filter(b -> b == ApplicantScreeningBucket.VALID_ELIGIBLE)
            .count();
        long spiPending = spiBuckets
            .values()
            .stream()
            .filter(b -> b == ApplicantScreeningBucket.PENDING_OR_REVIEW)
            .count();
        long spiNonEligible =
            spiBuckets
                .values()
                .stream()
                .filter(b -> b == ApplicantScreeningBucket.NON_ELIGIBLE)
                .count() +
            2L;
        assertThat(summary.validEligibleApplicantCount()).isEqualTo((int) spiValid);
        assertThat(summary.pendingOrReviewCount()).isEqualTo((int) spiPending);
        assertThat(summary.nonEligibleOrDetachedCount()).isEqualTo((int) spiNonEligible);

        // Verify EXPLAIN (ANALYZE, BUFFERS) on the single SQL aggregate returns 1 aggregate row.
        String summaryPlan = explainInReadOnlyTx(
            PipelineScreeningPlanProbe.jobScreeningSummarySql(),
            List.of(jobId),
            false
        );
        assertThat(summaryPlan)
            .contains("Aggregate")
            .containsPattern("actual time=.*rows=1(?:\\.00)? loops=1");
        emitExplainEvidence("JOB_SCREENING_SUMMARY", summaryPlan);
    }

    private record JobScreeningSpec(
        int version,
        String status,
        boolean stage2Eligible,
        boolean humanReviewRequired,
        boolean retryEligible,
        String reviewDecision
    ) {}

    private UUID seedCompany(String name) {
        UUID companyId = UUID.randomUUID();
        db.update(
            "INSERT INTO company(id, name, description, enabled) VALUES (?, ?, 'Synthetic', TRUE)",
            companyId,
            name
        );
        ownedCompanies.add(companyId);
        return companyId;
    }

    private UUID provisionAccount(String suffix, String role) {
        UUID id = adminGuard.provision("tg047-" + suffix + "-" + UUID.randomUUID(), "TG047Pass#2026!", role);
        ownedAccounts.add(id);
        return id;
    }

    private UUID createApplicant(UUID jobId, String suffix, boolean subjectRevoked, boolean profileRevoked) {
        UUID accountId = provisionAccount(suffix, "CANDIDATE");
        UUID profileId = UUID.randomUUID();
        db.update(
            """
            INSERT INTO profile(id, account_id, headline, synthetic_fixture, revoked_at)
            VALUES (?, ?, 'Applicant', TRUE, CASE WHEN ? THEN CURRENT_TIMESTAMP ELSE NULL END)
            """,
            profileId,
            accountId,
            profileRevoked
        );
        db.update(
            """
            INSERT INTO application(id, profile_id, job_id, submission_intent_digest, stage, revision, subject_revoked)
            VALUES (?, ?, ?, ?, 'SUBMITTED', 1, ?)
            """,
            UUID.randomUUID(),
            profileId,
            jobId,
            "intent-" + profileId,
            subjectRevoked
        );
        return profileId;
    }

    private void addResumeScreening(UUID profileId, boolean revoked, List<JobScreeningSpec> versions) {
        UUID resumeId = UUID.randomUUID();
        db.update(
            """
            INSERT INTO resume(id, profile_id, request_key, object_key, content_digest, media_type, byte_size, revoked_at)
            VALUES (?, ?, ?, ?, repeat('a', 64), 'application/pdf', 100, CASE WHEN ? THEN CURRENT_TIMESTAMP ELSE NULL END)
            """,
            resumeId,
            profileId,
            UUID.randomUUID(),
            "objects/tg047/" + resumeId,
            revoked
        );
        for (JobScreeningSpec spec : versions) {
            UUID pjId = UUID.randomUUID();
            db.update(
                "INSERT INTO processing_job(id, resume_id, processing_version, state) VALUES (?, ?, ?, 'COMPLETED')",
                pjId,
                resumeId,
                spec.version()
            );
            db.update(
                """
                INSERT INTO cv_screening_result(
                    processing_job_id, profile_id, resume_id, screening_status, reason_codes,
                    evidence_summary, confidence_level, rule_version,
                    retry_eligible, human_review_required, stage2_eligible, review_decision
                ) VALUES (?, ?, ?, ?, ARRAY['SYNTHETIC'], 'Synthetic summary', 'HIGH', 'v1', ?, ?, ?, ?)
                """,
                pjId,
                profileId,
                resumeId,
                spec.status(),
                spec.retryEligible(),
                spec.humanReviewRequired(),
                spec.stage2Eligible(),
                spec.reviewDecision()
            );
        }
    }

    private void insertSingleJobWithEmbedding(
        UUID companyId,
        UUID jobId,
        String model,
        int dims,
        String vectorLiteral
    ) {
        UUID docId = UUID.randomUUID();
        String hash = jobId.toString().replace("-", "").repeat(2);
        db.update(
            """
            INSERT INTO job(
                id, company_id, title, description, requirements_text, requirements,
                location, employment_type, experience_band, state,
                published_at, content_revision, row_revision, cleared_content_revision
            ) VALUES (
                ?, ?, 'Target Role', 'Synthetic desc', 'Java PostgreSQL', '[]'::jsonb,
                'Da Nang', 'FULL_TIME', 'MID', 'PUBLISHED',
                CURRENT_TIMESTAMP, 1, 1, 1
            )
            """,
            jobId,
            companyId
        );
        db.update(
            """
            INSERT INTO search_document(
                id, job_id, authorized_text, source_revision, content_hash,
                fts_vector, projection_version, canonical_skill_ids, experience_band, location, employment_type
            ) VALUES (
                ?, ?, 'Target Role', 1, ?,
                to_tsvector('simple', 'target role'), 'v2', '{}'::uuid[], 'MID', 'Da Nang', 'FULL_TIME'
            )
            """,
            docId,
            jobId,
            hash
        );
        db.update(
            "INSERT INTO embedding(document_id, model_version, content_hash, vec, dimensions) VALUES (?, ?, ?, ?::vector, ?)",
            docId,
            model,
            hash,
            vectorLiteral,
            dims
        );
    }

    private void analyzeTables(String... tables) {
        for (String table : tables) {
            migratorDb.execute("VACUUM ANALYZE public." + table);
        }
    }

    private String explainInReadOnlyTx(String sql, List<Object> args, boolean enableHnswIterativeScan) {
        return inReadOnlyTx(() -> {
            if (enableHnswIterativeScan) {
                db.execute("SET LOCAL hnsw.iterative_scan = strict_order");
            }
            List<String> lines = db.queryForList(
                "EXPLAIN (ANALYZE, BUFFERS, FORMAT TEXT) " + sql,
                String.class,
                args.toArray()
            );
            return String.join("\n", lines);
        });
    }

    private <T> T inReadOnlyTx(java.util.function.Supplier<T> work) {
        var tx = new TransactionTemplate(txManager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        tx.setReadOnly(true);
        return tx.execute(status -> work.get());
    }

    private static void emitExplainEvidence(String label, String plan) {
        if (Boolean.getBoolean("tg047.printExplain")) {
            String compact = plan.lines().limit(22).collect(Collectors.joining("\n  "));
            System.out.println("TG047_EXPLAIN[" + label + "]:\n  " + compact);
        }
    }
}
