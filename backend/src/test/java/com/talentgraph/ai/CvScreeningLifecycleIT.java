package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import com.talentgraph.ai.profiles.CleanupProcessor;
import com.talentgraph.ai.resumes.UploadContentValidator;
import com.talentgraph.ai.shared.ports.RevocationJournal;
import com.talentgraph.ai.shared.revocation.LocalRevocationJournal;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

@Tag("postgres-it")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
class CvScreeningLifecycleIT {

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
        registry.add("app.rate-limits.upload-per-minute", () -> "6");
    }

    @Autowired
    TestRestTemplate http;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager txManager;

    @Autowired
    LocalRevocationJournal journal;

    @Autowired
    CleanupProcessor cleanupProcessor;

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
        headers.set("Idempotency-Key", idempotencyKey.toString());
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("syntheticFixture", syntheticFixture);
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
    void uploadCreatesPendingScreeningAndResumeDeletionClearsFlagsAndDuplicateRefs() {
        SignedInUser cand = registerAndSignIn("cand-scr", "CANDIDATE");
        UUID profileId = createProfile(cand, "Screening Candidate");

        var up1 = uploadMultipart(
            cand.token(),
            UUID.randomUUID(),
            curatedPdf,
            "cv-one.pdf",
            UploadContentValidator.MEDIA_PDF,
            "true"
        );
        assertThat(up1.getStatusCode().value()).isEqualTo(202);
        UUID resume1 = UUID.fromString(up1.getBody().get("resumeId").asText());
        UUID job1 = UUID.fromString(up1.getBody().get("processingJobId").asText());
        assertThat(
            jdbc.queryForObject(
                "SELECT screening_status FROM cv_screening_result WHERE processing_job_id = ?",
                String.class,
                job1
            )
        ).isEqualTo("PENDING_SCREENING");

        // Flip both flags TRUE before DELETE to prove cancelActiveJobs clears them (non-tautological).
        jdbc.update(
            """
            UPDATE cv_screening_result
            SET screening_status = 'VALID', stage2_eligible = TRUE, human_review_required = TRUE,
                updated_at = clock_timestamp()
            WHERE processing_job_id = ?
            """,
            job1
        );
        assertThat(
            jdbc.queryForObject(
                "SELECT stage2_eligible AND human_review_required FROM cv_screening_result WHERE processing_job_id = ?",
                Boolean.class,
                job1
            )
        ).isTrue();

        var up2 = uploadMultipart(
            cand.token(),
            UUID.randomUUID(),
            curatedDocx,
            "cv-two.docx",
            UploadContentValidator.MEDIA_DOCX,
            "true"
        );
        assertThat(up2.getStatusCode().value()).isEqualTo(202);
        UUID job2 = UUID.fromString(up2.getBody().get("processingJobId").asText());

        jdbc.update(
            """
            UPDATE cv_screening_result
            SET screening_status = 'DUPLICATE', duplicate_of_resume_id = ?, updated_at = clock_timestamp()
            WHERE processing_job_id = ?
            """,
            resume1,
            job2
        );

        var delResp = http.exchange(
            "/api/v1/resumes/" + resume1,
            HttpMethod.DELETE,
            new HttpEntity<>(bearer(cand.token())),
            JsonNode.class
        );
        assertThat(delResp.getStatusCode().value()).isEqualTo(202);
        assertThat(
            jdbc.queryForObject(
                "SELECT stage2_eligible OR human_review_required FROM cv_screening_result WHERE processing_job_id = ?",
                Boolean.class,
                job1
            )
        ).isFalse();

        UUID cleanupId = UUID.fromString(delResp.getBody().get("cleanupId").asText());
        assertThat(cleanupProcessor.processCleanup(cleanupId, true)).isTrue();

        assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM cv_screening_result WHERE resume_id = ?",
                Integer.class,
                resume1
            )
        ).isZero();
        assertThat(
            jdbc.queryForObject("SELECT count(*) FROM resume WHERE id = ?", Integer.class, resume1)
        ).isZero();
        assertThat(
            jdbc.queryForObject(
                "SELECT duplicate_of_resume_id FROM cv_screening_result WHERE processing_job_id = ?",
                UUID.class,
                job2
            )
        ).isNull();
        assertThat(profileId).isNotNull();
    }

    @Test
    void profileCleanupWithCrossResumeDuplicatesAndJournalReplayClearsScreeningFlags() {
        // 1. Multi-resume PROFILE cleanup with cross-resume duplicate_of_resume_id + extraction + profile_fact (HIGH-1).
        SignedInUser cand1 = registerAndSignIn("cand-profdup", "CANDIDATE");
        UUID profile1 = createProfile(cand1, "Multi-Resume Candidate");

        var u1 = uploadMultipart(
            cand1.token(),
            UUID.randomUUID(),
            curatedPdf,
            "r1.pdf",
            UploadContentValidator.MEDIA_PDF,
            "true"
        );
        var u2 = uploadMultipart(
            cand1.token(),
            UUID.randomUUID(),
            curatedDocx,
            "r2.docx",
            UploadContentValidator.MEDIA_DOCX,
            "true"
        );
        assertThat(u1.getStatusCode().value()).isEqualTo(202);
        assertThat(u2.getStatusCode().value()).isEqualTo(202);
        UUID r1 = UUID.fromString(u1.getBody().get("resumeId").asText());
        UUID j1 = UUID.fromString(u1.getBody().get("processingJobId").asText());
        UUID r2 = UUID.fromString(u2.getBody().get("resumeId").asText());
        UUID j2 = UUID.fromString(u2.getBody().get("processingJobId").asText());

        UUID targetR = r1.compareTo(r2) < 0 ? r1 : r2;
        UUID dupJob = r1.compareTo(r2) < 0 ? j2 : j1;
        UUID validJob = r1.compareTo(r2) < 0 ? j1 : j2;
        jdbc.update(
            """
            UPDATE cv_screening_result
            SET screening_status = 'VALID', stage2_eligible = TRUE, human_review_required = TRUE,
                updated_at = clock_timestamp()
            WHERE processing_job_id = ?
            """,
            validJob
        );
        jdbc.update(
            """
            UPDATE cv_screening_result
            SET screening_status = 'DUPLICATE', duplicate_of_resume_id = ?, updated_at = clock_timestamp()
            WHERE processing_job_id = ?
            """,
            targetR,
            dupJob
        );
        jdbc.update(
            "UPDATE processing_job SET state = 'COMPLETED', updated_at = clock_timestamp() WHERE id IN (?, ?)",
            j1,
            j2
        );
        jdbc.update(
            """
            INSERT INTO extraction(processing_job_id, source_revision, schema_version, prompt_version,
                                   model_version, taxonomy_version, payload_json)
            VALUES (?, 0, 'v1', 'v1', 'mock', 'v1', '{"suggestions":[{"evidence":[{"path":"p1","start":0,"end":4}]}]}'::jsonb)
            """,
            validJob
        );
        jdbc.update(
            """
            INSERT INTO profile_fact(id, profile_id, extraction_id, fact_type, assertion_status, value, provenance_kind, evidence_path)
            VALUES (?, ?, ?, 'PROJECT', 'SUPPORTED', 'From CV', 'EXTRACTION_ACCEPTED', '/suggestions/0/evidence/0')
            """,
            UUID.randomUUID(),
            profile1,
            validJob
        );

        HttpHeaders delProfileHeaders = bearer(cand1.token());
        delProfileHeaders.set("X-Profile-Id", profile1.toString());
        var delProf = http.exchange(
            "/api/v1/profile",
            HttpMethod.DELETE,
            new HttpEntity<>(delProfileHeaders),
            JsonNode.class
        );
        assertThat(delProf.getStatusCode().value()).isEqualTo(202);
        assertThat(
            jdbc.queryForObject(
                "SELECT stage2_eligible OR human_review_required FROM cv_screening_result WHERE processing_job_id = ?",
                Boolean.class,
                validJob
            )
        ).isFalse();

        UUID profCleanupId = UUID.fromString(delProf.getBody().get("cleanupId").asText());
        assertThat(cleanupProcessor.processCleanup(profCleanupId, true)).isTrue();
        assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM cv_screening_result WHERE profile_id = ?",
                Integer.class,
                profile1
            )
        ).isZero();
        assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM extraction WHERE processing_job_id IN (?, ?)",
                Integer.class,
                j1,
                j2
            )
        ).isZero();
        assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM processing_job WHERE id IN (?, ?)",
                Integer.class,
                j1,
                j2
            )
        ).isZero();
        assertThat(
            jdbc.queryForObject("SELECT count(*) FROM resume WHERE profile_id = ?", Integer.class, profile1)
        ).isZero();

        // 2. Crash-recovery replay of LocalRevocationJournal for DELETE_RESUME and DELETE_PROFILE clears screening flags (MEDIUM-2).
        SignedInUser cand2 = registerAndSignIn("cand-jnl", "CANDIDATE");
        UUID profile2 = createProfile(cand2, "Journal Replay Candidate");
        var jUp1 = uploadMultipart(
            cand2.token(),
            UUID.randomUUID(),
            curatedPdf,
            "j1.pdf",
            UploadContentValidator.MEDIA_PDF,
            "true"
        );
        var jUp2 = uploadMultipart(
            cand2.token(),
            UUID.randomUUID(),
            curatedDocx,
            "j2.docx",
            UploadContentValidator.MEDIA_DOCX,
            "true"
        );
        UUID jr1 = UUID.fromString(jUp1.getBody().get("resumeId").asText());
        UUID jj1 = UUID.fromString(jUp1.getBody().get("processingJobId").asText());
        UUID jj2 = UUID.fromString(jUp2.getBody().get("processingJobId").asText());

        jdbc.update(
            """
            UPDATE cv_screening_result
            SET screening_status = 'VALID', stage2_eligible = TRUE, human_review_required = TRUE,
                updated_at = clock_timestamp()
            WHERE processing_job_id IN (?, ?)
            """,
            jj1,
            jj2
        );

        new TransactionTemplate(txManager).executeWithoutResult(status -> {
            journal.appendAndAdvanceCursor(
                RevocationJournal.ActionType.DELETE_RESUME,
                RevocationJournal.TargetScope.RESUME,
                jr1,
                "rev:0",
                Instant.now(),
                cand2.accountId()
            );
            status.setRollbackOnly();
        });
        assertThat(
            jdbc.queryForObject(
                "SELECT stage2_eligible AND human_review_required FROM cv_screening_result WHERE processing_job_id = ?",
                Boolean.class,
                jj1
            )
        ).isTrue();
        assertThat(journal.verifyAndReconcile()).isTrue();
        assertThat(
            jdbc.queryForObject(
                "SELECT stage2_eligible OR human_review_required FROM cv_screening_result WHERE processing_job_id = ?",
                Boolean.class,
                jj1
            )
        ).isFalse();
        assertThat(
            jdbc.queryForObject(
                "SELECT stage2_eligible AND human_review_required FROM cv_screening_result WHERE processing_job_id = ?",
                Boolean.class,
                jj2
            )
        ).isTrue();

        new TransactionTemplate(txManager).executeWithoutResult(status -> {
            journal.appendAndAdvanceCursor(
                RevocationJournal.ActionType.DELETE_PROFILE,
                RevocationJournal.TargetScope.PROFILE,
                profile2,
                "rev:0",
                Instant.now(),
                cand2.accountId()
            );
            status.setRollbackOnly();
        });
        assertThat(journal.verifyAndReconcile()).isTrue();
        assertThat(
            jdbc.queryForObject(
                "SELECT stage2_eligible OR human_review_required FROM cv_screening_result WHERE processing_job_id = ?",
                Boolean.class,
                jj2
            )
        ).isFalse();
    }
}
