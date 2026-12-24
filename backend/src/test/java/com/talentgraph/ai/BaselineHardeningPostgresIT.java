package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import com.talentgraph.ai.resumes.UploadContentValidator;
import com.talentgraph.ai.resumes.messaging.OutboxRelayProbe;
import com.talentgraph.ai.resumes.messaging.OutboxWriter;
import com.talentgraph.ai.resumes.messaging.ResumeProcessingJobCreatedEvent;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.Stream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;

@Tag("postgres-it")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
class BaselineHardeningPostgresIT {

    @TempDir
    static Path tempRoot;

    @DynamicPropertySource
    static void isolatedStorage(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "4");
        registry.add("app.storage.local-root", () -> tempRoot.resolve("storage").toAbsolutePath().toString());
        registry.add("spring.servlet.multipart.location", () ->
            tempRoot.resolve("storage/multipart-tmp").toAbsolutePath().toString()
        );
        registry.add("app.revocation.journal-path", () ->
            tempRoot.resolve("journal/revocations.log").toAbsolutePath().toString()
        );
        registry.add("app.revocation.checkpoint-path", () ->
            tempRoot.resolve("journal/checkpoint.json").toAbsolutePath().toString()
        );
        registry.add("app.cleanup.auto-execute-async", () -> "false");
        registry.add("app.cleanup.scheduler-enabled", () -> "false");
        registry.add("app.storage.reaper-enabled", () -> "false");
        registry.add("app.processing.scheduler-enabled", () -> "false");
        registry.add("app.rate-limits.upload-per-minute", () -> "30");
    }

    @Autowired
    TestRestTemplate http;

    @Autowired
    JdbcTemplate db;

    @Autowired
    AdminPopulationGuard adminGuard;

    @Autowired
    Flyway flyway;

    @Autowired
    PlatformTransactionManager txManager;

    @Autowired
    OutboxWriter outboxWriter;

    private final String prefix = "it46h-" + UUID.randomUUID() + "-";
    private final String pass = "TG46H#" + UUID.randomUUID();
    private final Queue<UUID> ownedAuditIds = new ConcurrentLinkedQueue<>();
    private final Queue<UUID> ownedCompanyIds = new ConcurrentLinkedQueue<>();
    private static final String ORIGIN = "http://localhost:5173";

    private byte[] curatedPdf;
    private byte[] curatedDocx;

    @BeforeEach
    void loadFixtures() throws Exception {
        assertThat(db.queryForObject("SELECT current_database()", String.class)).isEqualTo(
            "talentgraph_test"
        );
        curatedPdf = new ClassPathResource(
            "fixtures/synthetic/synthetic-candidate-backend-intern.pdf"
        ).getContentAsByteArray();
        curatedDocx = new ClassPathResource(
            "fixtures/synthetic/synthetic-candidate-fullstack-intern.docx"
        ).getContentAsByteArray();
    }

    @AfterEach
    void cleanupFixtures() {
        var migratorDb = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        for (UUID auditId : ownedAuditIds) {
            migratorDb.update("DELETE FROM audit_event WHERE id = ?", auditId);
        }
        for (UUID companyId : ownedCompanyIds) {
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
        String pattern = prefix + "%";
        db.update(
            """
            DELETE FROM outbox_event WHERE processing_job_id IN (
                SELECT pj.id FROM processing_job pj
                JOIN resume r ON r.id = pj.resume_id
                JOIN profile p ON p.id = r.profile_id
                JOIN account a ON a.id = p.account_id WHERE a.login LIKE ?)
            """,
            pattern
        );
        db.update(
            """
            DELETE FROM cv_screening_result WHERE resume_id IN (
                SELECT r.id FROM resume r
                JOIN profile p ON p.id = r.profile_id
                JOIN account a ON a.id = p.account_id WHERE a.login LIKE ?)
            """,
            pattern
        );
        db.update(
            """
            DELETE FROM extraction WHERE processing_job_id IN (
                SELECT pj.id FROM processing_job pj
                JOIN resume r ON r.id = pj.resume_id
                JOIN profile p ON p.id = r.profile_id
                JOIN account a ON a.id = p.account_id WHERE a.login LIKE ?)
            """,
            pattern
        );
        db.update(
            """
            DELETE FROM processing_job WHERE resume_id IN (
                SELECT r.id FROM resume r
                JOIN profile p ON p.id = r.profile_id
                JOIN account a ON a.id = p.account_id WHERE a.login LIKE ?)
            """,
            pattern
        );
        db.update(
            """
            DELETE FROM cleanup WHERE owner_account_id IN (SELECT id FROM account WHERE login LIKE ?)
            """,
            pattern
        );
        db.update(
            """
            DELETE FROM resume WHERE profile_id IN (
                SELECT p.id FROM profile p JOIN account a ON a.id = p.account_id WHERE a.login LIKE ?)
            """,
            pattern
        );
        db.update(
            """
            DELETE FROM search_document WHERE profile_id IN (
                SELECT p.id FROM profile p JOIN account a ON a.id = p.account_id WHERE a.login LIKE ?)
            """,
            pattern
        );
        db.update(
            """
            DELETE FROM profile_fact WHERE profile_id IN (
                SELECT p.id FROM profile p JOIN account a ON a.id = p.account_id WHERE a.login LIKE ?)
            """,
            pattern
        );
        db.update(
            "DELETE FROM profile WHERE account_id IN (SELECT id FROM account WHERE login LIKE ?)",
            pattern
        );
        db.update(
            "DELETE FROM session WHERE account_id IN (SELECT id FROM account WHERE login LIKE ?)",
            pattern
        );
        db.update("DELETE FROM account WHERE login LIKE ?", pattern);
    }

    private record Actor(UUID accountId, String token) {}

    private HttpHeaders bearer(String token) {
        HttpHeaders h = new HttpHeaders();
        if (token != null) {
            h.setBearerAuth(token);
        }
        h.setContentType(MediaType.APPLICATION_JSON);
        return h;
    }

    private Actor signIn(String suffix, String role) {
        String login = prefix + suffix;
        UUID id = adminGuard.provision(login, pass, role);
        HttpHeaders h = new HttpHeaders();
        h.set("Origin", ORIGIN);
        h.setContentType(MediaType.APPLICATION_JSON);
        var res = http.exchange(
            "/api/v1/auth/sessions",
            HttpMethod.POST,
            new HttpEntity<>(Map.of("login", login, "password", pass), h),
            JsonNode.class
        );
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        return new Actor(id, res.getBody().required("accessToken").asText());
    }

    private UUID createProfile(Actor cand, String headline) {
        var res = http.exchange(
            "/api/v1/profile",
            HttpMethod.POST,
            new HttpEntity<>(Map.of("headline", headline, "syntheticFixture", true), bearer(cand.token())),
            JsonNode.class
        );
        assertThat(res.getStatusCode().value()).isEqualTo(201);
        return UUID.fromString(res.getBody().required("profileId").asText());
    }

    private UUID createCompany(Actor rec, String name) {
        var res = http.exchange(
            "/api/v1/companies",
            HttpMethod.POST,
            new HttpEntity<>(Map.of("name", name, "description", "Synthetic org"), bearer(rec.token())),
            JsonNode.class
        );
        assertThat(res.getStatusCode().value()).isEqualTo(201);
        UUID companyId = UUID.fromString(res.getBody().required("companyId").asText());
        ownedCompanyIds.add(companyId);
        return companyId;
    }

    private UUID createPublishedJob(Actor rec, Actor admin, UUID companyId, String title) {
        var jobRes = http.exchange(
            "/api/v1/companies/" + companyId + "/jobs",
            HttpMethod.POST,
            new HttpEntity<>(
                Map.of(
                    "title",
                    title,
                    "description",
                    "Synthetic backend engineering role",
                    "requirementsText",
                    "Java 21 and PostgreSQL",
                    "requirements",
                    List.of(),
                    "location",
                    "Ho Chi Minh City",
                    "employmentType",
                    "INTERN",
                    "experienceBand",
                    "ENTRY"
                ),
                bearer(rec.token())
            ),
            JsonNode.class
        );
        assertThat(jobRes.getStatusCode().value()).isEqualTo(201);
        UUID jobId = UUID.fromString(jobRes.getBody().required("jobId").asText());

        var clrRes = http.exchange(
            "/api/v1/admin/jobs/" + jobId + "/clearance",
            HttpMethod.POST,
            new HttpEntity<>(
                Map.of("expectedRevision", 0, "contentRevision", 1, "reasonCode", "CONTENT_REVIEW_CLEARED"),
                bearer(admin.token())
            ),
            JsonNode.class
        );
        assertThat(clrRes.getStatusCode().value()).isEqualTo(200);
        ownedAuditIds.add(UUID.fromString(clrRes.getBody().required("auditId").asText()));

        var pubRes = http.exchange(
            "/api/v1/companies/" + companyId + "/jobs/" + jobId + "/publish",
            HttpMethod.POST,
            new HttpEntity<>(Map.of("expectedRevision", 1), bearer(rec.token())),
            JsonNode.class
        );
        assertThat(pubRes.getStatusCode().value()).isEqualTo(200);
        return jobId;
    }

    private ResponseEntity<JsonNode> uploadMultipart(
        String token,
        UUID idempotencyKey,
        byte[] bytes,
        String filename,
        String mediaType
    ) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.set("Idempotency-Key", idempotencyKey.toString());
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("syntheticFixture", "true");
        HttpHeaders partHeaders = new HttpHeaders();
        partHeaders.setContentType(MediaType.parseMediaType(mediaType));
        ByteArrayResource resource = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
        body.add("file", new HttpEntity<>(resource, partHeaders));
        return http.exchange(
            "/api/v1/resumes",
            HttpMethod.POST,
            new HttpEntity<>(body, headers),
            JsonNode.class
        );
    }

    @Test
    void threeLayerIdorAndErrorPrecedenceAcrossCandidateAndRecruiterBoundaries() {
        var candA = signIn("cand-a", "CANDIDATE");
        var candB = signIn("cand-b", "CANDIDATE");
        var candNoProfile = signIn("cand-noprof", "CANDIDATE");
        var rec1 = signIn("rec-org1", "RECRUITER");
        var rec2 = signIn("rec-org2", "RECRUITER");
        var admin = signIn("admin-idor", "ADMIN");

        createProfile(candA, "Candidate A");
        createProfile(candB, "Candidate B");
        UUID org1 = createCompany(rec1, "Org One");
        createCompany(rec2, "Org Two");
        UUID job1 = createPublishedJob(rec1, admin, org1, "Org One Backend");

        var uploadRes = uploadMultipart(
            candA.token(),
            UUID.randomUUID(),
            curatedPdf,
            "cv-a.pdf",
            UploadContentValidator.MEDIA_PDF
        );
        assertThat(uploadRes.getStatusCode().value()).isEqualTo(202);
        UUID resumeA = UUID.fromString(uploadRes.getBody().required("resumeId").asText());

        HttpHeaders applyHeaders = bearer(candA.token());
        applyHeaders.set("Idempotency-Key", UUID.randomUUID().toString());
        var appRes = http.exchange(
            "/api/v1/jobs/" + job1 + "/applications",
            HttpMethod.POST,
            new HttpEntity<>(Map.of("contentRevision", 1), applyHeaders),
            JsonNode.class
        );
        assertThat(appRes.getStatusCode().value()).isEqualTo(201);
        UUID appA = UUID.fromString(appRes.getBody().required("applicationId").asText());

        // Strict error precedence on Candidate Self routes: 401 -> 403 -> 409 -> 404.
        for (String path : List.of(
            "/api/v1/resumes/" + resumeA,
            "/api/v1/resumes/" + resumeA + "/screening",
            "/api/v1/resumes/" + resumeA + "/extraction",
            "/api/v1/me/applications/" + appA
        )) {
            var unauth = http.exchange(path, HttpMethod.GET, HttpEntity.EMPTY, JsonNode.class);
            assertThat(unauth.getStatusCode().value()).isEqualTo(401);
            assertThat(unauth.getBody().required("errorCode").asText()).isEqualTo("UNAUTHENTICATED");

            var wrongRole = http.exchange(
                path,
                HttpMethod.GET,
                new HttpEntity<>(bearer(rec1.token())),
                JsonNode.class
            );
            assertThat(wrongRole.getStatusCode().value()).isEqualTo(403);
            assertThat(wrongRole.getBody().required("errorCode").asText()).isEqualTo("ROLE_DENIED");

            var noProfile = http.exchange(
                path,
                HttpMethod.GET,
                new HttpEntity<>(bearer(candNoProfile.token())),
                JsonNode.class
            );
            assertThat(noProfile.getStatusCode().value()).isEqualTo(409);
            assertThat(noProfile.getBody().required("errorCode").asText()).isEqualTo("INVALID_STATE");

            var foreignOwner = http.exchange(
                path,
                HttpMethod.GET,
                new HttpEntity<>(bearer(candB.token())),
                JsonNode.class
            );
            assertThat(foreignOwner.getStatusCode().value()).isEqualTo(404);
            assertThat(foreignOwner.getBody().required("errorCode").asText()).isEqualTo("NOT_FOUND");
        }

        // Candidate B cannot delete Candidate A's resume and A2 forbids any /download route.
        var foreignDelete = http.exchange(
            "/api/v1/resumes/" + resumeA,
            HttpMethod.DELETE,
            new HttpEntity<>(bearer(candB.token())),
            JsonNode.class
        );
        assertThat(foreignDelete.getStatusCode().value()).isEqualTo(404);
        assertThat(foreignDelete.getBody().required("errorCode").asText()).isEqualTo("NOT_FOUND");
        assertThat(
            db.queryForObject("SELECT revoked_at IS NULL FROM resume WHERE id = ?", Boolean.class, resumeA)
        ).isTrue();

        var downloadProbe = http.exchange(
            "/api/v1/resumes/" + resumeA + "/download",
            HttpMethod.GET,
            new HttpEntity<>(bearer(candB.token())),
            JsonNode.class
        );
        assertThat(downloadProbe.getStatusCode().value()).isEqualTo(404);
        assertThat(downloadProbe.getBody().required("errorCode").asText()).isEqualTo("NOT_FOUND");

        // Recruiter Org 2 cannot read/edit Org 1 job, screening summary, or advance Org 1 application stage.
        var foreignJob = http.exchange(
            "/api/v1/companies/" + org1 + "/jobs/" + job1,
            HttpMethod.GET,
            new HttpEntity<>(bearer(rec2.token())),
            JsonNode.class
        );
        assertThat(foreignJob.getStatusCode().value()).isEqualTo(404);
        assertThat(foreignJob.getBody().required("errorCode").asText()).isEqualTo("NOT_FOUND");

        var foreignSummary = http.exchange(
            "/api/v1/companies/" + org1 + "/jobs/" + job1 + "/screening-summary",
            HttpMethod.GET,
            new HttpEntity<>(bearer(rec2.token())),
            JsonNode.class
        );
        assertThat(foreignSummary.getStatusCode().value()).isEqualTo(404);
        assertThat(foreignSummary.getBody().required("errorCode").asText()).isEqualTo("NOT_FOUND");

        var foreignEdit = http.exchange(
            "/api/v1/companies/" + org1 + "/jobs/" + job1,
            HttpMethod.PUT,
            new HttpEntity<>(
                Map.of(
                    "expectedRevision",
                    2,
                    "title",
                    "Tampered",
                    "description",
                    "Tampered",
                    "requirementsText",
                    "Tampered",
                    "requirements",
                    List.of(),
                    "location",
                    "HCMC",
                    "employmentType",
                    "INTERN",
                    "experienceBand",
                    "ENTRY"
                ),
                bearer(rec2.token())
            ),
            JsonNode.class
        );
        assertThat(foreignEdit.getStatusCode().value()).isEqualTo(404);
        assertThat(foreignEdit.getBody().required("errorCode").asText()).isEqualTo("NOT_FOUND");

        var foreignStage = http.exchange(
            "/api/v1/companies/" + org1 + "/applications/" + appA + "/stages",
            HttpMethod.POST,
            new HttpEntity<>(
                Map.of(
                    "commandId",
                    UUID.randomUUID().toString(),
                    "expectedRevision",
                    1,
                    "targetStage",
                    "IN_REVIEW"
                ),
                bearer(rec2.token())
            ),
            JsonNode.class
        );
        assertThat(foreignStage.getStatusCode().value()).isEqualTo(404);
        assertThat(foreignStage.getBody().required("errorCode").asText()).isEqualTo("NOT_FOUND");

        assertThat(db.queryForObject("SELECT title FROM job WHERE id = ?", String.class, job1)).isEqualTo(
            "Org One Backend"
        );
        assertThat(
            db.queryForObject("SELECT stage FROM application WHERE id = ?", String.class, appA)
        ).isEqualTo("SUBMITTED");
        assertThat(
            db.queryForObject("SELECT revision FROM application WHERE id = ?", Long.class, appA)
        ).isOne();
    }

    @Test
    void uploadRejectsPathTraversalAndSpoofedMagicBytesWithZeroDbOrDiskArtifacts() throws Exception {
        var cand = signIn("cand-upload", "CANDIDATE");
        UUID profileId = createProfile(cand, "Upload Hardening Candidate");
        Path storageRoot = tempRoot.resolve("storage");
        long filesBefore = countRegularFiles(storageRoot);

        // 1. Path traversal filenames carrying valid synthetic DOCX/PDF bytes must fail at input validation (422).
        var unixTraversal = uploadMultipart(
            cand.token(),
            UUID.randomUUID(),
            curatedDocx,
            "../../etc/passwd.docx",
            UploadContentValidator.MEDIA_DOCX
        );
        assertThat(unixTraversal.getStatusCode().value()).isEqualTo(422);
        assertThat(unixTraversal.getBody().required("errorCode").asText()).isEqualTo("INVALID_VALUE");
        assertThat(
            unixTraversal.getBody().required("fieldErrors").get(0).required("field").asText()
        ).isEqualTo("file");

        var windowsTraversal = uploadMultipart(
            cand.token(),
            UUID.randomUUID(),
            curatedPdf,
            "..\\evil.pdf",
            UploadContentValidator.MEDIA_PDF
        );
        assertThat(windowsTraversal.getStatusCode().value()).isEqualTo(422);
        assertThat(windowsTraversal.getBody().required("errorCode").asText()).isEqualTo("INVALID_VALUE");
        assertThat(
            windowsTraversal.getBody().required("fieldErrors").get(0).required("field").asText()
        ).isEqualTo("file");

        // 2. Spoofed magic bytes claiming PDF or DOCX must fail with 415 UNSUPPORTED_MEDIA.
        var spoofPdf = uploadMultipart(
            cand.token(),
            UUID.randomUUID(),
            "NOT A PDF DOCUMENT".getBytes(StandardCharsets.UTF_8),
            "spoof.pdf",
            UploadContentValidator.MEDIA_PDF
        );
        assertThat(spoofPdf.getStatusCode().value()).isEqualTo(415);
        assertThat(spoofPdf.getBody().required("errorCode").asText()).isEqualTo("UNSUPPORTED_MEDIA");

        var spoofDocx = uploadMultipart(
            cand.token(),
            UUID.randomUUID(),
            "NOT A ZIP ARCHIVE".getBytes(StandardCharsets.UTF_8),
            "spoof.docx",
            UploadContentValidator.MEDIA_DOCX
        );
        assertThat(spoofDocx.getStatusCode().value()).isEqualTo(415);
        assertThat(spoofDocx.getBody().required("errorCode").asText()).isEqualTo("UNSUPPORTED_MEDIA");

        assertThat(
            db.queryForObject("SELECT count(*) FROM resume WHERE profile_id = ?", Integer.class, profileId)
        ).isZero();
        assertThat(
            db.queryForObject(
                """
                SELECT count(*) FROM outbox_event oe
                JOIN processing_job pj ON pj.id = oe.processing_job_id
                JOIN resume r ON r.id = pj.resume_id
                WHERE r.profile_id = ?
                """,
                Integer.class,
                profileId
            )
        ).isZero();
        assertThat(countRegularFiles(storageRoot)).isEqualTo(filesBefore);
    }

    @Test
    void setBasedReclaimExpiredHandlesMixedAttemptsAndPreservesActiveLeases() {
        UUID job1 = seedPendingOutboxJob("reclaim-1");
        UUID job2 = seedPendingOutboxJob("reclaim-2");
        UUID job3 = seedPendingOutboxJob("reclaim-3");
        UUID job4 = seedPendingOutboxJob("reclaim-4");

        // Expired attempt=1 -> PENDING, BROKER_UNCONFIRMED, ~1000ms backoff.
        db.update(
            """
            UPDATE outbox_event SET state='PUBLISHING', attempts=1, generation=1,
                lease_until=clock_timestamp() - interval '5 seconds'
            WHERE processing_job_id=?
            """,
            job1
        );
        // Expired attempt=3 -> PENDING, BROKER_UNCONFIRMED, ~4000ms backoff (1000 << 2).
        db.update(
            """
            UPDATE outbox_event SET state='PUBLISHING', attempts=3, generation=4,
                lease_until=clock_timestamp() - interval '5 seconds'
            WHERE processing_job_id=?
            """,
            job2
        );
        // Expired attempt=5 (>= maxAttempts=5) -> FAILED, ATTEMPTS_EXHAUSTED, ~0ms delay.
        db.update(
            """
            UPDATE outbox_event SET state='PUBLISHING', attempts=5, generation=5,
                lease_until=clock_timestamp() - interval '5 seconds'
            WHERE processing_job_id=?
            """,
            job3
        );
        // Active lease -> untouched PUBLISHING.
        db.update(
            """
            UPDATE outbox_event SET state='PUBLISHING', attempts=1, generation=2,
                lease_until=clock_timestamp() + interval '5 minutes'
            WHERE processing_job_id=?
            """,
            job4
        );

        OutboxRelayProbe.sweepWithoutPublishing(db, txManager, 5);

        assertReclaimedRow(job1, "PENDING", "BROKER_UNCONFIRMED", 2L, 950L, 1050L);
        assertReclaimedRow(job2, "PENDING", "BROKER_UNCONFIRMED", 5L, 3950L, 4050L);
        assertReclaimedRow(job3, "FAILED", "ATTEMPTS_EXHAUSTED", 6L, -50L, 50L);
        assertThat(
            db.queryForMap(
                "SELECT state, generation, last_error_code, lease_until IS NOT NULL AS has_lease FROM outbox_event WHERE processing_job_id=?",
                job4
            )
        )
            .containsEntry("state", "PUBLISHING")
            .containsEntry("generation", 2L)
            .containsEntry("last_error_code", null)
            .containsEntry("has_lease", true);
    }

    @Test
    void tamperedAndMisscopedHmacCursorsFailSafelyWithInvalidCursor() {
        var cand1 = signIn("cand-cur1", "CANDIDATE");
        var cand2 = signIn("cand-cur2", "CANDIDATE");
        createProfile(cand1, "Cursor Cand 1");
        createProfile(cand2, "Cursor Cand 2");
        UUID companyId = seedCompany("Cursor Co");
        UUID job1 = seedPublishedJob(companyId, "Cursor Job 1 " + prefix);
        UUID job2 = seedPublishedJob(companyId, "Cursor Job 2 " + prefix);

        for (UUID jobId : List.of(job1, job2)) {
            HttpHeaders applyHeaders = bearer(cand1.token());
            applyHeaders.set("Idempotency-Key", UUID.randomUUID().toString());
            var applyRes = http.exchange(
                "/api/v1/jobs/" + jobId + "/applications",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("contentRevision", 1), applyHeaders),
                JsonNode.class
            );
            assertThat(applyRes.getStatusCode().value()).isEqualTo(201);
        }

        var page1 = http.exchange(
            "/api/v1/me/applications?limit=1",
            HttpMethod.GET,
            new HttpEntity<>(bearer(cand1.token())),
            JsonNode.class
        );
        assertThat(page1.getStatusCode().value()).isEqualTo(200);
        assertThat(page1.getBody().required("page").required("hasMore").asBoolean()).isTrue();
        String validCursor = page1.getBody().required("page").required("nextCursor").asText();
        String[] parts = validCursor.split("[.]");
        assertThat(parts).hasSize(2);

        String flippedMac = parts[0] + "." + flipLastChar(parts[1]);
        String flippedPayload = flipLastChar(parts[0]) + "." + parts[1];
        String truncated = validCursor.substring(0, validCursor.length() / 2);
        String oversized = "A".repeat(2050);

        for (String badCursor : List.of(
            flippedMac,
            flippedPayload,
            truncated,
            oversized,
            "",
            "invalid-no-dot"
        )) {
            URI uri = UriComponentsBuilder.fromPath("/api/v1/me/applications")
                .queryParam("limit", 1)
                .queryParam("cursor", badCursor)
                .build()
                .encode()
                .toUri();
            var badRes = http.exchange(
                uri,
                HttpMethod.GET,
                new HttpEntity<>(bearer(cand1.token())),
                JsonNode.class
            );
            assertThat(badRes.getStatusCode().value()).isEqualTo(400);
            assertThat(badRes.getBody().required("errorCode").asText()).isEqualTo("INVALID_CURSOR");
        }

        // Valid cursor reused by another candidate or on another route -> 400 INVALID_CURSOR.
        URI crossActorUri = UriComponentsBuilder.fromPath("/api/v1/me/applications")
            .queryParam("limit", 1)
            .queryParam("cursor", validCursor)
            .build()
            .encode()
            .toUri();
        var crossActorRes = http.exchange(
            crossActorUri,
            HttpMethod.GET,
            new HttpEntity<>(bearer(cand2.token())),
            JsonNode.class
        );
        assertThat(crossActorRes.getStatusCode().value()).isEqualTo(400);
        assertThat(crossActorRes.getBody().required("errorCode").asText()).isEqualTo("INVALID_CURSOR");

        URI crossRouteUri = UriComponentsBuilder.fromPath("/api/v1/saved-jobs")
            .queryParam("limit", 1)
            .queryParam("cursor", validCursor)
            .build()
            .encode()
            .toUri();
        var crossRouteRes = http.exchange(
            crossRouteUri,
            HttpMethod.GET,
            new HttpEntity<>(bearer(cand1.token())),
            JsonNode.class
        );
        assertThat(crossRouteRes.getStatusCode().value()).isEqualTo(400);
        assertThat(crossRouteRes.getBody().required("errorCode").asText()).isEqualTo("INVALID_CURSOR");
    }

    private UUID seedCompany(String name) {
        UUID companyId = UUID.randomUUID();
        db.update(
            "INSERT INTO company(id, name, description, enabled) VALUES (?, ?, 'Synthetic org', true)",
            companyId,
            name
        );
        ownedCompanyIds.add(companyId);
        return companyId;
    }

    private UUID seedPublishedJob(UUID companyId, String title) {
        UUID jobId = UUID.randomUUID();
        db.update(
            """
            INSERT INTO job(
                id, company_id, title, description, requirements_text, requirements,
                location, employment_type, experience_band, state,
                published_at, content_revision, row_revision, cleared_content_revision
            ) VALUES (
                ?, ?, ?, 'Synthetic role', 'Java 21 and PostgreSQL', '[]'::jsonb,
                'Ho Chi Minh City', 'INTERN', 'ENTRY', 'PUBLISHED',
                CURRENT_TIMESTAMP, 1, 2, 1
            )
            """,
            jobId,
            companyId,
            title
        );
        return jobId;
    }

    private UUID seedPendingOutboxJob(String suffix) {
        UUID accountId = UUID.randomUUID();
        UUID profileId = UUID.randomUUID();
        UUID resumeId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        new TransactionTemplate(txManager).executeWithoutResult(status -> {
            db.update(
                "INSERT INTO account(id, login, password_digest, role) VALUES (?, ?, 'unused', 'CANDIDATE')",
                accountId,
                prefix + suffix
            );
            db.update(
                "INSERT INTO profile(id, account_id, headline, synthetic_fixture) VALUES (?, ?, 'Outbox', true)",
                profileId,
                accountId
            );
            db.update(
                """
                INSERT INTO resume(id, profile_id, request_key, object_key, content_digest, media_type, byte_size)
                VALUES (?, ?, ?, ?, repeat('a', 64), 'application/pdf', 1)
                """,
                resumeId,
                profileId,
                UUID.randomUUID(),
                "objects/" + resumeId
            );
            db.update(
                "INSERT INTO processing_job(id, resume_id, processing_version, state) VALUES (?, ?, 1, 'PENDING')",
                jobId,
                resumeId
            );
            outboxWriter.enqueue(ResumeProcessingJobCreatedEvent.upload(jobId));
        });
        return jobId;
    }

    private void assertReclaimedRow(
        UUID jobId,
        String expectedState,
        String expectedCode,
        long expectedGeneration,
        long minDelayMs,
        long maxDelayMs
    ) {
        var row = db.queryForMap(
            """
            SELECT state, last_error_code, generation, lease_until IS NULL AS lease_cleared,
                   round(extract(epoch FROM (next_attempt_at - updated_at)) * 1000)::bigint AS delay_ms
            FROM outbox_event WHERE processing_job_id = ?
            """,
            jobId
        );
        assertThat(row)
            .containsEntry("state", expectedState)
            .containsEntry("last_error_code", expectedCode)
            .containsEntry("generation", expectedGeneration)
            .containsEntry("lease_cleared", true);
        assertThat(((Number) row.get("delay_ms")).longValue()).isBetween(minDelayMs, maxDelayMs);
    }

    private static String flipLastChar(String token) {
        char last = token.charAt(token.length() - 1);
        char replacement = last == 'A' ? 'B' : 'A';
        return token.substring(0, token.length() - 1) + replacement;
    }

    private static long countRegularFiles(Path dir) throws Exception {
        if (!Files.exists(dir)) {
            return 0L;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile).count();
        }
    }
}
