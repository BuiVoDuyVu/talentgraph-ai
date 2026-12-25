package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.aiusage.provider.TieredAiProviderGateway;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import com.talentgraph.ai.profiles.SyntheticProfileProvenance;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@Tag("postgres-it")
@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ExplainableScorePostgresIT {

    private static final String RECOMMENDATIONS = "/api/v1/recommendations/jobs";
    private static final String MODEL = "mock:hash-1536:v1:1536";
    private static final String OTHER_MODEL = "mock:other-1536:v1:1536";
    private static final String HASH = "0".repeat(64);
    private static final int DIMENSIONS = 1536;
    private static final UUID SKILL_SQL = fixture(60);
    private static final UUID SKILL_INDEX = fixture(61);
    private static final UUID SKILL_UNKNOWN = fixture(62);
    private static final UUID JOB_MAIN = fixture(11);
    private static final UUID JOB_NO_SD = fixture(12);
    private static final UUID JOB_BAD_VEC = fixture(13);

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate db;

    @Autowired
    ObjectMapper json;

    @Autowired
    AdminPopulationGuard accounts;

    @Autowired
    SyntheticProfileProvenance provenance;

    @Autowired
    Flyway flyway;

    @MockitoSpyBean
    TieredAiProviderGateway provider;

    @MockitoSpyBean(name = "jdbcMatchingRepository")
    Object matchingRepository;

    private final List<UUID> ownedAuditIds = new ArrayList<>();
    private final List<UUID> companies = new ArrayList<>();
    private final List<UUID> profileIds = new ArrayList<>();
    private final List<UUID> accountIds = new ArrayList<>();

    @AfterEach
    void cleanup() throws SQLException {
        try {
            if (!ownedAuditIds.isEmpty()) {
                try (
                    var conn = flyway.getConfiguration().getDataSource().getConnection();
                    var ps = conn.prepareStatement("DELETE FROM audit_event WHERE id = ?")
                ) {
                    for (UUID auditId : ownedAuditIds) {
                        ps.setObject(1, auditId);
                        ps.executeUpdate();
                    }
                }
            }
            for (UUID id : profileIds) {
                db.update("DELETE FROM search_document WHERE profile_id = ?", id);
                db.update("DELETE FROM profile_fact WHERE profile_id = ?", id);
                db.update("DELETE FROM profile WHERE id = ?", id);
            }
            for (UUID id : companies) {
                db.update(
                    "DELETE FROM search_document WHERE job_id IN (SELECT id FROM job WHERE company_id = ?)",
                    id
                );
                db.update("DELETE FROM job WHERE company_id = ?", id);
                db.update("DELETE FROM company WHERE id = ?", id);
            }
            for (UUID id : accountIds) {
                db.update("DELETE FROM session WHERE account_id = ?", id);
                db.update("DELETE FROM account WHERE id = ?", id);
            }
        } finally {
            ownedAuditIds.clear();
        }
    }

    @Test
    void explainsComponentsGapsMathematicalParityFactDeletionAndPrivateCandidate() throws Exception {
        var candidate = candidateWithProfile("Da Nang", "MID", true);
        addSkillFact(candidate.profileId(), SKILL_SQL, "mvp-1", "SUPPORTED", "SQL");
        UUID missingFactId = addSkillFact(
            candidate.profileId(),
            SKILL_INDEX,
            "mvp-1",
            "CONFIRMED_MISSING",
            "Indexing"
        );
        // Same UUID under demo-1 must NOT satisfy mvp-1 requirement.
        addSkillFact(candidate.profileId(), SKILL_UNKNOWN, "demo-1", "SUPPORTED", "Modeling");

        UUID company = company(true);
        String reqs = json.writeValueAsString(
            List.of(
                Map.of("canonicalSkillId", SKILL_SQL, "taxonomyVersion", "mvp-1", "priority", "REQUIRED"),
                Map.of("canonicalSkillId", SKILL_SQL, "taxonomyVersion", "mvp-1", "priority", "PREFERRED"),
                Map.of("canonicalSkillId", SKILL_INDEX, "taxonomyVersion", "mvp-1", "priority", "REQUIRED"),
                Map.of("canonicalSkillId", SKILL_UNKNOWN, "taxonomyVersion", "mvp-1", "priority", "PREFERRED")
            )
        );
        UUID jobDoc = job(company, JOB_MAIN, "Da Nang", "MID", reqs);
        embed(candidate.docId(), MODEL, DIMENSIONS, unit(1f, 0f));
        embed(jobDoc, MODEL, DIMENSIONS, unit(0.6f, 0.8f)); // cos dist = 0.400000 -> sim = 0.600000

        JsonNode explanation = getExplanation(candidate.token(), JOB_MAIN, 200);
        assertThat(fieldNames(explanation)).containsExactlyInAnyOrder(
            "jobId",
            "scoringVersion",
            "components",
            "gaps"
        );
        assertThat(explanation.path("jobId").asText()).isEqualTo(JOB_MAIN.toString());
        assertThat(explanation.path("scoringVersion").asText()).isEqualTo("match-v1");

        JsonNode components = explanation.path("components");
        assertThat(components.path("skill").path("status").asText()).isEqualTo("AVAILABLE");
        assertThat(new BigDecimal(components.path("skill").path("score").asText())).isEqualByComparingTo(
            "0.500000"
        );
        assertThat(components.path("semantic").path("status").asText()).isEqualTo("AVAILABLE");
        assertThat(new BigDecimal(components.path("semantic").path("score").asText())).isEqualByComparingTo(
            "0.600000"
        );
        assertThat(components.path("experience").path("status").asText()).isEqualTo("AVAILABLE");
        assertThat(new BigDecimal(components.path("experience").path("score").asText())).isEqualByComparingTo(
            "1.000000"
        );
        assertThat(components.path("other").path("status").asText()).isEqualTo("AVAILABLE");
        assertThat(new BigDecimal(components.path("other").path("score").asText())).isEqualByComparingTo(
            "1.000000"
        );

        // Mathematical parity: 45/30/20/5 weighted mean of explanation components equals /recommendations/jobs fit.score.
        BigDecimal recomputed = new BigDecimal(components.path("skill").path("score").asText())
            .multiply(BigDecimal.valueOf(45))
            .add(
                new BigDecimal(components.path("semantic").path("score").asText()).multiply(
                    BigDecimal.valueOf(30)
                )
            )
            .add(
                new BigDecimal(components.path("experience").path("score").asText()).multiply(
                    BigDecimal.valueOf(20)
                )
            )
            .add(
                new BigDecimal(components.path("other").path("score").asText()).multiply(
                    BigDecimal.valueOf(5)
                )
            )
            .divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
        JsonNode recBody = json.readTree(
            mvc
                .perform(auth(get(RECOMMENDATIONS), candidate.token()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString()
        );
        JsonNode recItem = StreamSupport.stream(recBody.path("items").spliterator(), false)
            .filter(item -> JOB_MAIN.toString().equals(item.path("job").path("jobId").asText()))
            .findFirst()
            .orElseThrow();
        assertThat(new BigDecimal(recItem.path("fit").path("score").asText())).isEqualByComparingTo(
            recomputed
        );

        // Deduplicated 3 unique requirements with exact SUPPORTED / CONFIRMED_MISSING / UNKNOWN states.
        JsonNode gaps = explanation.path("gaps");
        assertThat(gaps).hasSize(3);
        assertThat(gaps.get(0).path("canonicalSkillId").asText()).isEqualTo(SKILL_SQL.toString());
        assertThat(gaps.get(0).path("status").asText()).isEqualTo("SUPPORTED");
        assertThat(gaps.get(0).path("learningDirection").isNull()).isTrue();

        assertThat(gaps.get(1).path("canonicalSkillId").asText()).isEqualTo(SKILL_INDEX.toString());
        assertThat(gaps.get(1).path("status").asText()).isEqualTo("CONFIRMED_MISSING");
        assertThat(gaps.get(1).path("learningDirection").asText()).contains("Indexing");

        assertThat(gaps.get(2).path("canonicalSkillId").asText()).isEqualTo(SKILL_UNKNOWN.toString());
        assertThat(gaps.get(2).path("status").asText()).isEqualTo("UNKNOWN");
        assertThat(gaps.get(2).path("learningDirection").isNull()).isTrue();

        // Deleting the CONFIRMED_MISSING fact via API flips that skill back to UNKNOWN with null learningDirection.
        long revision = db.queryForObject(
            "SELECT revision FROM profile WHERE id = ?",
            Long.class,
            candidate.profileId()
        );
        mvc
            .perform(
                auth(delete("/api/v1/profile/facts/" + missingFactId), candidate.token()).header(
                    HttpHeaders.IF_MATCH,
                    "\"" + revision + "\""
                )
            )
            .andExpect(status().isNoContent());

        JsonNode afterDelete = getExplanation(candidate.token(), JOB_MAIN, 200);
        assertThat(
            new BigDecimal(afterDelete.path("components").path("skill").path("score").asText())
        ).isEqualByComparingTo("1.000000");
        assertThat(afterDelete.path("gaps").get(1).path("status").asText()).isEqualTo("UNKNOWN");
        assertThat(afterDelete.path("gaps").get(1).path("learningDirection").isNull()).isTrue();

        // Private non-opted-in candidate (no profile search_document/embedding) still gets 200 with semantic UNAVAILABLE.
        var privateCandidate = candidateWithProfile("Remote", "ENTRY", false);
        addSkillFact(privateCandidate.profileId(), SKILL_SQL, "mvp-1", "SUPPORTED", "SQL");
        JsonNode privateExp = getExplanation(privateCandidate.token(), JOB_MAIN, 200);
        assertThat(privateExp.path("components").path("semantic").path("status").asText()).isEqualTo(
            "UNAVAILABLE"
        );
        assertThat(privateExp.path("components").path("semantic").path("score").isNull()).isTrue();
        assertThat(privateExp.path("components").path("skill").path("status").asText()).isEqualTo(
            "AVAILABLE"
        );
        assertThat(
            new BigDecimal(privateExp.path("components").path("experience").path("score").asText())
        ).isEqualByComparingTo("0.500000");
        assertThat(
            new BigDecimal(privateExp.path("components").path("other").path("score").asText())
        ).isEqualByComparingTo("0.500000");

        verify(provider, never()).embed(any());
    }

    @Test
    void degradesSemanticCleanlyOnMissingProjectionBadVectorsAndNullModelWithoutSqlFailure()
        throws Exception {
        var candidate = candidateWithProfile("Da Nang", "MID", true);
        addSkillFact(candidate.profileId(), SKILL_SQL, "mvp-1", "SUPPORTED", "SQL");
        embed(candidate.docId(), MODEL, DIMENSIONS, unit(1f, 0f));
        UUID company = company(true);
        String reqs = json.writeValueAsString(
            List.of(Map.of("canonicalSkillId", SKILL_SQL, "taxonomyVersion", "mvp-1", "priority", "REQUIRED"))
        );

        // Visible published job without a v2 search_document still explains skill/experience/other with semantic UNAVAILABLE.
        insertPublishedJobOnly(company, JOB_NO_SD, "Da Nang", "MID", reqs);
        JsonNode noSd = getExplanation(candidate.token(), JOB_NO_SD, 200);
        assertThat(noSd.path("components").path("semantic").path("status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(
            new BigDecimal(noSd.path("components").path("skill").path("score").asText())
        ).isEqualByComparingTo("1.000000");

        // Adversarial vectors on JOB_BAD_VEC: underflow, 2-dim other model, stale hash, overflow, 2-dim active model.
        UUID badDoc = job(company, JOB_BAD_VEC, "Da Nang", "MID", reqs);
        embed(badDoc, MODEL, DIMENSIONS, unit(1e-23f, 0f));
        embed(badDoc, OTHER_MODEL, 2, "[1,0]");
        assertSemanticUnavailable(candidate.token(), JOB_BAD_VEC);

        db.update(
            "UPDATE embedding SET vec = ?::vector, content_hash = ? WHERE document_id = ? AND model_version = ?",
            unit(1f, 0f),
            "1".repeat(64),
            badDoc,
            MODEL
        );
        assertSemanticUnavailable(candidate.token(), JOB_BAD_VEC);

        db.update(
            "UPDATE embedding SET vec = ?::vector, content_hash = ? WHERE document_id = ? AND model_version = ?",
            unit(1e20f, 0f),
            HASH,
            badDoc,
            MODEL
        );
        assertSemanticUnavailable(candidate.token(), JOB_BAD_VEC);

        db.update(
            "UPDATE embedding SET vec = '[1,0]'::vector, dimensions = 2, content_hash = ? WHERE document_id = ? AND model_version = ?",
            HASH,
            badDoc,
            MODEL
        );
        assertSemanticUnavailable(candidate.token(), JOB_BAD_VEC);

        // Restore valid job vector, then test stale profile_vec revision, 2-dim profile_vec, and activeModel == null.
        db.update(
            "UPDATE embedding SET vec = ?::vector, dimensions = ?, content_hash = ? WHERE document_id = ? AND model_version = ?",
            unit(1f, 0f),
            DIMENSIONS,
            HASH,
            badDoc,
            MODEL
        );
        assertThat(
            getExplanation(candidate.token(), JOB_BAD_VEC, 200)
                .path("components")
                .path("semantic")
                .path("status")
                .asText()
        ).isEqualTo("AVAILABLE");

        db.update("UPDATE search_document SET source_revision = 0 WHERE id = ?", candidate.docId());
        assertSemanticUnavailable(candidate.token(), JOB_BAD_VEC);
        db.update("UPDATE search_document SET source_revision = 1 WHERE id = ?", candidate.docId());

        db.update(
            "UPDATE embedding SET vec = '[1,0]'::vector, dimensions = 2 WHERE document_id = ? AND model_version = ?",
            candidate.docId(),
            MODEL
        );
        assertSemanticUnavailable(candidate.token(), JOB_BAD_VEC);
        db.update(
            "UPDATE embedding SET vec = ?::vector, dimensions = ? WHERE document_id = ? AND model_version = ?",
            unit(1f, 0f),
            DIMENSIONS,
            candidate.docId(),
            MODEL
        );

        doReturn(null).when(provider).activeEmbeddingModelSpace();
        try {
            assertSemanticUnavailable(candidate.token(), JOB_BAD_VEC);
        } finally {
            doReturn(MODEL).when(provider).activeEmbeddingModelSpace();
        }
        verify(provider, never()).embed(any());
    }

    @Test
    void enforcesVisibilityNotFoundA1OrderingStrictPathAndQueryValidationAndTemporarilyUnavailable()
        throws Exception {
        var candidate = candidateWithProfile("Da Nang", "MID", true);
        UUID company = company(true);
        UUID disabledCompany = company(false);
        String reqs = json.writeValueAsString(List.of());

        UUID draftJob = fixture(20);
        UUID closedJob = fixture(21);
        UUID suppressedJob = fixture(22);
        UUID disabledCompanyJob = fixture(23);
        UUID missingJob = fixture(24);
        insertJobWithState(company, draftJob, "DRAFT", 1L, null, reqs);
        insertJobWithState(company, closedJob, "CLOSED", 1L, 1L, reqs);
        insertJobWithState(company, suppressedJob, "PUBLISHED", 1L, 1L, reqs);
        String adminToken = token("ADMIN");
        var suppressed = json.readTree(
            send(
                auth(post("/api/v1/admin/jobs/" + suppressedJob + "/suppression"), adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"expectedRevision\":1,\"contentRevision\":1,\"reasonCode\":\"POLICY_VIOLATION\"}"
                    )
            )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        ownedAuditIds.add(UUID.fromString(suppressed.required("auditId").asText()));
        insertJobWithState(disabledCompany, disabledCompanyJob, "PUBLISHED", 1L, 1L, reqs);

        for (UUID hidden : List.of(draftJob, closedJob, suppressedJob, disabledCompanyJob, missingJob)) {
            JsonNode err = getExplanation(candidate.token(), hidden, 404);
            assertThat(err.path("errorCode").asText()).isEqualTo("NOT_FOUND");
        }

        // Anonymous -> 401; Recruiter/Admin -> 403; Candidate without profile -> 409 INVALID_STATE before path/query check.
        assertError(get(explanationPath(JOB_MAIN)), 401, "UNAUTHENTICATED");
        assertError(auth(get(explanationPath(JOB_MAIN)), token("RECRUITER")), 403, "ROLE_DENIED");
        assertError(auth(get(explanationPath(JOB_MAIN)), adminToken), 403, "ROLE_DENIED");

        String noProfileToken = token("CANDIDATE");
        assertError(auth(get(explanationPath(JOB_MAIN)), noProfileToken), 409, "INVALID_STATE");
        assertError(
            auth(get("/api/v1/recommendations/jobs/not-a-uuid/explanation?secret=leak"), noProfileToken),
            409,
            "INVALID_STATE"
        );

        // Malformed UUID, short non-canonical UUID, and unexpected query params -> 400 INVALID_REQUEST, zero reflection.
        String badUuidBody = assertError(
            auth(get("/api/v1/recommendations/jobs/not-a-uuid/explanation"), candidate.token()),
            400,
            "INVALID_REQUEST"
        );
        assertThat(badUuidBody).doesNotContain("not-a-uuid");

        String shortUuidBody = assertError(
            auth(get("/api/v1/recommendations/jobs/0-0-0-0-0/explanation"), candidate.token()),
            400,
            "INVALID_REQUEST"
        );
        assertThat(shortUuidBody).doesNotContain("0-0-0-0-0");

        String extraParamBody = assertError(
            auth(get(explanationPath(JOB_MAIN) + "?secretKey=secretVal"), candidate.token()),
            400,
            "INVALID_REQUEST"
        );
        assertThat(extraParamBody).doesNotContain("secretKey").doesNotContain("secretVal");

        // Repository DB outage -> 503 TEMPORARILY_UNAVAILABLE with Retry-After: 5 and single Cache-Control: no-store.
        Object target = AopTestUtils.getUltimateTargetObject(matchingRepository);
        Object stub = doThrow(new DataAccessResourceFailureException("db offline")).when(target);
        ReflectionTestUtils.invokeMethod(stub, "findEligibleJobCandidateById", any(), any(), any());
        try {
            var res = send(auth(get(explanationPath(JOB_MAIN)), candidate.token()))
                .andExpect(status().isServiceUnavailable())
                .andReturn()
                .getResponse();
            assertThat(res.getHeaders(HttpHeaders.CACHE_CONTROL)).containsExactly("no-store");
            assertThat(res.getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("5");
            JsonNode body = json.readTree(res.getContentAsString());
            assertThat(body.path("errorCode").asText()).isEqualTo("TEMPORARILY_UNAVAILABLE");
            assertThat(body.path("retryable").asBoolean()).isTrue();
            assertThat(res.getContentAsString()).doesNotContain("db offline");
        } finally {
            org.mockito.Mockito.reset(target);
        }

        // Revoked profile immediately yields 409 INVALID_STATE.
        db.update(
            "UPDATE profile SET discovery_opt_in = FALSE, revoked_at = clock_timestamp() WHERE id = ?",
            candidate.profileId()
        );
        assertError(auth(get(explanationPath(JOB_MAIN)), candidate.token()), 409, "INVALID_STATE");
        verify(provider, never()).embed(any());
    }

    private void assertSemanticUnavailable(String token, UUID jobId) throws Exception {
        JsonNode body = getExplanation(token, jobId, 200);
        assertThat(body.path("components").path("semantic").path("status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(body.path("components").path("semantic").path("score").isNull()).isTrue();
    }

    private JsonNode getExplanation(String token, UUID jobId, int expectedStatus) throws Exception {
        var response = mvc
            .perform(auth(get(explanationPath(jobId)), token))
            .andExpect(status().is(expectedStatus))
            .andReturn()
            .getResponse();
        assertThat(response.getHeaders(HttpHeaders.CACHE_CONTROL)).containsExactly("no-store");
        return json.readTree(response.getContentAsString());
    }

    private String assertError(MockHttpServletRequestBuilder request, int statusCode, String errorCode)
        throws Exception {
        var response = send(request).andExpect(status().is(statusCode)).andReturn().getResponse();
        assertThat(response.getHeaders(HttpHeaders.CACHE_CONTROL)).containsExactly("no-store");
        String body = response.getContentAsString();
        assertThat(json.readTree(body).path("errorCode").asText()).isEqualTo(errorCode);
        return body;
    }

    private static String explanationPath(UUID jobId) {
        return RECOMMENDATIONS + "/" + jobId + "/explanation";
    }

    private static Set<String> fieldNames(JsonNode node) {
        Iterable<String> it = node::fieldNames;
        return StreamSupport.stream(it.spliterator(), false).collect(java.util.stream.Collectors.toSet());
    }

    private record CandidateFixture(String token, UUID profileId, UUID docId) {}

    private CandidateFixture candidateWithProfile(String location, String band, boolean optIn)
        throws Exception {
        String login = "explain-it-" + UUID.randomUUID();
        String tok = tokenFor(login, "CANDIDATE");
        UUID accountId = db.queryForObject("SELECT id FROM account WHERE login = ?", UUID.class, login);
        UUID profileId = UUID.randomUUID();
        profileIds.add(profileId);
        String proof = optIn
            ? provenance.computeHash(accountId, profileId, "Synthetic Engineer", location, band)
            : null;
        db.update(
            """
            INSERT INTO profile (id, account_id, revision, headline, location, experience_band,
                                 synthetic_fixture, fixture_provenance_hash, discovery_opt_in)
            VALUES (?, ?, 1, 'Synthetic Engineer', ?, ?, ?, ?, ?)
            """,
            profileId,
            accountId,
            location,
            band,
            optIn,
            proof,
            optIn
        );
        UUID docId = null;
        if (optIn) {
            docId = UUID.randomUUID();
            db.update(
                """
                INSERT INTO search_document (id, profile_id, authorized_text, source_revision, content_hash,
                                             fts_vector, projection_version, canonical_skill_ids, location, experience_band)
                VALUES (?, ?, '[]', 1, ?, to_tsvector('simple', 'explain'), 'v2', '{}'::uuid[], ?, ?)
                """,
                docId,
                profileId,
                HASH,
                location,
                band
            );
        }
        return new CandidateFixture(tok, profileId, docId);
    }

    private UUID addSkillFact(UUID profileId, UUID skillId, String taxonomy, String status, String value) {
        UUID id = UUID.randomUUID();
        db.update(
            """
            INSERT INTO profile_fact (id, profile_id, fact_type, value, assertion_status,
                                      canonical_skill_id, taxonomy_version, provenance_kind)
            VALUES (?, ?, 'SKILL', ?, ?, ?, ?, 'OWNER_AUTHORED')
            """,
            id,
            profileId,
            value,
            status,
            skillId,
            taxonomy
        );
        return id;
    }

    private UUID company(boolean enabled) {
        UUID id = UUID.randomUUID();
        companies.add(id);
        db.update(
            "INSERT INTO company (id, name, description, enabled) VALUES (?, ?, 'Synthetic', ?)",
            id,
            "ExplainCo " + id.toString().substring(0, 6),
            enabled
        );
        return id;
    }

    private UUID job(UUID companyId, UUID jobId, String location, String band, String reqJson) {
        insertPublishedJobOnly(companyId, jobId, location, band, reqJson);
        UUID docId = UUID.randomUUID();
        db.update(
            """
            INSERT INTO search_document (id, job_id, authorized_text, source_revision, content_hash,
                                         fts_vector, projection_version, canonical_skill_ids, location,
                                         experience_band, employment_type)
            VALUES (?, ?, '[]', 1, ?, to_tsvector('simple', 'explain'), 'v2', '{}'::uuid[], ?, ?, 'FULL_TIME')
            """,
            docId,
            jobId,
            HASH,
            location,
            band
        );
        return docId;
    }

    private void insertPublishedJobOnly(
        UUID companyId,
        UUID jobId,
        String location,
        String band,
        String reqJson
    ) {
        insertJobWithState(companyId, jobId, "PUBLISHED", 1L, 1L, reqJson, location, band);
    }

    private void insertJobWithState(
        UUID companyId,
        UUID jobId,
        String state,
        long contentRev,
        Long clearedRev,
        String reqJson
    ) {
        insertJobWithState(companyId, jobId, state, contentRev, clearedRev, reqJson, "Da Nang", "MID");
    }

    private void insertJobWithState(
        UUID companyId,
        UUID jobId,
        String state,
        long contentRev,
        Long clearedRev,
        String reqJson,
        String location,
        String band
    ) {
        boolean isDraft = "DRAFT".equals(state);
        boolean isClosed = "CLOSED".equals(state);
        db.update(
            """
            INSERT INTO job (id, company_id, title, description, requirements_text, requirements,
                             location, employment_type, experience_band, state, row_revision,
                             content_revision, cleared_content_revision, published_at, closed_at)
            VALUES (?, ?, 'Synthetic Role', 'Synthetic description', 'Synthetic requirements', ?::jsonb,
                    ?, 'FULL_TIME', ?, ?, 1, ?, ?,
                    CASE WHEN ? THEN NULL ELSE clock_timestamp() END,
                    CASE WHEN ? THEN clock_timestamp() ELSE NULL END)
            """,
            jobId,
            companyId,
            reqJson,
            location,
            band,
            state,
            contentRev,
            clearedRev,
            isDraft,
            isClosed
        );
    }

    private void embed(UUID docId, String model, int dims, String vectorLiteral) {
        db.update(
            """
            INSERT INTO embedding (document_id, model_version, dimensions, content_hash, vec)
            VALUES (?, ?, ?, ?, ?::vector)
            """,
            docId,
            model,
            dims,
            HASH,
            vectorLiteral
        );
    }

    private static String unit(float first, float second) {
        var sb = new StringBuilder("[");
        sb.append(first).append(',').append(second);
        for (int i = 2; i < DIMENSIONS; i++) sb.append(",0");
        return sb.append(']').toString();
    }

    private String token(String role) throws Exception {
        return tokenFor(role.toLowerCase() + "-explain-" + UUID.randomUUID(), role);
    }

    private String tokenFor(String login, String role) throws Exception {
        String synthPass = UUID.randomUUID().toString();
        UUID accountId = accounts.provision(login, synthPass, role);
        accountIds.add(accountId);
        String body = send(
            post("/api/v1/auth/sessions")
                .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("login", login, "password", synthPass)))
        )
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
        return json.readTree(body).path("accessToken").asText();
    }

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(
            request.with(req -> {
                req.setRemoteAddr(UUID.randomUUID().toString());
                return req;
            })
        );
    }

    private static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder builder, String token) {
        return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private static UUID fixture(int n) {
        return UUID.fromString(String.format("00000000-0000-4000-8000-%012d", n));
    }
}
