package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.startsWith;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.JsonNode;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import com.talentgraph.ai.profiles.CleanupProcessor;
import com.talentgraph.ai.resumes.LocalPrivateObjectStore;
import com.talentgraph.ai.resumes.ResumeService;
import com.talentgraph.ai.resumes.UploadContentValidator;
import com.talentgraph.ai.resumes.messaging.OutboxRelayProbe;
import com.talentgraph.ai.resumes.messaging.OutboxWriter;
import com.talentgraph.ai.resumes.messaging.ResumeProcessingJobCreatedEvent;
import com.talentgraph.ai.shared.ports.RevocationJournal;
import com.talentgraph.ai.shared.revocation.LocalRevocationJournal;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

@Tag("postgres-it")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
class ResumeUploadAndCleanupIT {

    @TempDir
    static Path tempRoot;

    @DynamicPropertySource
    static void storageAndJournalProps(DynamicPropertyRegistry registry) {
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
        registry.add("app.rate-limits.upload-per-minute", () -> "3");
    }

    @Autowired
    TestRestTemplate http;

    @MockitoSpyBean
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager txManager;

    @Autowired
    LocalPrivateObjectStore objectStore;

    @Autowired
    LocalRevocationJournal journal;

    @Autowired
    CleanupProcessor cleanupProcessor;

    @Autowired
    ResumeService resumeService;

    @Autowired
    OutboxWriter outboxWriter;

    @Autowired
    AdminPopulationGuard adminGuard;

    private byte[] curatedPdf;
    private byte[] curatedDocx;

    @BeforeEach
    void setUp() throws Exception {
        curatedPdf = new ClassPathResource(
            "fixtures/synthetic/synthetic-candidate-backend-intern.pdf"
        ).getContentAsByteArray();
        curatedDocx = new ClassPathResource(
            "fixtures/synthetic/synthetic-candidate-fullstack-intern.docx"
        ).getContentAsByteArray();
        resetTestState();
    }

    @AfterEach
    void tearDown() throws Exception {
        resetTestState();
    }

    private void resetTestState() throws IOException {
        jdbc.update("DELETE FROM embedding");
        jdbc.update("DELETE FROM search_document");
        jdbc.update("DELETE FROM stage_event");
        jdbc.update("DELETE FROM application");
        jdbc.update("DELETE FROM saved_job");
        jdbc.update("DELETE FROM shortlist");
        jdbc.update("DELETE FROM profile_fact");
        jdbc.update("UPDATE cleanup SET profile_id = NULL, resume_id = NULL");
        jdbc.update("DELETE FROM cleanup");
        jdbc.update("DELETE FROM cv_screening_result");
        jdbc.update("DELETE FROM extraction");
        jdbc.update("DELETE FROM processing_job");
        jdbc.update("DELETE FROM resume");
        jdbc.update("DELETE FROM profile");
        jdbc.update("DELETE FROM job");
        jdbc.update("DELETE FROM membership");
        jdbc.update("DELETE FROM company");
        jdbc.update("DELETE FROM session");
        jdbc.update("DELETE FROM account");
        jdbc.update("UPDATE revocation_cursor SET last_sequence = 0, last_mac_hex = NULL WHERE id = 1");
        journal.resetForEmptyCursorTest();
    }

    private record SignedInUser(UUID accountId, String token) {}

    private SignedInUser registerAndSignIn(String prefix, String role) {
        String login = (prefix + "-" + UUID.randomUUID().toString().substring(0, 8)).toLowerCase();
        String pw = "SyntheticPass#2026!";
        UUID accountId = adminGuard.provision(login, pw, role);
        HttpHeaders signHeaders = new HttpHeaders();
        signHeaders.set("Origin", "http://localhost:5173");
        var loginRes = http.exchange(
            "/api/v1/auth/sessions",
            HttpMethod.POST,
            new HttpEntity<>(Map.of("login", login, "password", pw), signHeaders),
            JsonNode.class
        );
        assertThat(loginRes.getStatusCode().value()).isEqualTo(200);
        return new SignedInUser(accountId, loginRes.getBody().get("accessToken").asText());
    }

    private UUID createProfile(SignedInUser user, String headline) {
        var res = http.exchange(
            "/api/v1/profile",
            HttpMethod.POST,
            new HttpEntity<>(Map.of("headline", headline, "syntheticFixture", true), bearer(user.token())),
            JsonNode.class
        );
        assertThat(res.getStatusCode().value()).isEqualTo(201);
        return UUID.fromString(res.getBody().get("profileId").asText());
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(token);
        h.setContentType(MediaType.APPLICATION_JSON);
        return h;
    }

    private ResponseEntity<JsonNode> uploadMultipart(
        String token,
        UUID idempotencyKey,
        byte[] bytes,
        String filename,
        String mediaType,
        String syntheticFixture
    ) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        if (idempotencyKey != null) {
            headers.set("Idempotency-Key", idempotencyKey.toString());
        }
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        if (syntheticFixture != null) {
            body.add("syntheticFixture", syntheticFixture);
        }
        if (bytes != null) {
            HttpHeaders partHeaders = new HttpHeaders();
            partHeaders.setContentType(MediaType.parseMediaType(mediaType));
            ByteArrayResource resource = new ByteArrayResource(bytes) {
                @Override
                public String getFilename() {
                    return filename;
                }
            };
            body.add("file", new HttpEntity<>(resource, partHeaders));
        }
        return http.exchange(
            "/api/v1/resumes",
            HttpMethod.POST,
            new HttpEntity<>(body, headers),
            JsonNode.class
        );
    }

    private int outboxCount(UUID id) {
        return jdbc.queryForObject(
            "SELECT count(*) FROM outbox_event WHERE processing_job_id=?",
            Integer.class,
            id
        );
    }

    private record PendingJob(UUID resumeId, UUID jobId) {}

    private UUID seedCandidateProfile() {
        UUID accountId = UUID.randomUUID();
        UUID profileId = UUID.randomUUID();
        jdbc.update(
            "INSERT INTO account(id, login, password_digest, role) VALUES (?, ?, 'unused', 'CANDIDATE')",
            accountId,
            accountId.toString()
        );
        jdbc.update(
            "INSERT INTO profile(id, account_id, headline, synthetic_fixture) VALUES (?, ?, 'Synthetic', true)",
            profileId,
            accountId
        );
        return profileId;
    }

    private PendingJob seedPendingJob() {
        // Reserve the per-peer login budget for the HTTP scenarios in this context.
        var job = new PendingJob(UUID.randomUUID(), UUID.randomUUID());
        new TransactionTemplate(txManager).executeWithoutResult(status -> {
            UUID profileId = seedCandidateProfile();
            jdbc.update(
                """
                INSERT INTO resume(id, profile_id, request_key, object_key, content_digest, media_type, byte_size)
                VALUES (?, ?, ?, ?, repeat('b', 64), 'application/pdf', 1)
                """,
                job.resumeId(),
                profileId,
                UUID.randomUUID(),
                job.resumeId().toString()
            );
            jdbc.update(
                "INSERT INTO processing_job(id, resume_id, processing_version, state) VALUES (?, ?, 1, 'PENDING')",
                job.jobId(),
                job.resumeId()
            );
            outboxWriter.enqueue(ResumeProcessingJobCreatedEvent.upload(job.jobId()));
        });
        return job;
    }

    @Test
    void resumePurgeWithoutProfileDeletesEventBeforeJobCascade() {
        var job = seedPendingJob();
        UUID resumeId = job.resumeId();
        UUID jobId = job.jobId();
        String deleteJob = "DELETE FROM processing_job WHERE resume_id";
        doAnswer(call -> {
            // After the parent deletion, ON DELETE CASCADE would hide a missing explicit purge.
            assertThat(outboxCount(jobId)).isZero();
            return call.callRealMethod();
        })
            .when(jdbc)
            .update(startsWith(deleteJob), eq(resumeId));
        new TransactionTemplate(txManager).executeWithoutResult(status -> {
            resumeService.prelockDerivedForResume(null, resumeId);
            assertThat(outboxCount(jobId)).isOne();
            resumeService.purgeDerivedForResume(null, resumeId);
        });
        verify(jdbc).update(startsWith(deleteJob), eq(resumeId));
        assertThat(outboxCount(jobId)).isZero();
        assertThat(jdbc.queryForList("SELECT id FROM processing_job WHERE id = ?", jobId)).isEmpty();
    }

    @Test
    void changedJobVersionCancelsPendingEventWithoutPublishing() {
        UUID jobId = seedPendingJob().jobId();
        jdbc.update(
            "UPDATE processing_job SET processing_version = processing_version + 1 WHERE id=?",
            jobId
        );
        OutboxRelayProbe.sweepWithoutPublishing(jdbc, txManager, 5);
        assertThat(
            jdbc.queryForMap(
                "SELECT state, last_error_code, attempts FROM outbox_event WHERE processing_job_id=?",
                jobId
            )
        )
            .containsEntry("state", "CANCELLED")
            .containsEntry("last_error_code", "JOB_NOT_PENDING")
            .containsEntry("attempts", 0);
    }

    @Test
    void loweredLimitFailsPendingEventEvenDuringBackoff() {
        UUID jobId = seedPendingJob().jobId();
        jdbc.update(
            """
            UPDATE outbox_event SET attempts=2, generation=3, next_attempt_at=clock_timestamp()+interval '1 hour'
            WHERE processing_job_id=?
            """,
            jobId
        );
        OutboxRelayProbe.sweepWithoutPublishing(jdbc, txManager, 2);
        assertThat(
            jdbc.queryForMap(
                "SELECT state, last_error_code, generation FROM outbox_event WHERE processing_job_id=?",
                jobId
            )
        )
            .containsEntry("state", "FAILED")
            .containsEntry("last_error_code", "ATTEMPTS_EXHAUSTED")
            .containsEntry("generation", 4L);
    }

    @Test
    void uploadReplayConflictPaginationValidationAndRateLimitWorkEndToEnd() {
        var cand1 = registerAndSignIn("cand1", "CANDIDATE");
        var cand2 = registerAndSignIn("cand2", "CANDIDATE");
        var rec = registerAndSignIn("rec", "RECRUITER");

        // Guard ordering: Recruiter -> 403 ROLE_DENIED; Candidate without profile -> 409 INVALID_STATE.
        var recUpload = uploadMultipart(
            rec.token(),
            UUID.randomUUID(),
            curatedPdf,
            "a.pdf",
            UploadContentValidator.MEDIA_PDF,
            "true"
        );
        assertThat(recUpload.getStatusCode().value()).isEqualTo(403);
        assertThat(recUpload.getBody().get("errorCode").asText()).isEqualTo("ROLE_DENIED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM resume", Integer.class)).isZero();
        var noProfile = uploadMultipart(
            cand1.token(),
            UUID.randomUUID(),
            curatedPdf,
            "a.pdf",
            UploadContentValidator.MEDIA_PDF,
            "true"
        );
        assertThat(noProfile.getStatusCode().value()).isEqualTo(409);
        assertThat(noProfile.getBody().get("errorCode").asText()).isEqualTo("INVALID_STATE");

        createProfile(cand1, "Backend Intern");
        createProfile(cand2, "Other Candidate");

        // Initial curated PDF upload -> 202 Accepted, object stored under opaque UUID (never filename!).
        UUID key1 = UUID.randomUUID();
        var created = uploadMultipart(
            cand1.token(),
            key1,
            curatedPdf,
            "caller-secret-name.pdf",
            UploadContentValidator.MEDIA_PDF,
            "true"
        );
        assertThat(created.getStatusCode().value()).isEqualTo(202);
        UUID resume1Id = UUID.fromString(created.getBody().get("resumeId").asText());
        UUID job1Id = UUID.fromString(created.getBody().get("processingJobId").asText());
        UUID eventId = jdbc.queryForObject(
            """
            SELECT e.id FROM outbox_event e JOIN cv_screening_result s ON s.processing_job_id=e.processing_job_id
            WHERE e.processing_job_id=? AND e.state='PENDING' AND e.processing_version=1
                AND e.attempts=0 AND e.correlation_id=? AND e.payload_json->>'messageId'=e.id::text
            """,
            UUID.class,
            job1Id,
            UUID.fromString(created.getHeaders().getFirst("X-Correlation-Id"))
        );
        assertThat(created.getBody().get("byteSize").asInt()).isEqualTo(curatedPdf.length);
        assertThat(created.getBody().get("state").asText()).isEqualTo("PENDING");
        assertThat(created.getBody().toString()).doesNotContain("caller-secret-name");

        String storedObjectKey = jdbc.queryForObject(
            "SELECT object_key FROM resume WHERE id = ?",
            String.class,
            resume1Id
        );
        assertThat(storedObjectKey).startsWith("objects/");
        assertThat(storedObjectKey).doesNotContain("caller-secret-name");
        assertThat(objectStore.existsCommitted(storedObjectKey)).isTrue();

        // Idempotent replay with SAME key & SAME bytes (even different filename!) -> 200 OK with same IDs.
        var replay = uploadMultipart(
            cand1.token(),
            key1,
            curatedPdf,
            "renamed.pdf",
            UploadContentValidator.MEDIA_PDF,
            "true"
        );
        assertThat(replay.getStatusCode().value()).isEqualTo(200);
        assertThat(replay.getBody().get("resumeId").asText()).isEqualTo(resume1Id.toString());
        assertThat(replay.getBody().get("processingJobId").asText()).isEqualTo(job1Id.toString());
        assertThat(
            jdbc.queryForList("SELECT id FROM outbox_event WHERE processing_job_id=?", UUID.class, job1Id)
        ).containsExactly(eventId);

        // Same key with DIFFERENT curated bytes (DOCX) -> 409 INTENT_CONFLICT.
        var conflict = uploadMultipart(
            cand1.token(),
            key1,
            curatedDocx,
            "cv.docx",
            UploadContentValidator.MEDIA_DOCX,
            "true"
        );
        assertThat(conflict.getStatusCode().value()).isEqualTo(409);
        assertThat(conflict.getBody().get("errorCode").asText()).isEqualTo("INTENT_CONFLICT");

        // Note: cand1 now hit 3/min upload limit (created + replay + conflict = 3 requests) -> 4th gets 429 RATE_LIMITED!
        var limited = uploadMultipart(
            cand1.token(),
            UUID.randomUUID(),
            curatedDocx,
            "cv.docx",
            UploadContentValidator.MEDIA_DOCX,
            "true"
        );
        assertThat(limited.getStatusCode().value()).isEqualTo(429);
        assertThat(limited.getBody().get("errorCode").asText()).isEqualTo("RATE_LIMITED");
        assertThat(limited.getHeaders().getFirst("Retry-After")).isNotBlank();

        // Owner reads GET /resumes, GET /resumes/{id}, GET /processing-jobs/{jobId}; foreign candidate gets 404.
        var list = http.exchange(
            "/api/v1/resumes?limit=10",
            HttpMethod.GET,
            new HttpEntity<>(bearer(cand1.token())),
            JsonNode.class
        );
        assertThat(list.getStatusCode().value()).isEqualTo(200);
        assertThat(list.getBody().get("items")).hasSize(1);

        var detail = http.exchange(
            "/api/v1/resumes/" + resume1Id,
            HttpMethod.GET,
            new HttpEntity<>(bearer(cand1.token())),
            JsonNode.class
        );
        assertThat(detail.getStatusCode().value()).isEqualTo(200);
        var foreignDetail = http.exchange(
            "/api/v1/resumes/" + resume1Id,
            HttpMethod.GET,
            new HttpEntity<>(bearer(cand2.token())),
            JsonNode.class
        );
        assertThat(foreignDetail.getStatusCode().value()).isEqualTo(404);
        assertThat(foreignDetail.getBody().get("errorCode").asText()).isEqualTo("NOT_FOUND");

        var foreignDelete = http.exchange(
            "/api/v1/resumes/" + resume1Id,
            HttpMethod.DELETE,
            new HttpEntity<>(bearer(cand2.token())),
            JsonNode.class
        );
        assertThat(foreignDelete.getStatusCode().value()).isEqualTo(404);
        assertThat(foreignDelete.getBody().get("errorCode").asText()).isEqualTo("NOT_FOUND");
        assertThat(
            jdbc.queryForObject(
                "SELECT revoked_at IS NULL FROM resume WHERE id = ?",
                Boolean.class,
                resume1Id
            )
        ).isTrue();

        var proc = http.exchange(
            "/api/v1/processing-jobs/" + job1Id,
            HttpMethod.GET,
            new HttpEntity<>(bearer(cand1.token())),
            JsonNode.class
        );
        assertThat(proc.getStatusCode().value()).isEqualTo(200);
        assertThat(proc.getBody().get("state").asText()).isEqualTo("PENDING");
        assertThat(proc.getBody().get("attemptCount").asInt()).isZero();

        // Negative media/tamper/empty checks on fresh candidate cand2 (with fresh rate-limit bucket).
        var wrongMime = uploadMultipart(
            cand2.token(),
            UUID.randomUUID(),
            "plain".getBytes(StandardCharsets.UTF_8),
            "bad.txt",
            "text/plain",
            "true"
        );
        assertThat(wrongMime.getStatusCode().value()).isEqualTo(415);
        assertThat(wrongMime.getBody().get("errorCode").asText()).isEqualTo("UNSUPPORTED_MEDIA");

        byte[] tamperedPdf = curatedPdf.clone();
        tamperedPdf[tamperedPdf.length - 10] ^= 0x01;
        var tamperedRes = uploadMultipart(
            cand2.token(),
            UUID.randomUUID(),
            tamperedPdf,
            "tampered.pdf",
            UploadContentValidator.MEDIA_PDF,
            "true"
        );
        assertThat(tamperedRes.getStatusCode().value()).isEqualTo(422);
        assertThat(tamperedRes.getBody().get("errorCode").asText()).isEqualTo("INVALID_VALUE");

        // Valid DOCX upload on cand2 -> 202.
        var docxRes = uploadMultipart(
            cand2.token(),
            UUID.randomUUID(),
            curatedDocx,
            "valid.docx",
            UploadContentValidator.MEDIA_DOCX,
            "true"
        );
        assertThat(docxRes.getStatusCode().value()).isEqualTo(202);
        assertThat(docxRes.getBody().get("mediaType").asText()).isEqualTo(UploadContentValidator.MEDIA_DOCX);
    }

    @Test
    void resumeDeletionEnforcesD2ProvenanceRevokedKey404AndAc18bRetryRecovery() throws Exception {
        var cand = registerAndSignIn("cand-d2", "CANDIDATE");
        var other = registerAndSignIn("other-d2", "CANDIDATE");
        UUID profileId = createProfile(cand, "D2 Candidate");

        UUID uploadKey = UUID.randomUUID();
        var uploaded = uploadMultipart(
            cand.token(),
            uploadKey,
            curatedPdf,
            "resume.pdf",
            UploadContentValidator.MEDIA_PDF,
            "true"
        );
        assertThat(uploaded.getStatusCode().value()).isEqualTo(202);
        UUID resumeId = UUID.fromString(uploaded.getBody().get("resumeId").asText());
        UUID jobId = UUID.fromString(uploaded.getBody().get("processingJobId").asText());
        assertThat(outboxCount(jobId)).isOne();
        String objectKey = jdbc.queryForObject(
            "SELECT object_key FROM resume WHERE id = ?",
            String.class,
            resumeId
        );

        // Seed a COMPLETED extraction + 1 EXTRACTION_ACCEPTED fact + 1 OWNER_AUTHORED fact to verify D2 split!
        jdbc.update(
            "UPDATE processing_job SET state = 'COMPLETED', updated_at = clock_timestamp() WHERE id = ?",
            jobId
        );
        jdbc.update(
            """
            INSERT INTO extraction(processing_job_id, source_revision, schema_version, prompt_version,
                                   model_version, taxonomy_version, payload_json)
            VALUES (?, 0, 'v1', 'v1', 'mock', 'v1', '{"suggestions":[{"evidence":[{"path":"p1","start":0,"end":4}]}]}'::jsonb)
            """,
            jobId
        );
        UUID cvFactId = UUID.randomUUID();
        UUID ownerFactId = UUID.randomUUID();
        jdbc.update(
            """
            INSERT INTO profile_fact(id, profile_id, extraction_id, fact_type, assertion_status, value, provenance_kind, evidence_path)
            VALUES (?, ?, ?, 'PROJECT', 'SUPPORTED', 'From CV', 'EXTRACTION_ACCEPTED', '/suggestions/0/evidence/0')
            """,
            cvFactId,
            profileId,
            jobId
        );
        jdbc.update(
            """
            INSERT INTO profile_fact(id, profile_id, extraction_id, fact_type, assertion_status, value, provenance_kind, evidence_path)
            VALUES (?, ?, NULL, 'PROJECT', 'SUPPORTED', 'Kept Independently', 'OWNER_AUTHORED', NULL)
            """,
            ownerFactId,
            profileId
        );

        // Request resume deletion -> 202 Accepted with PENDING receipt, no objectKey leaked in JSON.
        var del1 = http.exchange(
            "/api/v1/resumes/" + resumeId,
            HttpMethod.DELETE,
            new HttpEntity<>(bearer(cand.token())),
            JsonNode.class
        );
        assertThat(del1.getStatusCode().value()).isEqualTo(202);
        UUID cleanupId = UUID.fromString(del1.getBody().get("cleanupId").asText());
        assertThat(del1.getBody().get("state").asText()).isEqualTo("PENDING");
        assertThat(del1.getBody().toString()).doesNotContain(objectKey);

        // Immediately after 202: resume read & upload-key replay return 404 NOT_FOUND; D2 removed CV fact & kept OWNER fact!
        assertThat(
            http
                .exchange(
                    "/api/v1/resumes/" + resumeId,
                    HttpMethod.GET,
                    new HttpEntity<>(bearer(cand.token())),
                    JsonNode.class
                )
                .getStatusCode()
                .value()
        ).isEqualTo(404);
        assertThat(
            uploadMultipart(
                cand.token(),
                uploadKey,
                curatedPdf,
                "resume.pdf",
                UploadContentValidator.MEDIA_PDF,
                "true"
            )
                .getStatusCode()
                .value()
        ).isEqualTo(404);
        var remainingFacts = jdbc.queryForList(
            "SELECT id FROM profile_fact WHERE profile_id = ?",
            UUID.class,
            profileId
        );
        assertThat(remainingFacts).containsExactly(ownerFactId);

        // Simulate AC-18b failure: point objectKeys to a malformed key that fails deleteCommitted, run processor -> FAILED preserving DERIVED=DONE & PROJECTIONS=DONE!
        jdbc.update(
            """
            UPDATE cleanup
            SET step_receipts = jsonb_set(step_receipts, '{objectKeys}', '["../invalid-locator"]'::jsonb)
            WHERE id = ?
            """,
            cleanupId
        );
        assertThat(cleanupProcessor.processCleanup(cleanupId, true)).isFalse();
        var failedReplay = http.exchange(
            "/api/v1/resumes/" + resumeId,
            HttpMethod.DELETE,
            new HttpEntity<>(bearer(cand.token())),
            JsonNode.class
        );
        assertThat(failedReplay.getStatusCode().value()).isEqualTo(202);
        assertThat(failedReplay.getBody().get("state").asText()).isEqualTo("FAILED");
        assertThat(stepStatus(failedReplay.getBody(), "PROJECTIONS")).isEqualTo("DONE");
        assertThat(stepStatus(failedReplay.getBody(), "DERIVED")).isEqualTo("DONE");
        assertThat(stepStatus(failedReplay.getBody(), "SOURCE")).isEqualTo("FAILED");

        // Restore valid objectKey and retry -> physical file deleted, anchor purged, receipt COMPLETED!
        jdbc.update(
            """
            UPDATE cleanup
            SET step_receipts = jsonb_set(step_receipts, '{objectKeys}', to_jsonb(ARRAY[?::text]))
            WHERE id = ?
            """,
            objectKey,
            cleanupId
        );
        assertThat(cleanupProcessor.processCleanup(cleanupId, true)).isTrue();
        assertThat(objectStore.existsCommitted(objectKey)).isFalse();
        assertThat(
            jdbc.queryForObject("SELECT count(*) FROM resume WHERE id = ?", Integer.class, resumeId)
        ).isZero();
        assertThat(outboxCount(jobId)).isZero();

        // Replay DELETE after purge -> 200 OK COMPLETED; foreign candidate lookup -> 404; paired TargetFilter works; unpaired -> 422.
        var doneReplay = http.exchange(
            "/api/v1/resumes/" + resumeId,
            HttpMethod.DELETE,
            new HttpEntity<>(bearer(cand.token())),
            JsonNode.class
        );
        assertThat(doneReplay.getStatusCode().value()).isEqualTo(200);
        assertThat(doneReplay.getBody().get("state").asText()).isEqualTo("COMPLETED");
        assertThat(doneReplay.getBody().get("completedAt").asText()).isNotBlank();

        assertThat(
            http
                .exchange(
                    "/api/v1/cleanups/" + cleanupId,
                    HttpMethod.GET,
                    new HttpEntity<>(bearer(other.token())),
                    JsonNode.class
                )
                .getStatusCode()
                .value()
        ).isEqualTo(404);
        var filtered = http.exchange(
            "/api/v1/cleanups?targetScope=RESUME&targetId=" + resumeId,
            HttpMethod.GET,
            new HttpEntity<>(bearer(cand.token())),
            JsonNode.class
        );
        assertThat(filtered.getStatusCode().value()).isEqualTo(200);
        assertThat(filtered.getBody().get("items")).hasSize(1);
        var unpaired = http.exchange(
            "/api/v1/cleanups?targetScope=RESUME",
            HttpMethod.GET,
            new HttpEntity<>(bearer(cand.token())),
            JsonNode.class
        );
        assertThat(unpaired.getStatusCode().value()).isEqualTo(422);
    }

    @Test
    void profileDeletionEnforcesD1FreezeXProfileIdBindingAndJournalCrashRecovery() throws Exception {
        var cand = registerAndSignIn("cand-d1", "CANDIDATE");
        var rec = registerAndSignIn("rec-d1", "RECRUITER");
        var adm = registerAndSignIn("adm-d1", "ADMIN");
        UUID profile1Id = createProfile(cand, "Original Profile");

        // Upload a resume under profile1.
        var uploaded = uploadMultipart(
            cand.token(),
            UUID.randomUUID(),
            curatedPdf,
            "p1.pdf",
            UploadContentValidator.MEDIA_PDF,
            "true"
        );
        assertThat(uploaded.getStatusCode().value()).isEqualTo(202);
        UUID resumeId = UUID.fromString(uploaded.getBody().get("resumeId").asText());
        String objectKey = jdbc.queryForObject(
            "SELECT object_key FROM resume WHERE id = ?",
            String.class,
            resumeId
        );

        // Create published job & candidate application so we verify D1 immediate freeze and post-purge history!
        var coRes = http.exchange(
            "/api/v1/companies",
            HttpMethod.POST,
            new HttpEntity<>(Map.of("name", "Acme Labs", "description", "Synthetic"), bearer(rec.token())),
            JsonNode.class
        );
        UUID companyId = UUID.fromString(coRes.getBody().get("companyId").asText());
        var jobRes = http.exchange(
            "/api/v1/companies/" + companyId + "/jobs",
            HttpMethod.POST,
            new HttpEntity<>(
                Map.of(
                    "title",
                    "Java Intern",
                    "description",
                    "Desc",
                    "requirementsText",
                    "Java",
                    "requirements",
                    List.of(),
                    "location",
                    "HCMC",
                    "employmentType",
                    "INTERN",
                    "experienceBand",
                    "ENTRY"
                ),
                bearer(rec.token())
            ),
            JsonNode.class
        );
        UUID jobId = UUID.fromString(jobRes.getBody().get("jobId").asText());
        http.exchange(
            "/api/v1/admin/jobs/" + jobId + "/clearance",
            HttpMethod.POST,
            new HttpEntity<>(
                Map.of("expectedRevision", 0, "contentRevision", 1, "reasonCode", "CONTENT_REVIEW_CLEARED"),
                bearer(adm.token())
            ),
            JsonNode.class
        );
        http.exchange(
            "/api/v1/companies/" + companyId + "/jobs/" + jobId + "/publish",
            HttpMethod.POST,
            new HttpEntity<>(Map.of("expectedRevision", 1), bearer(rec.token())),
            JsonNode.class
        );

        HttpHeaders applyHeaders = bearer(cand.token());
        applyHeaders.set("Idempotency-Key", UUID.randomUUID().toString());
        var appRes = http.exchange(
            "/api/v1/jobs/" + jobId + "/applications",
            HttpMethod.POST,
            new HttpEntity<>(Map.of("contentRevision", 1), applyHeaders),
            JsonNode.class
        );
        assertThat(appRes.getStatusCode().value()).isEqualTo(201);
        UUID appId = UUID.fromString(appRes.getBody().get("applicationId").asText());

        // Missing X-Profile-Id -> 400 INVALID_REQUEST.
        assertThat(
            http
                .exchange(
                    "/api/v1/profile",
                    HttpMethod.DELETE,
                    new HttpEntity<>(bearer(cand.token())),
                    JsonNode.class
                )
                .getStatusCode()
                .value()
        ).isEqualTo(400);

        // Request profile deletion with exact X-Profile-Id -> 202 Accepted.
        HttpHeaders delHeaders = bearer(cand.token());
        delHeaders.set("X-Profile-Id", profile1Id.toString());
        var delRes = http.exchange(
            "/api/v1/profile",
            HttpMethod.DELETE,
            new HttpEntity<>(delHeaders),
            JsonNode.class
        );
        assertThat(delRes.getStatusCode().value()).isEqualTo(202);
        UUID cleanupId = UUID.fromString(delRes.getBody().get("cleanupId").asText());

        // Immediately before physical purge:
        // 1. Recruiter stage move returns 409 APPLICATION_HISTORY_FROZEN (D1).
        var stageFrozen = http.exchange(
            "/api/v1/companies/" + companyId + "/applications/" + appId + "/stages",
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
                bearer(rec.token())
            ),
            JsonNode.class
        );
        assertThat(stageFrozen.getStatusCode().value()).isEqualTo(409);
        assertThat(stageFrozen.getBody().get("errorCode").asText()).isEqualTo("APPLICATION_HISTORY_FROZEN");

        UUID processingId = UUID.fromString(uploaded.getBody().get("processingJobId").asText());
        assertThat(outboxCount(processingId)).isOne();

        // 2. Profile recreation is blocked while profile cleanup is PENDING (409 INVALID_STATE).
        var blockedRecreate = http.exchange(
            "/api/v1/profile",
            HttpMethod.POST,
            new HttpEntity<>(Map.of("headline", "Too Early", "syntheticFixture", true), bearer(cand.token())),
            JsonNode.class
        );
        assertThat(blockedRecreate.getStatusCode().value()).isEqualTo(409);

        // Run cleanup processor to completion -> object deleted, profile purged, application detached under D1.
        assertThat(cleanupProcessor.processCleanup(cleanupId, true)).isTrue();
        assertThat(outboxCount(processingId)).isZero();
        assertThat(objectStore.existsCommitted(objectKey)).isFalse();
        assertThat(
            jdbc.queryForObject("SELECT count(*) FROM profile WHERE id = ?", Integer.class, profile1Id)
        ).isZero();
        assertThat(
            jdbc.queryForObject(
                "SELECT profile_id IS NULL AND submission_intent_digest IS NULL AND subject_revoked FROM application WHERE id = ?",
                Boolean.class,
                appId
            )
        ).isTrue();

        // Candidate creates replacement profile P2 (fresh UUID!).
        UUID profile2Id = createProfile(cand, "Replacement Profile");
        assertThat(profile2Id).isNotEqualTo(profile1Id);

        // Late retry of DELETE /profile with OLD X-Profile-Id: profile1Id returns 200 COMPLETED and does NOT delete profile2!
        var lateRetry = http.exchange(
            "/api/v1/profile",
            HttpMethod.DELETE,
            new HttpEntity<>(delHeaders),
            JsonNode.class
        );
        assertThat(lateRetry.getStatusCode().value()).isEqualTo(200);
        assertThat(lateRetry.getBody().get("cleanupId").asText()).isEqualTo(cleanupId.toString());
        assertThat(
            jdbc.queryForObject(
                "SELECT revoked_at IS NULL FROM profile WHERE id = ?",
                Boolean.class,
                profile2Id
            )
        ).isTrue();

        // Journal crash-after-append recovery & tamper fail-closed readiness test:
        // Simulate durable append for profile2 followed by SQL rollback!
        try {
            new TransactionTemplate(txManager).executeWithoutResult(status -> {
                journal.appendAndAdvanceCursor(
                    RevocationJournal.ActionType.DELETE_PROFILE,
                    RevocationJournal.TargetScope.PROFILE,
                    profile2Id,
                    profile2Id.toString(),
                    Instant.now(),
                    cand.accountId()
                );
                status.setRollbackOnly();
            });
        } catch (RuntimeException ignored) {}
        // Readiness MUST close (503) immediately after rollback-after-append!
        assertThat(http.getForEntity("/api/v1/ready", JsonNode.class).getStatusCode().value()).isEqualTo(503);

        // Reconcile replays the durable tombstone into PostgreSQL, revoking profile2 and restoring readiness!
        assertThat(journal.verifyAndReconcile()).isTrue();
        assertThat(
            jdbc.queryForObject(
                "SELECT revoked_at IS NOT NULL FROM profile WHERE id = ?",
                Boolean.class,
                profile2Id
            )
        ).isTrue();
        assertThat(http.getForEntity("/api/v1/ready", JsonNode.class).getStatusCode().value()).isEqualTo(200);

        // Tampering 1 byte in journal file MUST fail verification and close /api/v1/ready (503)!
        String raw = Files.readString(journal.journalPath(), StandardCharsets.UTF_8);
        String tampered = (raw.startsWith("0") ? "1" : "0") + raw.substring(1);
        Files.writeString(journal.journalPath(), tampered, StandardCharsets.UTF_8);
        assertThat(journal.verifyAndReconcile()).isFalse();
        assertThat(http.getForEntity("/api/v1/ready", JsonNode.class).getStatusCode().value()).isEqualTo(503);
    }

    @Test
    void concurrentJournalOverlappingCleanupsPaginationOversizeBackpressureAndReaperWork() throws Exception {
        var cand4 = registerAndSignIn("cand4", "CANDIDATE");
        var cand5 = registerAndSignIn("cand5", "CANDIDATE");
        UUID profile4Id = createProfile(cand4, "Pagination & Overlap");
        createProfile(cand5, "Bounds & Oversize");

        // 1. Empty 0-byte upload -> 422 INVALID_VALUE; >10 MiB upload -> 413 OVERSIZED (LOW-7).
        var emptyRes = uploadMultipart(
            cand5.token(),
            UUID.randomUUID(),
            new byte[0],
            "empty.pdf",
            UploadContentValidator.MEDIA_PDF,
            "true"
        );
        assertThat(emptyRes.getStatusCode().value()).isEqualTo(422);
        assertThat(emptyRes.getBody().get("errorCode").asText()).isEqualTo("INVALID_VALUE");

        byte[] oversized = new byte[10_485_761];
        oversized[0] = '%';
        oversized[1] = 'P';
        oversized[2] = 'D';
        oversized[3] = 'F';
        oversized[4] = '-';
        var oversizedRes = uploadMultipart(
            cand5.token(),
            UUID.randomUUID(),
            oversized,
            "huge.pdf",
            UploadContentValidator.MEDIA_PDF,
            "true"
        );
        assertThat(oversizedRes.getStatusCode().value()).isEqualTo(413);
        assertThat(oversizedRes.getBody().get("errorCode").asText()).isEqualTo("OVERSIZED");

        // 2. Upload 2 curated resumes on cand4 -> verify limit=1 pagination, limit=60 allowed (>50, MEDIUM-2), and invalid cursor -> 400!
        var up1 = uploadMultipart(
            cand4.token(),
            UUID.randomUUID(),
            curatedPdf,
            "r1.pdf",
            UploadContentValidator.MEDIA_PDF,
            "true"
        );
        assertThat(up1.getStatusCode().value()).isEqualTo(202);
        UUID r1 = UUID.fromString(up1.getBody().get("resumeId").asText());
        var up2 = uploadMultipart(
            cand4.token(),
            UUID.randomUUID(),
            curatedDocx,
            "r2.docx",
            UploadContentValidator.MEDIA_DOCX,
            "true"
        );
        assertThat(up2.getStatusCode().value()).isEqualTo(202);
        UUID r2 = UUID.fromString(up2.getBody().get("resumeId").asText());

        var page1 = http.exchange(
            "/api/v1/resumes?limit=1",
            HttpMethod.GET,
            new HttpEntity<>(bearer(cand4.token())),
            JsonNode.class
        );
        assertThat(page1.getStatusCode().value()).isEqualTo(200);
        assertThat(page1.getBody().get("items")).hasSize(1);
        assertThat(page1.getBody().get("page").get("hasMore").asBoolean()).isTrue();
        String rCursor = page1.getBody().get("page").get("nextCursor").asText();
        var page2 = http.exchange(
            "/api/v1/resumes?limit=1&cursor=" + rCursor,
            HttpMethod.GET,
            new HttpEntity<>(bearer(cand4.token())),
            JsonNode.class
        );
        assertThat(page2.getStatusCode().value()).isEqualTo(200);
        assertThat(page2.getBody().get("items")).hasSize(1);
        assertThat(page2.getBody().get("items").get(0).get("resumeId").asText()).isNotEqualTo(
            page1.getBody().get("items").get(0).get("resumeId").asText()
        );

        // limit=60 allowed per API-CONTRACT.md:17 (1..100); tampered cursor -> 400 INVALID_CURSOR.
        assertThat(
            http
                .exchange(
                    "/api/v1/resumes?limit=60",
                    HttpMethod.GET,
                    new HttpEntity<>(bearer(cand4.token())),
                    JsonNode.class
                )
                .getStatusCode()
                .value()
        ).isEqualTo(200);
        var tamperedResumeCursor = http.exchange(
            "/api/v1/resumes?limit=1&cursor=tampered.cursor",
            HttpMethod.GET,
            new HttpEntity<>(bearer(cand4.token())),
            JsonNode.class
        );
        assertThat(tamperedResumeCursor.getStatusCode().value()).isEqualTo(400);
        assertThat(tamperedResumeCursor.getBody().get("errorCode").asText()).isEqualTo("INVALID_CURSOR");

        // 3. Semaphore saturation -> 503 TEMPORARILY_UNAVAILABLE + Retry-After before multipart parsing (HIGH-3).
        for (int i = 0; i < 4; i++) {
            resumeService.acquireUploadSlot();
        }
        try {
            var saturated = uploadMultipart(
                cand4.token(),
                UUID.randomUUID(),
                curatedPdf,
                "r3.pdf",
                UploadContentValidator.MEDIA_PDF,
                "true"
            );
            assertThat(saturated.getStatusCode().value()).isEqualTo(503);
            assertThat(saturated.getBody().get("errorCode").asText()).isEqualTo("TEMPORARILY_UNAVAILABLE");
            assertThat(saturated.getHeaders().getFirst("Retry-After")).isEqualTo("5");
        } finally {
            for (int i = 0; i < 4; i++) {
                resumeService.releaseUploadSlot();
            }
        }

        // 4. Expired unattached staging file is reaped by reapExpiredStaging() (LOW-7).
        UUID orphanId = UUID.randomUUID();
        String orphanKey = "objects/" + orphanId;
        Path orphanPart = objectStore.stagedFilePath(orphanKey);
        Files.createDirectories(orphanPart.getParent());
        Files.writeString(orphanPart, "orphan");
        Files.setLastModifiedTime(
            orphanPart,
            java.nio.file.attribute.FileTime.from(Instant.now().minusSeconds(7200))
        );
        assertThat(resumeService.reapExpiredStaging()).isGreaterThanOrEqualTo(1);
        assertThat(Files.exists(orphanPart)).isFalse();

        // 5. Overlapping RESUME + PROFILE deletions -> parent PROFILE cleanup adopts child RESUME cleanup cleanly!
        var delR1 = http.exchange(
            "/api/v1/resumes/" + r1,
            HttpMethod.DELETE,
            new HttpEntity<>(bearer(cand4.token())),
            JsonNode.class
        );
        assertThat(delR1.getStatusCode().value()).isEqualTo(202);
        UUID r1CleanupId = UUID.fromString(delR1.getBody().get("cleanupId").asText());

        HttpHeaders delProfHeaders = bearer(cand4.token());
        delProfHeaders.set("X-Profile-Id", profile4Id.toString());
        var delProf = http.exchange(
            "/api/v1/profile",
            HttpMethod.DELETE,
            new HttpEntity<>(delProfHeaders),
            JsonNode.class
        );
        assertThat(delProf.getStatusCode().value()).isEqualTo(202);
        UUID profCleanupId = UUID.fromString(delProf.getBody().get("cleanupId").asText());

        // Cleanup pagination: limit=1, ORDER BY id ASC, limit=60 allowed, invalid cursor -> 400.
        var cPage1 = http.exchange(
            "/api/v1/cleanups?limit=1",
            HttpMethod.GET,
            new HttpEntity<>(bearer(cand4.token())),
            JsonNode.class
        );
        assertThat(cPage1.getStatusCode().value()).isEqualTo(200);
        assertThat(cPage1.getBody().get("items")).hasSize(1);
        assertThat(cPage1.getBody().get("page").get("hasMore").asBoolean()).isTrue();
        String cCursor = cPage1.getBody().get("page").get("nextCursor").asText();
        var cPage2 = http.exchange(
            "/api/v1/cleanups?limit=1&cursor=" + cCursor,
            HttpMethod.GET,
            new HttpEntity<>(bearer(cand4.token())),
            JsonNode.class
        );
        assertThat(cPage2.getStatusCode().value()).isEqualTo(200);
        assertThat(cPage2.getBody().get("items")).hasSize(1);
        assertThat(cPage1.getBody().get("items").get(0).get("cleanupId").asText()).isLessThan(
            cPage2.getBody().get("items").get(0).get("cleanupId").asText()
        );
        assertThat(
            http
                .exchange(
                    "/api/v1/cleanups?limit=60",
                    HttpMethod.GET,
                    new HttpEntity<>(bearer(cand4.token())),
                    JsonNode.class
                )
                .getStatusCode()
                .value()
        ).isEqualTo(200);
        var badCleanupCursor = http.exchange(
            "/api/v1/cleanups?limit=1&cursor=bad.cursor",
            HttpMethod.GET,
            new HttpEntity<>(bearer(cand4.token())),
            JsonNode.class
        );
        assertThat(badCleanupCursor.getStatusCode().value()).isEqualTo(400);
        assertThat(badCleanupCursor.getBody().get("errorCode").asText()).isEqualTo("INVALID_CURSOR");

        // Execute parent PROFILE cleanup -> completes BOTH parent PROFILE and child RESUME cleanups cleanly!
        assertThat(cleanupProcessor.processCleanup(profCleanupId, true)).isTrue();
        assertThat(
            jdbc.queryForObject("SELECT count(*) FROM resume WHERE id IN (?, ?)", Integer.class, r1, r2)
        ).isZero();
        assertThat(
            jdbc.queryForObject("SELECT count(*) FROM profile WHERE id = ?", Integer.class, profile4Id)
        ).isZero();
        assertThat(
            jdbc.queryForObject("SELECT state FROM cleanup WHERE id = ?", String.class, r1CleanupId)
        ).isEqualTo("COMPLETED");
        assertThat(
            jdbc.queryForObject("SELECT state FROM cleanup WHERE id = ?", String.class, profCleanupId)
        ).isEqualTo("COMPLETED");

        // 6. Concurrent LocalRevocationJournal commits stay READY without bricking /ready (CRITICAL-1)!
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var latch = new java.util.concurrent.CountDownLatch(1);
            var f1 = pool.submit(() -> {
                latch.await();
                return new TransactionTemplate(txManager).execute(s ->
                    journal.appendAndAdvanceCursor(
                        RevocationJournal.ActionType.OPT_OUT_PROFILE,
                        RevocationJournal.TargetScope.PROFILE,
                        UUID.randomUUID(),
                        "rev:1",
                        Instant.now(),
                        cand4.accountId()
                    )
                );
            });
            var f2 = pool.submit(() -> {
                latch.await();
                return new TransactionTemplate(txManager).execute(s ->
                    journal.appendAndAdvanceCursor(
                        RevocationJournal.ActionType.OPT_OUT_PROFILE,
                        RevocationJournal.TargetScope.PROFILE,
                        UUID.randomUUID(),
                        "rev:2",
                        Instant.now(),
                        cand5.accountId()
                    )
                );
            });
            latch.countDown();
            var res1 = f1.get();
            var res2 = f2.get();
            assertThat(List.of(res1.sequence(), res2.sequence())).containsExactlyInAnyOrder(3L, 4L);
            assertThat(http.getForEntity("/api/v1/ready", JsonNode.class).getStatusCode().value()).isEqualTo(
                200
            );

            // Rollback under contention: Tx A rolls back after append while Tx B waits -> Tx B MUST fail closed without forking chain!
            var enteredTxA = new java.util.concurrent.CountDownLatch(1);
            var releaseTxA = new java.util.concurrent.CountDownLatch(1);
            var txA = pool.submit(() -> {
                new TransactionTemplate(txManager).executeWithoutResult(status -> {
                    journal.appendAndAdvanceCursor(
                        RevocationJournal.ActionType.OPT_OUT_PROFILE,
                        RevocationJournal.TargetScope.PROFILE,
                        UUID.randomUUID(),
                        "rev:rollback",
                        Instant.now(),
                        cand4.accountId()
                    );
                    enteredTxA.countDown();
                    try {
                        releaseTxA.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    status.setRollbackOnly();
                });
            });
            enteredTxA.await();
            var txB = pool.submit(() -> {
                try {
                    new TransactionTemplate(txManager).executeWithoutResult(status ->
                        journal.appendAndAdvanceCursor(
                            RevocationJournal.ActionType.OPT_OUT_PROFILE,
                            RevocationJournal.TargetScope.PROFILE,
                            UUID.randomUUID(),
                            "rev:after-rollback",
                            Instant.now(),
                            cand5.accountId()
                        )
                    );
                    return false;
                } catch (RuntimeException expectedFailClosed) {
                    return true;
                }
            });
            Thread.sleep(150);
            releaseTxA.countDown();
            txA.get();
            assertThat(txB.get()).isTrue();
            // Readiness closed until reconciled, and journal file is NOT forked so verifyAndReconcile() succeeds cleanly!
            assertThat(http.getForEntity("/api/v1/ready", JsonNode.class).getStatusCode().value()).isEqualTo(
                503
            );
            assertThat(journal.verifyAndReconcile()).isTrue();
            assertThat(http.getForEntity("/api/v1/ready", JsonNode.class).getStatusCode().value()).isEqualTo(
                200
            );
        } finally {
            pool.shutdownNow();
        }
    }

    private static String stepStatus(JsonNode receipt, String stepName) {
        for (JsonNode step : receipt.get("steps")) {
            if (stepName.equals(step.get("name").asText())) {
                return step.get("status").asText();
            }
        }
        return null;
    }
}
