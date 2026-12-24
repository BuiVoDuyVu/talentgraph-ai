package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import com.talentgraph.ai.profiles.CleanupProcessor;
import com.talentgraph.ai.resumes.LocalPrivateObjectStore;
import com.talentgraph.ai.resumes.ProcessingJobWorker;
import com.talentgraph.ai.resumes.Stage2ExtractionHook;
import com.talentgraph.ai.resumes.parsing.SafeDocumentParser;
import com.talentgraph.ai.resumes.parsing.Stage1CvQualityGate;
import com.talentgraph.ai.resumes.parsing.Stage1ScreeningEvaluator;
import com.talentgraph.ai.shared.ports.AuditEventRecorder;
import com.talentgraph.ai.shared.ports.ScreeningAdminPort;
import com.talentgraph.ai.shared.revocation.LocalRevocationJournal;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

@Tag("postgres-it")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
class PersistentProcessingAndScreeningIT {

    private static final UUID LEGACY_JAVA_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");

    @TempDir
    static Path tempRoot;

    @DynamicPropertySource
    static void isolatedProps(DynamicPropertyRegistry registry) {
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
        registry.add("app.rate-limits.upload-per-minute", () -> "20");
    }

    @Autowired
    TestRestTemplate http;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ProcessingJobWorker worker;

    @Autowired
    ScreeningAdminPort screening;

    @Autowired
    TransactionTemplate appTransaction;

    @Autowired
    Stage2ExtractionHook stage2;

    @Autowired
    SafeDocumentParser parser;

    @Autowired
    LocalPrivateObjectStore objectStore;

    @Autowired
    LocalRevocationJournal journal;

    @Autowired
    CleanupProcessor cleanupProcessor;

    @Autowired
    AdminPopulationGuard adminGuard;

    @Autowired
    AuditEventRecorder auditRecorder;

    private byte[] curatedPdf;
    private byte[] curatedDocx;
    private byte[] curatedScanOnlyPdf;

    @BeforeEach
    void setUp() throws Exception {
        curatedPdf = new ClassPathResource(
            "fixtures/synthetic/synthetic-candidate-backend-intern.pdf"
        ).getContentAsByteArray();
        curatedDocx = new ClassPathResource(
            "fixtures/synthetic/synthetic-candidate-fullstack-intern.docx"
        ).getContentAsByteArray();
        curatedScanOnlyPdf = new ClassPathResource(
            "fixtures/synthetic/synthetic-candidate-scan-only.pdf"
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

    private SignedInUser signIn(String prefix, String role) {
        String login = (prefix + "-" + UUID.randomUUID().toString().substring(0, 8)).toLowerCase();
        String pw = "SyntheticPass#2026!";
        UUID accountId = adminGuard.provision(login, pw, role);
        HttpHeaders h = new HttpHeaders();
        h.set("Origin", "http://localhost:5173");
        var res = http.exchange(
            "/api/v1/auth/sessions",
            HttpMethod.POST,
            new HttpEntity<>(Map.of("login", login, "password", pw), h),
            JsonNode.class
        );
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        return new SignedInUser(accountId, res.getBody().get("accessToken").asText());
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(token);
        h.setContentType(MediaType.APPLICATION_JSON);
        return h;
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

    private ResponseEntity<JsonNode> upload(String token, byte[] bytes, String filename, String mediaType) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.set("Idempotency-Key", UUID.randomUUID().toString());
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

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void publishesEvidenceAndPreservesIndependentFactsAfterRevocation(boolean docx) {
        var owner = signIn("evidence", "CANDIDATE");
        createProfile(owner, "Synthetic evidence profile");
        var submitted = uploadEvidence(owner, docx);
        HttpEntity<Void> request = new HttpEntity<>(bearer(owner.token()));
        var extraction = processAndReadExtraction(submitted.extractionRoute(), request);
        assertMvpExtraction(extraction, submitted.jobId());
        assertOtherRolesDenied(submitted.extractionRoute());
        var indexes = writableSuggestions(extraction.path("suggestions"));
        int aliasIndex = assertCanonicalAlias(extraction.path("suggestions"), indexes, submitted);
        var accepted = saveSuggestion(extraction, aliasIndex, "ACCEPT_FROM_CV", request);
        assertThat(accepted.path("value").asText()).isEqualTo("REST API");
        assertThat(accepted.path("taxonomyVersion").asText()).isEqualTo("mvp-1");
        assertThat(accepted.path("canonicalSkillId").asText()).isEqualTo(
            extraction.path("suggestions").get(aliasIndex).path("canonicalSkillId").asText()
        );
        int independentIndex = indexes
            .stream()
            .filter(index -> index != aliasIndex)
            .findFirst()
            .orElseThrow();
        saveSuggestion(extraction, independentIndex, "KEEP_INDEPENDENTLY", request);
        assertCleanup(submitted.resumeRoute(), request);
    }

    @Test
    void leavesLegacyFactsJobRequirementsAndExtractionsIntactAfterNewExtraction() {
        var owner = signIn("taxonomy-upgrade", "CANDIDATE");
        UUID profileId = createProfile(owner, "Synthetic taxonomy upgrade profile");
        var legacy = uploadEvidence(owner, true);
        seedLegacyExtraction(legacy.jobId());
        UUID factId = seedLegacyFact(profileId);
        UUID jobId = seedLegacyRequirement();
        var before = legacySnapshot(legacy.jobId(), factId, jobId);

        var submitted = uploadEvidence(owner, false);
        var request = new HttpEntity<Void>(bearer(owner.token()));
        var extraction = processAndReadExtraction(submitted.extractionRoute(), request);

        assertMvpExtraction(extraction, submitted.jobId());
        assertThat(legacySnapshot(legacy.jobId(), factId, jobId)).isEqualTo(before);
        var prior = http.exchange(legacy.extractionRoute(), HttpMethod.GET, request, JsonNode.class);
        assertThat(prior.getStatusCode().value()).isEqualTo(200);
        assertThat(prior.getBody().path("taxonomyVersion").asText()).isEqualTo("demo-1");
    }

    private record UploadedEvidence(byte[] bytes, String mediaType, String resumeRoute, UUID jobId) {
        String extractionRoute() {
            return resumeRoute + "/extraction";
        }
    }

    private UploadedEvidence uploadEvidence(SignedInUser owner, boolean docx) {
        byte[] bytes = docx ? curatedDocx : curatedPdf;
        String mediaType = docx
            ? "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            : "application/pdf";
        var response = upload(owner.token(), bytes, docx ? "evidence.docx" : "evidence.pdf", mediaType);
        assertThat(response.getStatusCode().value()).isEqualTo(202);
        var body = response.getBody();
        return new UploadedEvidence(
            bytes,
            mediaType,
            "/api/v1/resumes/" + body.path("resumeId").asText(),
            UUID.fromString(body.path("processingJobId").asText())
        );
    }

    private void assertMvpExtraction(JsonNode extraction, UUID jobId) {
        assertThat(extraction.path("taxonomyVersion").asText()).isEqualTo("mvp-1");
        assertThat(
            jdbc.queryForObject(
                "SELECT taxonomy_version FROM extraction WHERE processing_job_id = ?",
                String.class,
                jobId
            )
        ).isEqualTo("mvp-1");
    }

    private int assertCanonicalAlias(JsonNode suggestions, List<Integer> indexes, UploadedEvidence upload) {
        int index = indexes
            .stream()
            .filter(i -> "REST APIs".equals(suggestions.get(i).path("originalTerm").asText()))
            .findFirst()
            .orElseThrow();
        var suggestion = suggestions.get(index);
        assertThat(suggestion.path("factType").asText()).isEqualTo("SKILL");
        assertThat(suggestion.path("ambiguityStatus").asText()).isEqualTo("MAPPED");
        assertThat(suggestion.path("taxonomyVersion").asText()).isEqualTo("mvp-1");
        assertThat(suggestion.path("value").asText()).isEqualTo("REST API");
        assertThat(suggestion.path("canonicalSkillId").asText()).isNotBlank();
        assertOriginalTermAtSpan(suggestion, upload);
        return index;
    }

    private void assertOriginalTermAtSpan(JsonNode suggestion, UploadedEvidence upload) {
        var parsed = parser.parseBytes(upload.bytes(), upload.mediaType());
        assertThat(parsed.success()).isTrue();
        var span = suggestion.at("/evidence/0");
        int start = span.path("start").asInt(-1);
        int end = span.path("end").asInt(-1);
        assertThat(span.path("path").asText()).isEqualTo("/text");
        assertThat(start).isNotNegative();
        assertThat(end).isGreaterThan(start).isLessThanOrEqualTo(parsed.codePointCount());
        assertThat(parsed.redactedWindow().intersectsMask(start, end)).isFalse();
        String source = parsed.normalizedText();
        String quote = source.substring(
            source.offsetByCodePoints(0, start),
            source.offsetByCodePoints(0, end)
        );
        assertThat(quote).contains(suggestion.path("originalTerm").asText());
    }

    private void seedLegacyExtraction(UUID jobId) {
        jdbc.update(
            "UPDATE processing_job SET state = 'COMPLETED', next_attempt_at = NULL WHERE id = ?",
            jobId
        );
        jdbc.update(
            """
            INSERT INTO extraction(processing_job_id, source_revision, schema_version, prompt_version,
                                   model_version, taxonomy_version, payload_json)
            SELECT pj.id, r.source_revision, 'extract-1', 'extract-prompt-1', 'mock', 'demo-1',
                jsonb_build_object(
                    'extractionId', pj.id, 'sourceRevision', r.source_revision, 'schemaVersion', 'extract-1',
                    'promptVersion', 'extract-prompt-1', 'modelVersion', 'mock', 'taxonomyVersion', 'demo-1',
                    'suggestions', '[]'::jsonb, 'unknownFields', '[]'::jsonb
                )
            FROM processing_job pj JOIN resume r ON r.id = pj.resume_id
            WHERE pj.id = ?
            """,
            jobId
        );
    }

    private UUID seedLegacyFact(UUID profileId) {
        UUID factId = UUID.randomUUID();
        jdbc.update(
            """
            INSERT INTO profile_fact(id, profile_id, fact_type, canonical_skill_id, taxonomy_version,
                                     assertion_status, value, provenance_kind)
            VALUES (?, ?, 'SKILL', ?, 'demo-1', 'SUPPORTED', 'java', 'OWNER_AUTHORED')
            """,
            factId,
            profileId,
            LEGACY_JAVA_ID
        );
        return factId;
    }

    private UUID seedLegacyRequirement() {
        UUID companyId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        jdbc.update(
            "INSERT INTO company(id, name, description) VALUES (?, 'Synthetic employer', 'Fixture')",
            companyId
        );
        jdbc.update(
            """
            INSERT INTO job(id, company_id, title, description, requirements_text,
                            requirements, location, employment_type, experience_band, state)
            VALUES (?, ?, 'Synthetic intern', 'Fixture', 'java',
                jsonb_build_array(jsonb_build_object(
                    'canonicalSkillId', ?::uuid, 'taxonomyVersion', 'demo-1', 'priority', 'REQUIRED'
                )), 'Remote', 'INTERN', 'ENTRY', 'DRAFT')
            """,
            jobId,
            companyId,
            LEGACY_JAVA_ID
        );
        return jobId;
    }

    private record LegacySnapshot(String extraction, String fact, String job) {}

    private LegacySnapshot legacySnapshot(UUID extractionId, UUID factId, UUID jobId) {
        String extraction = jdbc.queryForObject(
            "SELECT to_jsonb(e)::text FROM extraction e WHERE processing_job_id = ?",
            String.class,
            extractionId
        );
        String fact = jdbc.queryForObject(
            "SELECT to_jsonb(f)::text FROM profile_fact f WHERE id = ?",
            String.class,
            factId
        );
        String job = jdbc.queryForObject(
            "SELECT to_jsonb(j)::text FROM job j WHERE id = ?",
            String.class,
            jobId
        );
        return new LegacySnapshot(extraction, fact, job);
    }

    private JsonNode processAndReadExtraction(String extractionRoute, HttpEntity<Void> request) {
        assertThat(http.getForEntity(extractionRoute, JsonNode.class).getStatusCode().value()).isEqualTo(401);
        assertExtractionError(extractionRoute, request, 409, "EXTRACTION_PENDING");
        assertExtractionError(extractionRoute + "?extra=true", request, 400, "INVALID_REQUEST");
        var claim = worker.claimNextDueJob();
        assertThat(claim).isNotNull();
        assertExtractionError(extractionRoute, request, 409, "EXTRACTION_PENDING");
        assertThat(worker.executeClaimedJob(claim)).isEqualTo(ProcessingJobWorker.PublishStatus.PUBLISHED);
        var response = http.exchange(extractionRoute, HttpMethod.GET, request, JsonNode.class);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        return response.getBody();
    }

    private void assertExtractionError(
        String extractionRoute,
        HttpEntity<Void> request,
        int status,
        String errorCode
    ) {
        var response = http.exchange(extractionRoute, HttpMethod.GET, request, JsonNode.class);
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody().path("errorCode").asText()).isEqualTo(errorCode);
    }

    private List<Integer> writableSuggestions(JsonNode suggestions) {
        var writable = java.util.stream.IntStream.range(0, suggestions.size())
            .filter(
                i ->
                    !suggestions.get(i).path("factType").asText().equals("SKILL") ||
                    suggestions.get(i).hasNonNull("canonicalSkillId")
            )
            .boxed()
            .toList();
        assertThat(writable).hasSizeGreaterThanOrEqualTo(2);
        var suggestion = suggestions.get(writable.getFirst());
        assertThat(suggestion.at("/evidence/0/path").asText()).isEqualTo("/text");
        assertThat(suggestion.at("/evidence/0/end").asInt()).isGreaterThan(
            suggestion.at("/evidence/0/start").asInt()
        );
        return writable;
    }

    private void assertOtherRolesDenied(String extractionRoute) {
        for (String role : java.util.List.of("ADMIN", "RECRUITER", "CANDIDATE")) {
            var other = signIn("other", role);
            var request = new HttpEntity<Void>(bearer(other.token()));
            if (role.equals("CANDIDATE")) {
                assertExtractionError(extractionRoute, request, 409, "INVALID_STATE");
                createProfile(other, "Other synthetic profile");
            }
            assertThat(
                http
                    .exchange(extractionRoute, HttpMethod.GET, request, JsonNode.class)
                    .getStatusCode()
                    .value()
            ).isEqualTo(role.equals("CANDIDATE") ? 404 : 403);
        }
    }

    private JsonNode saveSuggestion(JsonNode extraction, int index, String action, HttpEntity<Void> request) {
        var profile = http.exchange("/api/v1/profile", HttpMethod.GET, request, JsonNode.class).getBody();
        var body = suggestionBody(extraction, index, action, profile.path("revision").asLong());
        var result = http.exchange(
            "/api/v1/profile/facts",
            HttpMethod.POST,
            new HttpEntity<>(body, request.getHeaders()),
            JsonNode.class
        );
        assertThat(result.getStatusCode().is2xxSuccessful())
            .as("%s returned %s", action, result.getBody().path("errorCode").asText())
            .isTrue();
        assertThat(result.getBody().at("/fact/provenanceKind").asText()).isEqualTo(
            action.equals("ACCEPT_FROM_CV") ? "EXTRACTION_ACCEPTED" : "OWNER_AUTHORED"
        );
        return result.getBody().path("fact");
    }

    private static Map<String, Object> suggestionBody(
        JsonNode extraction,
        int index,
        String action,
        long expectedRevision
    ) {
        var body = new java.util.HashMap<String, Object>();
        body.put("expectedRevision", expectedRevision);
        body.put("action", action);
        body.put("assertionStatus", "SUPPORTED");
        var selected = extraction.path("suggestions").get(index);
        for (String key : List.of("factType", "value", "canonicalSkillId", "taxonomyVersion"))
            if (selected.hasNonNull(key)) body.put(key, selected.get(key).asText());
        if (action.equals("ACCEPT_FROM_CV")) {
            body.put("extractionId", extraction.get("extractionId").asText());
            body.put("evidencePath", "/suggestions/" + index + "/evidence/0");
        }
        return body;
    }

    private void assertCleanup(String route, HttpEntity<Void> request) {
        var deletion = http.exchange(route, HttpMethod.DELETE, request, JsonNode.class);
        assertThat(deletion.getStatusCode().value()).isEqualTo(202);
        assertThat(
            http
                .exchange(route + "/extraction", HttpMethod.GET, request, JsonNode.class)
                .getStatusCode()
                .value()
        ).isEqualTo(404);
        var cleanupId = UUID.fromString(deletion.getBody().path("cleanupId").asText());
        assertThat(cleanupProcessor.processCleanup(cleanupId, true)).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM extraction", Integer.class)).isZero();
        assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM profile_fact WHERE provenance_kind='EXTRACTION_ACCEPTED'",
                Integer.class
            )
        ).isZero();
        assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM profile_fact WHERE provenance_kind='OWNER_AUTHORED'",
                Integer.class
            )
        ).isOne();
    }

    @Test
    void processesValidDuplicateScanOnlyAndCrossOwnerIsolationEndToEnd() {
        SignedInUser candA = signIn("tg25-a", "CANDIDATE");
        SignedInUser candB = signIn("tg25-b", "CANDIDATE");
        createProfile(candA, "Candidate A Backend Intern");
        createProfile(candB, "Candidate B Backend Intern");

        // 1. Candidate A uploads valid PDF -> PENDING_SCREENING -> worker runs -> COMPLETED + VALID.
        var up1 = upload(candA.token(), curatedPdf, "backend.pdf", "application/pdf");
        assertThat(up1.getStatusCode().value()).isEqualTo(202);
        assertThat(up1.getBody().get("state").asText()).isEqualTo("PENDING");
        assertThat(up1.getBody().get("screeningStatus").asText()).isEqualTo("PENDING_SCREENING");
        UUID resumeA1 = UUID.fromString(up1.getBody().get("resumeId").asText());

        assertThat(worker.pollOnce()).isEqualTo(1);

        var r1Get = http.exchange(
            "/api/v1/resumes/" + resumeA1,
            HttpMethod.GET,
            new HttpEntity<>(bearer(candA.token())),
            JsonNode.class
        );
        assertThat(r1Get.getStatusCode().value()).isEqualTo(200);
        assertThat(r1Get.getBody().get("state").asText()).isEqualTo("COMPLETED");
        assertThat(r1Get.getBody().get("screeningStatus").asText()).isEqualTo("VALID");

        var s1Get = http.exchange(
            "/api/v1/resumes/" + resumeA1 + "/screening",
            HttpMethod.GET,
            new HttpEntity<>(bearer(candA.token())),
            JsonNode.class
        );
        assertThat(s1Get.getStatusCode().value()).isEqualTo(200);
        assertThat(s1Get.getBody().get("screeningStatus").asText()).isEqualTo("VALID");
        assertThat(s1Get.getBody().get("stage2Eligible").asBoolean()).isTrue();
        assertThat(s1Get.getBody().get("qualityScore").asInt()).isGreaterThan(0);
        assertThat(s1Get.getBody().get("duplicateOfResumeId").isNull()).isTrue();

        // Candidate B cannot inspect Candidate A's screening result (404).
        var crossGet = http.exchange(
            "/api/v1/resumes/" + resumeA1 + "/screening",
            HttpMethod.GET,
            new HttpEntity<>(bearer(candB.token())),
            JsonNode.class
        );
        assertThat(crossGet.getStatusCode().value()).isEqualTo(404);

        // 2. Candidate A uploads identical PDF again -> COMPLETED + DUPLICATE pointing to resumeA1.
        var up2 = upload(candA.token(), curatedPdf, "backend-copy.pdf", "application/pdf");
        UUID resumeA2 = UUID.fromString(up2.getBody().get("resumeId").asText());
        assertThat(worker.pollOnce()).isEqualTo(1);

        var s2Get = http.exchange(
            "/api/v1/resumes/" + resumeA2 + "/screening",
            HttpMethod.GET,
            new HttpEntity<>(bearer(candA.token())),
            JsonNode.class
        );
        assertThat(s2Get.getStatusCode().value()).isEqualTo(200);
        assertThat(s2Get.getBody().get("screeningStatus").asText()).isEqualTo("DUPLICATE");
        assertThat(s2Get.getBody().get("stage2Eligible").asBoolean()).isFalse();
        assertThat(s2Get.getBody().get("duplicateOfResumeId").asText()).isEqualTo(resumeA1.toString());

        // 3. Candidate B uploads the EXACT same PDF -> MUST be VALID with duplicateOfResumeId = null (zero cross-owner disclosure!).
        var upB1 = upload(candB.token(), curatedPdf, "backend.pdf", "application/pdf");
        UUID resumeB1 = UUID.fromString(upB1.getBody().get("resumeId").asText());
        assertThat(worker.pollOnce()).isEqualTo(1);

        var sB1 = http.exchange(
            "/api/v1/resumes/" + resumeB1 + "/screening",
            HttpMethod.GET,
            new HttpEntity<>(bearer(candB.token())),
            JsonNode.class
        );
        assertThat(sB1.getStatusCode().value()).isEqualTo(200);
        assertThat(sB1.getBody().get("screeningStatus").asText()).isEqualTo("VALID");
        assertThat(sB1.getBody().get("stage2Eligible").asBoolean()).isTrue();
        assertThat(sB1.getBody().get("duplicateOfResumeId").isNull()).isTrue();

        // 4. Candidate A uploads scan-only PDF -> FAILED / SCAN_ONLY_UNSUPPORTED + INVALID_FILE.
        var upScan = upload(candA.token(), curatedScanOnlyPdf, "scan.pdf", "application/pdf");
        UUID resumeScan = UUID.fromString(upScan.getBody().get("resumeId").asText());
        UUID scanJobId = UUID.fromString(upScan.getBody().get("processingJobId").asText());
        assertThat(worker.pollOnce()).isEqualTo(1);

        var jobScan = http.exchange(
            "/api/v1/processing-jobs/" + scanJobId,
            HttpMethod.GET,
            new HttpEntity<>(bearer(candA.token())),
            JsonNode.class
        );
        assertThat(jobScan.getBody().get("state").asText()).isEqualTo("FAILED");
        assertThat(jobScan.getBody().get("failureCode").asText()).isEqualTo("SCAN_ONLY_UNSUPPORTED");
        assertExtractionError(
            "/api/v1/resumes/" + resumeScan + "/extraction",
            new HttpEntity<>(bearer(candA.token())),
            409,
            "INVALID_STATE"
        );

        var sScan = http.exchange(
            "/api/v1/resumes/" + resumeScan + "/screening",
            HttpMethod.GET,
            new HttpEntity<>(bearer(candA.token())),
            JsonNode.class
        );
        assertThat(sScan.getBody().get("screeningStatus").asText()).isEqualTo("INVALID_FILE");
        assertThat(sScan.getBody().get("stage2Eligible").asBoolean()).isFalse();
        assertThat(sScan.getBody().get("reasonCodes").get(0).asText()).isEqualTo("SCAN_ONLY_UNSUPPORTED");
    }

    @Test
    void enforcesExpiredLeaseReclaimGenerationFenceAttemptsExhaustedAndCancellationFence() {
        SignedInUser cand = signIn("tg25-fence", "CANDIDATE");
        createProfile(cand, "Fence Candidate");

        // Case A: Lease expiry -> reclaim with generation++ -> stale worker fenced -> 3 attempts exhausted.
        var up1 = upload(cand.token(), curatedPdf, "fence.pdf", "application/pdf");
        UUID jobId = UUID.fromString(up1.getBody().get("processingJobId").asText());

        ProcessingJobWorker.ClaimedJob claim1 = worker.claimNextDueJob();
        assertThat(claim1).isNotNull();
        assertThat(claim1.jobId()).isEqualTo(jobId);
        assertThat(claim1.generation()).isEqualTo(1L);
        assertThat(claim1.attempts()).isEqualTo(1);

        // Expire lease in PostgreSQL and reclaim -> state returns PENDING, generation=2, next_attempt_at > now.
        jdbc.update(
            "UPDATE processing_job SET lease_until = clock_timestamp() - INTERVAL '5 seconds' WHERE id = ?",
            jobId
        );
        assertThat(worker.reclaimExpiredLeases()).isEqualTo(1);
        assertThat(
            jdbc.queryForObject("SELECT state FROM processing_job WHERE id = ?", String.class, jobId)
        ).isEqualTo("PENDING");
        assertThat(
            jdbc.queryForObject("SELECT generation FROM processing_job WHERE id = ?", Long.class, jobId)
        ).isEqualTo(2L);

        // Stale worker with generation=1 finishes parsing and attempts to publish -> MUST be fenced and aborted with zero writes!
        assertThat(worker.executeClaimedJob(claim1)).isEqualTo(
            ProcessingJobWorker.PublishStatus.FENCED_ABORTED
        );
        assertThat(
            jdbc.queryForObject("SELECT state FROM processing_job WHERE id = ?", String.class, jobId)
        ).isEqualTo("PENDING");
        assertNoExtraction(jobId);

        // Force due for attempt 2 -> expire -> reclaim -> force due for attempt 3 -> expire -> ATTEMPTS_EXHAUSTED.
        jdbc.update(
            "UPDATE processing_job SET next_attempt_at = clock_timestamp() - INTERVAL '1 second' WHERE id = ?",
            jobId
        );
        ProcessingJobWorker.ClaimedJob claim2 = worker.claimNextDueJob();
        assertThat(claim2.attempts()).isEqualTo(2);
        assertStaleDispatchDenied(claim1, claim2);
        jdbc.update(
            "UPDATE processing_job SET lease_until = clock_timestamp() - INTERVAL '5 seconds' WHERE id = ?",
            jobId
        );
        assertThat(worker.reclaimExpiredLeases()).isEqualTo(1);

        jdbc.update(
            "UPDATE processing_job SET next_attempt_at = clock_timestamp() - INTERVAL '1 second' WHERE id = ?",
            jobId
        );
        ProcessingJobWorker.ClaimedJob claim3 = worker.claimNextDueJob();
        assertThat(claim3.attempts()).isEqualTo(3);
        jdbc.update(
            "UPDATE processing_job SET lease_until = clock_timestamp() - INTERVAL '5 seconds' WHERE id = ?",
            jobId
        );
        assertThat(worker.reclaimExpiredLeases()).isEqualTo(1);

        assertThat(
            jdbc.queryForObject("SELECT state FROM processing_job WHERE id = ?", String.class, jobId)
        ).isEqualTo("FAILED");
        assertThat(
            jdbc.queryForObject("SELECT safe_reason FROM processing_job WHERE id = ?", String.class, jobId)
        ).isEqualTo("ATTEMPTS_EXHAUSTED");
        assertThat(
            jdbc.queryForObject(
                "SELECT retry_eligible FROM cv_screening_result WHERE processing_job_id = ?",
                Boolean.class,
                jobId
            )
        ).isFalse();

        // Case B: Deletion cancellation fence — a claimed job cannot publish after the candidate deletes its resume.
        var up2 = upload(
            cand.token(),
            curatedDocx,
            "cancel.docx",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        );
        UUID resume2 = UUID.fromString(up2.getBody().get("resumeId").asText());
        UUID job2 = UUID.fromString(up2.getBody().get("processingJobId").asText());

        ProcessingJobWorker.ClaimedJob inFlight = worker.claimNextDueJob();
        assertThat(inFlight).isNotNull();
        assertThat(inFlight.jobId()).isEqualTo(job2);

        var delRes = http.exchange(
            "/api/v1/resumes/" + resume2,
            HttpMethod.DELETE,
            new HttpEntity<>(bearer(cand.token())),
            JsonNode.class
        );
        assertThat(delRes.getStatusCode().value()).isIn(200, 202);

        assertThat(worker.executeClaimedJob(inFlight)).isEqualTo(
            ProcessingJobWorker.PublishStatus.FENCED_ABORTED
        );
        assertThat(
            jdbc.queryForObject("SELECT state FROM processing_job WHERE id = ?", String.class, job2)
        ).isEqualTo("CANCELLED");
        assertNoExtraction(job2);
    }

    private void assertNoExtraction(UUID jobId) {
        assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM extraction WHERE processing_job_id = ?",
                Integer.class,
                jobId
            )
        ).isZero();
    }

    private void assertStaleDispatchDenied(
        ProcessingJobWorker.ClaimedJob stale,
        ProcessingJobWorker.ClaimedJob current
    ) {
        var parsed = parser.parseBytes(curatedPdf, "application/pdf");
        assertThat(parsed.success()).isTrue();
        var denied = stage2.execute(stage2Input(stale, parsed));
        assertThat(denied.success()).isFalse();
        assertThat(denied.retryEligible()).isFalse();
        assertThat(denied.safeFailureReason()).isEqualTo("ATTEMPTS_EXHAUSTED");
        assertThat(stage2.execute(stage2Input(current, parsed)).success()).isTrue();
        assertNoExtraction(stale.jobId());
    }

    private Stage2ExtractionHook.Stage2Input stage2Input(
        ProcessingJobWorker.ClaimedJob claim,
        SafeDocumentParser.ParseResult parsed
    ) {
        return new Stage2ExtractionHook.Stage2Input(
            claim.jobId(),
            claim.profileId(),
            claim.resumeId(),
            claim.sourceRevision(),
            claim.processingVersion(),
            claim.generation(),
            claim.attempts(),
            parsed
        );
    }

    @Test
    void enforcesAdminReviewQueueSecurityFailClosedReenqueueAtomicAuditAndRecruiterJobSummary()
        throws Exception {
        SignedInUser admin = signIn("tg25-adm", "ADMIN");
        SignedInUser rec1 = signIn("tg25-rec1", "RECRUITER");
        SignedInUser rec2 = signIn("tg25-rec2", "RECRUITER");
        SignedInUser cValid = signIn("tg25-cv", "CANDIDATE");
        SignedInUser cReview = signIn("tg25-cr", "CANDIDATE");
        SignedInUser cScan = signIn("tg25-cs", "CANDIDATE");
        SignedInUser cDetach = signIn("tg25-cd", "CANDIDATE");

        UUID pValid = createProfile(cValid, "Valid Cand");
        UUID pReview = createProfile(cReview, "Review Cand");
        UUID pScan = createProfile(cScan, "Scan Cand");
        UUID pDetach = createProfile(cDetach, "Detached Cand");

        // Recruiter 1 creates company + published cleared job; all 4 candidates apply.
        var coRes = http.exchange(
            "/api/v1/companies",
            HttpMethod.POST,
            new HttpEntity<>(
                Map.of("name", "Screening Co", "description", "Synthetic Co"),
                bearer(rec1.token())
            ),
            JsonNode.class
        );
        UUID companyId = UUID.fromString(coRes.getBody().get("companyId").asText());

        var jobRes = http.exchange(
            "/api/v1/companies/" + companyId + "/jobs",
            HttpMethod.POST,
            new HttpEntity<>(
                Map.of(
                    "title",
                    "Backend Intern",
                    "description",
                    "Synthetic backend role",
                    "requirementsText",
                    "Java Spring PostgreSQL",
                    "requirements",
                    List.of(),
                    "location",
                    "HCMC",
                    "employmentType",
                    "INTERN",
                    "experienceBand",
                    "ENTRY"
                ),
                bearer(rec1.token())
            ),
            JsonNode.class
        );
        UUID jobId = UUID.fromString(jobRes.getBody().get("jobId").asText());
        long jobRev = jobRes.getBody().get("rowRevision").asLong();
        long contentRev = jobRes.getBody().get("contentRevision").asLong();

        var clearRes = http.exchange(
            "/api/v1/admin/jobs/" + jobId + "/clearance",
            HttpMethod.POST,
            new HttpEntity<>(
                Map.of(
                    "expectedRevision",
                    jobRev,
                    "contentRevision",
                    contentRev,
                    "reasonCode",
                    "CONTENT_REVIEW_CLEARED"
                ),
                bearer(admin.token())
            ),
            JsonNode.class
        );
        long clearedRev = clearRes.getBody().get("rowRevision").asLong();

        var pubRes = http.exchange(
            "/api/v1/companies/" + companyId + "/jobs/" + jobId + "/publish",
            HttpMethod.POST,
            new HttpEntity<>(Map.of("expectedRevision", clearedRev), bearer(rec1.token())),
            JsonNode.class
        );
        assertThat(pubRes.getStatusCode().value()).isEqualTo(200);

        // All 4 candidates apply.
        UUID reviewAppId = null;
        for (SignedInUser cand : List.of(cValid, cReview, cScan, cDetach)) {
            HttpHeaders ah = bearer(cand.token());
            ah.set("Idempotency-Key", UUID.randomUUID().toString());
            var appRes = http.exchange(
                "/api/v1/jobs/" + jobId + "/applications",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("contentRevision", contentRev), ah),
                JsonNode.class
            );
            assertThat(appRes.getStatusCode().value()).isEqualTo(201);
            if (cand == cReview) {
                reviewAppId = UUID.fromString(appRes.getBody().get("applicationId").asText());
            }
        }

        // Upload & process: cValid (VALID), cScan (INVALID_FILE), cReview (simulates parsed NEEDS_REVIEW + QUARANTINED), cDetach deletes profile (D1).
        upload(cValid.token(), curatedPdf, "valid.pdf", "application/pdf");
        upload(cScan.token(), curatedScanOnlyPdf, "scan.pdf", "application/pdf");
        var upReview = upload(
            cReview.token(),
            curatedDocx,
            "review.docx",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        );
        UUID reviewResumeId = UUID.fromString(upReview.getBody().get("resumeId").asText());
        UUID reviewJobId = UUID.fromString(upReview.getBody().get("processingJobId").asText());

        var upQuar = upload(cReview.token(), curatedPdf, "quar.pdf", "application/pdf");
        UUID quarResumeId = UUID.fromString(upQuar.getBody().get("resumeId").asText());
        UUID quarJobId = UUID.fromString(upQuar.getBody().get("processingJobId").asText());

        while (worker.pollOnce() > 0) {
            // Drain all pending jobs.
        }

        // Place reviewResumeId in parsed NEEDS_REVIEW (normalized_text_sha256 non-null) and quarResumeId in QUARANTINED (normalized_text_sha256 null).
        jdbc.update(
            "UPDATE processing_job SET state = 'FAILED', safe_reason = 'INVALID_EXTRACTION' WHERE id = ?",
            reviewJobId
        );
        jdbc.update(
            """
            UPDATE cv_screening_result
            SET screening_status = 'NEEDS_REVIEW',
                reason_codes = ARRAY['SHORT_OR_JUNIOR_REVIEW'],
                evidence_summary = 'Brief resume routed for human review.',
                human_review_required = TRUE,
                stage2_eligible = FALSE,
                updated_at = clock_timestamp() - INTERVAL '2 seconds'
            WHERE processing_job_id = ?
            """,
            reviewJobId
        );

        jdbc.update(
            "UPDATE processing_job SET state = 'FAILED', safe_reason = 'UNSAFE_CONTENT' WHERE id = ?",
            quarJobId
        );
        jdbc.update(
            """
            UPDATE cv_screening_result
            SET screening_status = 'QUARANTINED',
                reason_codes = ARRAY['ACTIVE_CONTENT_BLOCKED'],
                evidence_summary = 'Blocked active content quarantined.',
                human_review_required = TRUE,
                stage2_eligible = FALSE,
                normalized_text_sha256 = NULL,
                simhash64 = NULL,
                updated_at = clock_timestamp()
            WHERE processing_job_id = ?
            """,
            quarJobId
        );

        // Detach cDetach via D1 profile delete.
        HttpHeaders delHeaders = bearer(cDetach.token());
        delHeaders.set("X-Profile-Id", pDetach.toString());
        var delProf = http.exchange(
            "/api/v1/profile",
            HttpMethod.DELETE,
            new HttpEntity<>(delHeaders),
            JsonNode.class
        );
        assertThat(delProf.getStatusCode().value()).isIn(200, 202);

        // RBAC isolation checks: Candidate & Recruiter denied on admin screening routes.
        var candAdminSummary = http.exchange(
            "/api/v1/admin/screening/summary",
            HttpMethod.GET,
            new HttpEntity<>(bearer(cValid.token())),
            JsonNode.class
        );
        assertThat(candAdminSummary.getStatusCode().value()).isEqualTo(403);
        assertThat(candAdminSummary.getBody().get("errorCode").asText()).isEqualTo("ROLE_DENIED");

        var recAdminQueue = http.exchange(
            "/api/v1/admin/screening/review-queue",
            HttpMethod.GET,
            new HttpEntity<>(bearer(rec1.token())),
            JsonNode.class
        );
        assertThat(recAdminQueue.getStatusCode().value()).isEqualTo(403);
        assertThat(recAdminQueue.getBody().get("errorCode").asText()).isEqualTo("ROLE_DENIED");

        // Recruiter 1 sees exact JobScreeningSummary (1 valid, 1 pending/review, 2 non-eligible/detached).
        var jobSummary = http.exchange(
            "/api/v1/companies/" + companyId + "/jobs/" + jobId + "/screening-summary",
            HttpMethod.GET,
            new HttpEntity<>(bearer(rec1.token())),
            JsonNode.class
        );
        assertThat(jobSummary.getStatusCode().value()).isEqualTo(200);
        assertThat(jobSummary.getBody().get("totalApplications").asInt()).isEqualTo(4);
        assertThat(jobSummary.getBody().get("validEligibleApplicantCount").asInt()).isEqualTo(1);
        assertThat(jobSummary.getBody().get("pendingOrReviewCount").asInt()).isEqualTo(1);
        assertThat(jobSummary.getBody().get("nonEligibleOrDetachedCount").asInt()).isEqualTo(2);

        // Unrelated Recruiter 2 gets strict 404 NOT_FOUND (A1 scoped non-disclosure); Candidate gets 403 ROLE_DENIED.
        var foreignRecSummary = http.exchange(
            "/api/v1/companies/" + companyId + "/jobs/" + jobId + "/screening-summary",
            HttpMethod.GET,
            new HttpEntity<>(bearer(rec2.token())),
            JsonNode.class
        );
        assertThat(foreignRecSummary.getStatusCode().value()).isEqualTo(404);
        assertThat(foreignRecSummary.getBody().get("errorCode").asText()).isEqualTo("NOT_FOUND");

        var candJobSummary = http.exchange(
            "/api/v1/companies/" + companyId + "/jobs/" + jobId + "/screening-summary",
            HttpMethod.GET,
            new HttpEntity<>(bearer(cValid.token())),
            JsonNode.class
        );
        assertThat(candJobSummary.getStatusCode().value()).isEqualTo(403);
        assertThat(candJobSummary.getBody().get("errorCode").asText()).isEqualTo("ROLE_DENIED");

        // Admin summary & paginated review queue (limit=1 -> 2 pages; pseudonymized profileRef never equals raw profile UUID!).
        var admSummary = http.exchange(
            "/api/v1/admin/screening/summary",
            HttpMethod.GET,
            new HttpEntity<>(bearer(admin.token())),
            JsonNode.class
        );
        assertThat(admSummary.getStatusCode().value()).isEqualTo(200);
        assertThat(admSummary.getBody().get("pendingHumanReviewCount").asInt()).isEqualTo(2);
        assertThat(admSummary.getBody().get("stage2EligibleCount").asInt()).isEqualTo(1);
        assertThat(admSummary.getBody().get("countsByStatus").get("VALID").asInt()).isEqualTo(1);
        assertThat(admSummary.getBody().get("countsByStatus").get("INVALID_FILE").asInt()).isEqualTo(1);
        assertThat(admSummary.getBody().get("countsByStatus").get("NEEDS_REVIEW").asInt()).isEqualTo(1);
        assertThat(admSummary.getBody().get("countsByStatus").get("QUARANTINED").asInt()).isEqualTo(1);

        var qPage1 = http.exchange(
            "/api/v1/admin/screening/review-queue?limit=1",
            HttpMethod.GET,
            new HttpEntity<>(bearer(admin.token())),
            JsonNode.class
        );
        assertThat(qPage1.getStatusCode().value()).isEqualTo(200);
        assertThat(qPage1.getBody().get("items").size()).isEqualTo(1);
        assertThat(qPage1.getBody().get("items").get(0).get("profileRef").asText())
            .startsWith("profile_")
            .doesNotContain(pReview.toString());
        assertThat(qPage1.getBody().get("page").get("hasMore").asBoolean()).isTrue();
        String nextCursor = qPage1.getBody().get("page").get("nextCursor").asText();

        var qPage2 = http.exchange(
            "/api/v1/admin/screening/review-queue?limit=1&cursor=" + nextCursor,
            HttpMethod.GET,
            new HttpEntity<>(bearer(admin.token())),
            JsonNode.class
        );
        assertThat(qPage2.getStatusCode().value()).isEqualTo(200);
        assertThat(qPage2.getBody().get("items").size()).isEqualTo(1);
        assertThat(qPage2.getBody().get("page").get("hasMore").asBoolean()).isFalse();

        // Fail-closed security guard: APPROVE_FOR_STAGE2 on QUARANTINED MUST fail 409 INVALID_STATE!
        var badApprove = http.exchange(
            "/api/v1/admin/screening/" + quarResumeId + "/decision",
            HttpMethod.POST,
            new HttpEntity<>(
                Map.of(
                    "expectedProcessingJobId",
                    quarJobId.toString(),
                    "decision",
                    "APPROVE_FOR_STAGE2",
                    "reasonCode",
                    "HUMAN_VERIFIED_VALID"
                ),
                bearer(admin.token())
            ),
            JsonNode.class
        );
        assertThat(badApprove.getStatusCode().value()).isEqualTo(409);
        assertThat(badApprove.getBody().get("errorCode").asText()).isEqualTo("INVALID_STATE");

        // CONFIRM_NON_ELIGIBLE on QUARANTINED succeeds & records atomic audit_event.
        var confirmQuar = http.exchange(
            "/api/v1/admin/screening/" + quarResumeId + "/decision",
            HttpMethod.POST,
            new HttpEntity<>(
                Map.of(
                    "expectedProcessingJobId",
                    quarJobId.toString(),
                    "decision",
                    "CONFIRM_NON_ELIGIBLE",
                    "reasonCode",
                    "CONFIRMED_UNSAFE"
                ),
                bearer(admin.token())
            ),
            JsonNode.class
        );
        assertThat(confirmQuar.getStatusCode().value()).isEqualTo(200);
        assertThat(confirmQuar.getBody().get("screeningStatus").asText()).isEqualTo("QUARANTINED");
        assertThat(confirmQuar.getBody().get("stage2Eligible").asBoolean()).isFalse();
        assertThat(confirmQuar.getBody().get("humanReviewRequired").asBoolean()).isFalse();
        assertThat(confirmQuar.getBody().get("reviewDecision").asText()).isEqualTo("CONFIRM_NON_ELIGIBLE");

        // Stale expectedProcessingJobId on NEEDS_REVIEW returns 409 REVISION_CONFLICT.
        var staleDec = http.exchange(
            "/api/v1/admin/screening/" + reviewResumeId + "/decision",
            HttpMethod.POST,
            new HttpEntity<>(
                Map.of(
                    "expectedProcessingJobId",
                    UUID.randomUUID().toString(),
                    "decision",
                    "APPROVE_FOR_STAGE2",
                    "reasonCode",
                    "HUMAN_VERIFIED_VALID"
                ),
                bearer(admin.token())
            ),
            JsonNode.class
        );
        assertThat(staleDec.getStatusCode().value()).isEqualTo(409);
        assertThat(staleDec.getBody().get("errorCode").asText()).isEqualTo("REVISION_CONFLICT");

        assertApprovalRollsBack(admin.accountId(), reviewResumeId, reviewJobId);

        // Valid APPROVE_FOR_STAGE2 on NEEDS_REVIEW re-enqueues v2 PENDING job, preserves application.stage, and records audit.
        var approveRes = http.exchange(
            "/api/v1/admin/screening/" + reviewResumeId + "/decision",
            HttpMethod.POST,
            new HttpEntity<>(
                Map.of(
                    "expectedProcessingJobId",
                    reviewJobId.toString(),
                    "decision",
                    "APPROVE_FOR_STAGE2",
                    "reasonCode",
                    "HUMAN_VERIFIED_VALID"
                ),
                bearer(admin.token())
            ),
            JsonNode.class
        );
        assertThat(approveRes.getStatusCode().value()).isEqualTo(200);
        assertThat(approveRes.getBody().get("screeningStatus").asText()).isEqualTo("VALID");
        assertThat(approveRes.getBody().get("stage2Eligible").asBoolean()).isTrue();
        UUID v2JobId = UUID.fromString(approveRes.getBody().get("processingJobId").asText());
        assertThat(v2JobId).isNotEqualTo(reviewJobId);
        assertThat(
            jdbc.queryForObject(
                """
                SELECT count(*) FROM outbox_event oe
                JOIN cv_screening_result s ON s.processing_job_id=oe.processing_job_id
                WHERE oe.processing_job_id=? AND s.stage2_eligible AND oe.processing_version=2
                    AND oe.correlation_id=? AND oe.state='PENDING' AND oe.attempts=0
                """,
                Integer.class,
                v2JobId,
                UUID.fromString(approveRes.getHeaders().getFirst("X-Correlation-Id"))
            )
        ).isOne();

        // Application stage MUST remain SUBMITTED (zero automatic stage mutation).
        assertThat(
            jdbc.queryForObject("SELECT stage FROM application WHERE id = ?", String.class, reviewAppId)
        ).isEqualTo("SUBMITTED");

        // Worker processes v2 -> COMPLETED while preserving Admin's VALID override!
        assertThat(worker.pollOnce()).isEqualTo(1);
        assertThat(
            jdbc.queryForObject("SELECT state FROM processing_job WHERE id = ?", String.class, v2JobId)
        ).isEqualTo("COMPLETED");
        var reviewAfter = http.exchange(
            "/api/v1/resumes/" + reviewResumeId + "/screening",
            HttpMethod.GET,
            new HttpEntity<>(bearer(cReview.token())),
            JsonNode.class
        );
        assertThat(reviewAfter.getBody().get("screeningStatus").asText()).isEqualTo("VALID");
        assertThat(reviewAfter.getBody().get("stage2Eligible").asBoolean()).isTrue();
        assertThat(
            http
                .exchange(
                    "/api/v1/resumes/" + reviewResumeId + "/extraction",
                    HttpMethod.GET,
                    new HttpEntity<>(bearer(cReview.token())),
                    JsonNode.class
                )
                .getBody()
                .path("extractionId")
                .asText()
        ).isEqualTo(v2JobId.toString());

        // Atomic audit_event recorded for both screening decisions (scoped by opaque targetToken for repeat-run idempotence!).
        String quarToken = auditRecorder.opaqueToken("RESUME", quarResumeId);
        String reviewToken = auditRecorder.opaqueToken("RESUME", reviewResumeId);
        var quarAudit = http.exchange(
            "/api/v1/admin/audit-events?action=SCREENING_REVIEW_DECISION&targetToken=" + quarToken,
            HttpMethod.GET,
            new HttpEntity<>(bearer(admin.token())),
            JsonNode.class
        );
        assertThat(quarAudit.getStatusCode().value()).isEqualTo(200);
        assertThat(quarAudit.getBody().get("items").size()).isEqualTo(1);
        assertThat(quarAudit.getBody().get("items").get(0).get("reasonCode").asText()).isEqualTo(
            "CONFIRMED_UNSAFE"
        );

        var reviewAudit = http.exchange(
            "/api/v1/admin/audit-events?action=SCREENING_REVIEW_DECISION&targetToken=" + reviewToken,
            HttpMethod.GET,
            new HttpEntity<>(bearer(admin.token())),
            JsonNode.class
        );
        assertThat(reviewAudit.getStatusCode().value()).isEqualTo(200);
        assertThat(reviewAudit.getBody().get("items").size()).isEqualTo(1);
        assertThat(reviewAudit.getBody().get("items").get(0).get("reasonCode").asText()).isEqualTo(
            "HUMAN_VERIFIED_VALID"
        );

        // Recruiter job summary now reflects 2 valid applicants (cValid + cReview), 0 pending, 2 non-eligible/detached!
        var jobSummaryAfter = http.exchange(
            "/api/v1/companies/" + companyId + "/jobs/" + jobId + "/screening-summary",
            HttpMethod.GET,
            new HttpEntity<>(bearer(rec1.token())),
            JsonNode.class
        );
        assertThat(jobSummaryAfter.getBody().get("validEligibleApplicantCount").asInt()).isEqualTo(2);
        assertThat(jobSummaryAfter.getBody().get("pendingOrReviewCount").asInt()).isEqualTo(0);
        assertThat(jobSummaryAfter.getBody().get("nonEligibleOrDetachedCount").asInt()).isEqualTo(2);

        // Sanity: pValid & pScan unused-var check
        assertThat(pValid).isNotEqualTo(pScan);

        // Regression HIGH-1 & HIGH-2:
        // (1) Place cScan into NEEDS_REVIEW -> Recruiter summary counts it in pendingOrReviewCount;
        //     Admin CONFIRM_NON_ELIGIBLE shifts it immediately to nonEligibleOrDetachedCount!
        // (2) Two concurrent Admin APPROVE_FOR_STAGE2 requests on the same resume under FOR NO KEY UPDATE
        //     serialize cleanly into exactly one 200 and one 409 REVISION_CONFLICT (zero 500/INVALID_STATE).
        var upRace = upload(
            cScan.token(),
            curatedDocx,
            "race-review.docx",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        );
        UUID raceResumeId = UUID.fromString(upRace.getBody().get("resumeId").asText());
        UUID raceJobId = UUID.fromString(upRace.getBody().get("processingJobId").asText());
        assertThat(worker.pollOnce()).isEqualTo(1);
        jdbc.update(
            "UPDATE processing_job SET state = 'FAILED', safe_reason = 'INVALID_EXTRACTION' WHERE id = ?",
            raceJobId
        );
        jdbc.update(
            """
            UPDATE cv_screening_result
            SET screening_status = 'NEEDS_REVIEW',
                reason_codes = ARRAY['SHORT_OR_JUNIOR_REVIEW'],
                human_review_required = TRUE,
                stage2_eligible = FALSE,
                review_decision = NULL,
                review_reason_code = NULL,
                reviewed_by_account_id = NULL,
                reviewed_at = NULL
            WHERE processing_job_id = ?
            """,
            raceJobId
        );

        var summaryWhilePending = http.exchange(
            "/api/v1/companies/" + companyId + "/jobs/" + jobId + "/screening-summary",
            HttpMethod.GET,
            new HttpEntity<>(bearer(rec1.token())),
            JsonNode.class
        );
        assertThat(summaryWhilePending.getBody().get("pendingOrReviewCount").asInt()).isEqualTo(1);
        assertThat(summaryWhilePending.getBody().get("nonEligibleOrDetachedCount").asInt()).isEqualTo(1);

        // Concurrent Admin race: two threads submit APPROVE_FOR_STAGE2 with the same expectedProcessingJobId.
        var pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch go = new CountDownLatch(1);
            var reqBody = Map.of(
                "expectedProcessingJobId",
                raceJobId.toString(),
                "decision",
                "APPROVE_FOR_STAGE2",
                "reasonCode",
                "HUMAN_VERIFIED_VALID"
            );
            Future<ResponseEntity<JsonNode>> f1 = pool.submit(() -> {
                ready.countDown();
                go.await(5, TimeUnit.SECONDS);
                return http.exchange(
                    "/api/v1/admin/screening/" + raceResumeId + "/decision",
                    HttpMethod.POST,
                    new HttpEntity<>(reqBody, bearer(admin.token())),
                    JsonNode.class
                );
            });
            Future<ResponseEntity<JsonNode>> f2 = pool.submit(() -> {
                ready.countDown();
                go.await(5, TimeUnit.SECONDS);
                return http.exchange(
                    "/api/v1/admin/screening/" + raceResumeId + "/decision",
                    HttpMethod.POST,
                    new HttpEntity<>(reqBody, bearer(admin.token())),
                    JsonNode.class
                );
            });
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            var r1 = f1.get(15, TimeUnit.SECONDS);
            var r2 = f2.get(15, TimeUnit.SECONDS);
            List<Integer> statuses = List.of(r1.getStatusCode().value(), r2.getStatusCode().value());
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
            var loser = r1.getStatusCode().value() == 409 ? r1 : r2;
            assertThat(loser.getBody().get("errorCode").asText()).isEqualTo("REVISION_CONFLICT");
        } finally {
            pool.shutdownNow();
        }

        // Now verify HIGH-1 directly on a fresh NEEDS_REVIEW applicant confirmed non-eligible.
        var upConfirm = upload(cScan.token(), curatedPdf, "confirm-nonelig.pdf", "application/pdf");
        UUID confResumeId = UUID.fromString(upConfirm.getBody().get("resumeId").asText());
        UUID confJobId = UUID.fromString(upConfirm.getBody().get("processingJobId").asText());
        // Revoke cScan's earlier approved resume so cScan's sole live resume is confResumeId.
        jdbc.update("UPDATE resume SET revoked_at = clock_timestamp() WHERE id = ?", raceResumeId);
        while (worker.pollOnce() > 0) {
            // Drain pending jobs.
        }
        jdbc.update(
            "UPDATE processing_job SET state = 'FAILED', safe_reason = 'INVALID_EXTRACTION' WHERE id = ?",
            confJobId
        );
        jdbc.update(
            """
            UPDATE cv_screening_result
            SET screening_status = 'NEEDS_REVIEW',
                reason_codes = ARRAY['NON_RESUME_DOCUMENT'],
                human_review_required = TRUE,
                stage2_eligible = FALSE,
                review_decision = NULL,
                review_reason_code = NULL,
                reviewed_by_account_id = NULL,
                reviewed_at = NULL
            WHERE processing_job_id = ?
            """,
            confJobId
        );
        var beforeConfirm = http.exchange(
            "/api/v1/companies/" + companyId + "/jobs/" + jobId + "/screening-summary",
            HttpMethod.GET,
            new HttpEntity<>(bearer(rec1.token())),
            JsonNode.class
        );
        assertThat(beforeConfirm.getBody().get("pendingOrReviewCount").asInt()).isEqualTo(1);
        assertThat(beforeConfirm.getBody().get("nonEligibleOrDetachedCount").asInt()).isEqualTo(1);

        var confirmNonElig = http.exchange(
            "/api/v1/admin/screening/" + confResumeId + "/decision",
            HttpMethod.POST,
            new HttpEntity<>(
                Map.of(
                    "expectedProcessingJobId",
                    confJobId.toString(),
                    "decision",
                    "CONFIRM_NON_ELIGIBLE",
                    "reasonCode",
                    "CONFIRMED_NON_RESUME"
                ),
                bearer(admin.token())
            ),
            JsonNode.class
        );
        assertThat(confirmNonElig.getStatusCode().value()).isEqualTo(200);

        var afterConfirm = http.exchange(
            "/api/v1/companies/" + companyId + "/jobs/" + jobId + "/screening-summary",
            HttpMethod.GET,
            new HttpEntity<>(bearer(rec1.token())),
            JsonNode.class
        );
        assertThat(afterConfirm.getBody().get("pendingOrReviewCount").asInt()).isEqualTo(0);
        assertThat(afterConfirm.getBody().get("nonEligibleOrDetachedCount").asInt()).isEqualTo(2);
    }

    private void assertApprovalRollsBack(UUID admin, UUID resume, UUID currentJob) {
        UUID rolledBack = appTransaction.execute(tx -> {
            var next = screening.decideScreeningUnderLock(
                admin,
                resume,
                currentJob,
                "APPROVE_FOR_STAGE2",
                "HUMAN_VERIFIED_VALID",
                UUID.randomUUID()
            );
            assertThat(
                jdbc.queryForObject(
                    """
                    SELECT count(*) FROM outbox_event oe JOIN processing_job pj ON pj.id=oe.processing_job_id
                    JOIN cv_screening_result s ON s.processing_job_id=pj.id
                    WHERE pj.id=? AND s.stage2_eligible AND oe.processing_version=2
                    """,
                    Integer.class,
                    next.processingJobId()
                )
            ).isOne();
            tx.setRollbackOnly();
            return next.processingJobId();
        });
        assertThat(
            jdbc.queryForObject(
                """
                SELECT (SELECT count(*) FROM processing_job WHERE id=?) +
                       (SELECT count(*) FROM outbox_event WHERE processing_job_id=?)
                """,
                Integer.class,
                rolledBack,
                rolledBack
            )
        ).isZero();
    }
}
