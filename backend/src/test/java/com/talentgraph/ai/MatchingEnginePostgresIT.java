package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.aiusage.provider.TieredAiProviderGateway;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import com.talentgraph.ai.profiles.SyntheticProfileProvenance;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;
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
class MatchingEnginePostgresIT {

    private static final String RECOMMENDATIONS = "/api/v1/recommendations/jobs";
    private static final String MODEL = "mock:hash-1536:v1:1536";
    private static final String OTHER_MODEL = "mock:other-1536:v1:1536";
    private static final String HASH = "0".repeat(64);
    private static final int DIMENSIONS = 1536;
    private static final UUID SKILL_SQL = fixture(50);
    private static final UUID SKILL_INDEX = fixture(51);
    private static final UUID SKILL_UNKNOWN = fixture(52);
    private static final UUID JOB_STRONG = fixture(1);
    private static final UUID JOB_PARTIAL = fixture(2);
    private static final UUID JOB_UNKNOWN = fixture(3);
    private static final UUID JOB_BAD_VEC = fixture(4);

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

    @MockitoSpyBean
    TieredAiProviderGateway provider;

    @MockitoSpyBean(name = "jdbcMatchingRepository")
    Object matchingRepository;

    private final List<UUID> companies = new ArrayList<>();
    private final List<UUID> profileIds = new ArrayList<>();
    private final List<UUID> accountIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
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
    }

    @Test
    void ranksEligibleJobsWithLivePgvectorSemanticAndSkillComponentsWithoutExternalProviderCalls()
        throws Exception {
        var candidate = candidateWithProfile("Da Nang", "MID", true);
        addSkillFact(candidate.profileId(), SKILL_SQL, "mvp-1", "SUPPORTED", "SQL");
        addSkillFact(candidate.profileId(), SKILL_INDEX, "mvp-1", "CONFIRMED_MISSING", "Indexing");

        UUID company = company(true);
        // JOB_STRONG: SQL (SUPPORTED) + vec [1,0] vs profile [1,0] (cos=0 -> sim=1.0) + MID + Da Nang -> 1.000000 (w=100)
        UUID strongDoc = job(company, JOB_STRONG, "Da Nang", "MID", reqJson(SKILL_SQL, "mvp-1", "REQUIRED"));
        vector(strongDoc, MODEL, HASH, 1f, 0f, DIMENSIONS);

        // JOB_PARTIAL: SQL (SUPPORTED) + INDEX (CONFIRMED_MISSING) + UNKNOWN -> skill 1/2=0.500000;
        // vec [0.6, 0.8] -> cos=0.4 -> sim=0.600000; ENTRY vs MID -> 0.500000; Hanoi vs Da Nang -> 0.000000
        // fit = (45*0.5 + 30*0.6 + 20*0.5 + 5*0) / 100 = (22.5 + 18 + 10) / 100 = 0.505000
        UUID partialDoc = job(
            company,
            JOB_PARTIAL,
            "Hanoi",
            "ENTRY",
            "[" +
                reqObj(SKILL_SQL, "mvp-1", "REQUIRED") +
                "," +
                reqObj(SKILL_INDEX, "mvp-1", "REQUIRED") +
                "," +
                reqObj(SKILL_UNKNOWN, "mvp-1", "PREFERRED") +
                "]"
        );
        vector(partialDoc, MODEL, HASH, 0.6f, 0.8f, DIMENSIONS);

        // JOB_BAD_VEC: true mixed-dim (2-dim), float32 underflow, float32 overflow, and stale content_hash
        // vectors must all degrade semantic to UNAVAILABLE without triggering SQL dimension errors.
        UUID badVecDoc = job(company, JOB_BAD_VEC, "Hanoi", "SENIOR", "[]");
        vector(badVecDoc, MODEL, HASH, 1e-23f, 0f, DIMENSIONS);
        vector(badVecDoc, OTHER_MODEL, HASH, 1f, 0f, 2);
        vector(badVecDoc, MODEL, "1".repeat(64), 1f, 0f, DIMENSIONS);
        UUID overflowJob = fixture(5);
        UUID overflowDoc = job(company, overflowJob, "Hanoi", "SENIOR", "[]");
        vector(overflowDoc, MODEL, HASH, 1e20f, 0f, DIMENSIONS);
        UUID mixedDimSameModelJob = fixture(6);
        UUID mixedDimDoc = job(company, mixedDimSameModelJob, "Hanoi", "SENIOR", "[]");
        vector(mixedDimDoc, MODEL, HASH, 1f, 0f, 2);
        // experience MID vs SENIOR (0.5, w=20), other Hanoi vs Da Nang (0.0, w=5) -> (10)/25 = 0.400000

        // Ineligible jobs (draft, closed, disabled company, stale source_revision) must NEVER appear.
        seedIneligibleJobs(company);

        var page1 = ok(auth(get(RECOMMENDATIONS).param("limit", "2"), candidate));
        assertThat(jobIds(page1)).containsExactly(JOB_STRONG, JOB_PARTIAL);
        assertThat(page1.at("/items/0/scoringVersion").asText()).isEqualTo("match-v1");
        assertThat(page1.at("/items/0/fit/status").asText()).isEqualTo("AVAILABLE");
        assertThat(new BigDecimal(page1.at("/items/0/fit/score").asText())).isEqualByComparingTo("1.000000");
        assertThat(new BigDecimal(page1.at("/items/1/fit/score").asText())).isEqualByComparingTo("0.505000");
        assertThat(page1.at("/page/hasMore").asBoolean()).isTrue();
        String nextCursor = page1.at("/page/nextCursor").asText();

        // Cross-candidate cursor replay must be rejected with 400 INVALID_CURSOR.
        var otherCandidate = candidateWithProfile("Da Nang", "MID", false);
        error(auth(get(RECOMMENDATIONS).param("cursor", nextCursor), otherCandidate), 400, "INVALID_CURSOR");

        var page2 = ok(auth(get(RECOMMENDATIONS).param("limit", "5").param("cursor", nextCursor), candidate));
        assertThat(jobIds(page2)).containsExactly(JOB_BAD_VEC, overflowJob, mixedDimSameModelJob);
        for (int i = 0; i < 3; i++) {
            assertThat(new BigDecimal(page2.at("/items/" + i + "/fit/score").asText())).isEqualByComparingTo(
                "0.400000"
            );
            assertThat(page2.at("/items/" + i + "/fit/evidence").toString()).contains(
                "semantic: UNAVAILABLE"
            );
        }
        assertThat(page2.at("/page/hasMore").asBoolean()).isFalse();
        assertThat(page2.at("/page/nextCursor").isNull()).isTrue();

        // Incompatible profile_vec (stale source_revision) degrades semantic cleanly to UNAVAILABLE.
        db.update(
            "UPDATE search_document SET source_revision = 0 WHERE profile_id = ?",
            candidate.profileId()
        );
        var staleProfileVec = ok(auth(get(RECOMMENDATIONS).param("limit", "1"), candidate));
        assertThat(staleProfileVec.at("/items/0/fit/evidence").toString()).contains("semantic: UNAVAILABLE");

        // Mixed-dimension profile_vec (2-dim) also degrades semantic cleanly without pgvector error.
        db.update(
            "UPDATE search_document SET source_revision = 1 WHERE profile_id = ?",
            candidate.profileId()
        );
        db.update(
            "DELETE FROM embedding WHERE document_id IN (SELECT id FROM search_document WHERE profile_id = ?)",
            candidate.profileId()
        );
        UUID profileDoc = db.queryForObject(
            "SELECT id FROM search_document WHERE profile_id = ?",
            UUID.class,
            candidate.profileId()
        );
        vector(profileDoc, MODEL, HASH, 1f, 0f, 2);
        var mixedProfileVec = ok(auth(get(RECOMMENDATIONS).param("limit", "1"), candidate));
        assertThat(mixedProfileVec.at("/items/0/fit/evidence").toString()).contains("semantic: UNAVAILABLE");

        // activeModel == null live fallback executes cleanly without vector joins.
        doReturn(null).when(provider).activeEmbeddingModelSpace();
        var noActiveModel = ok(auth(get(RECOMMENDATIONS).param("limit", "1"), candidate));
        assertThat(noActiveModel.at("/items/0/fit/evidence").toString()).contains("semantic: UNAVAILABLE");
        doReturn(MODEL).when(provider).activeEmbeddingModelSpace();

        // Profile revision change invalidates prior recommendation cursor.
        db.update("UPDATE profile SET revision = revision + 1 WHERE id = ?", candidate.profileId());
        error(auth(get(RECOMMENDATIONS).param("cursor", nextCursor), candidate), 400, "INVALID_CURSOR");
        verify(provider, never()).embed(any());
    }

    @Test
    void handlesPrivateProfileWithoutEmbeddingsAndPreservesUnknownFitWhenZeroEvidenceExists()
        throws Exception {
        // Private candidate with NO experienceBand, NO location, NO search_document/embedding, and demo-1 SQL only.
        var candidate = candidateWithProfile(null, null, false);
        addSkillFact(candidate.profileId(), SKILL_SQL, "demo-1", "SUPPORTED", "SQL");
        addSkillFact(candidate.profileId(), SKILL_INDEX, "demo-1", "CONFIRMED_MISSING", "Indexing");

        UUID company = company(true);
        // JOB_STRONG matches demo-1 SQL + demo-1 INDEX + demo-1 UNKNOWN -> skill 1/2 = 0.500000, fit = 0.500000
        job(
            company,
            JOB_STRONG,
            "Da Nang",
            "MID",
            "[" +
                reqObj(SKILL_SQL, "demo-1", "REQUIRED") +
                "," +
                reqObj(SKILL_INDEX, "demo-1", "REQUIRED") +
                "," +
                reqObj(SKILL_UNKNOWN, "demo-1", "PREFERRED") +
                "]"
        );
        // JOB_UNKNOWN requires mvp-1 SQL (different taxonomy!) -> ZERO available components -> fit = UNKNOWN (null!)
        job(company, JOB_UNKNOWN, "Da Nang", "MID", reqJson(SKILL_SQL, "mvp-1", "REQUIRED"));

        var page = ok(auth(get(RECOMMENDATIONS), candidate));
        assertThat(jobIds(page)).containsExactly(JOB_STRONG, JOB_UNKNOWN);
        assertThat(page.at("/items/0/fit/status").asText()).isEqualTo("AVAILABLE");
        assertThat(new BigDecimal(page.at("/items/0/fit/score").asText())).isEqualByComparingTo("0.500000");
        assertThat(page.at("/items/0/fit/evidence").toString()).contains(
            "semantic: UNAVAILABLE",
            "experience: UNKNOWN",
            "other: UNKNOWN"
        );

        assertThat(page.at("/items/1/fit/status").asText()).isEqualTo("UNKNOWN");
        assertThat(page.at("/items/1/fit/score").isNull()).isTrue();
        verify(provider, never()).embed(any());
    }

    @Test
    void enforcesA1GuardsValidationAndRedacted503OnDatabaseFailure() throws Exception {
        var candidate = candidateWithProfile("Da Nang", "ENTRY", false);
        var recruiter = signIn("RECRUITER");
        var admin = signIn("ADMIN");
        var noProfile = signIn("CANDIDATE");

        error(get(RECOMMENDATIONS), 401, "UNAUTHENTICATED");
        error(auth(get(RECOMMENDATIONS), recruiter), 403, "ROLE_DENIED");
        error(auth(get(RECOMMENDATIONS), admin), 403, "ROLE_DENIED");
        error(auth(get(RECOMMENDATIONS), noProfile), 409, "INVALID_STATE");
        error(auth(get(RECOMMENDATIONS).param("mode", "HYBRID"), candidate), 422, "INVALID_VALUE");
        var unknownParamRes = read(
            send(auth(get(RECOMMENDATIONS).param("secretParam", "1"), candidate))
                .andExpect(status().is(422))
                .andReturn()
                .getResponse()
        );
        assertThat(unknownParamRes.path("errorCode").asText()).isEqualTo("INVALID_VALUE");
        assertThat(unknownParamRes.toString()).doesNotContain("secretParam");
        error(auth(get(RECOMMENDATIONS).param("limit", "101"), candidate), 422, "INVALID_VALUE");
        error(
            auth(get(RECOMMENDATIONS).param("cursor", "tampered.cursor"), candidate),
            400,
            "INVALID_CURSOR"
        );

        // Revoked profile must yield 409 INVALID_STATE.
        var revokedCandidate = candidateWithProfile("Da Nang", "ENTRY", false);
        db.update(
            "UPDATE profile SET revoked_at = clock_timestamp() WHERE id = ?",
            revokedCandidate.profileId()
        );
        error(auth(get(RECOMMENDATIONS), revokedCandidate), 409, "INVALID_STATE");

        Object target = AopTestUtils.getUltimateTargetObject(matchingRepository);
        Object stub = doThrow(new DataAccessResourceFailureException("private match SQL error")).when(target);
        ReflectionTestUtils.invokeMethod(
            stub,
            "loadEligibleJobCandidates",
            any(),
            any(),
            org.mockito.ArgumentMatchers.anyInt()
        );
        var response = send(auth(get(RECOMMENDATIONS), candidate))
            .andExpect(status().is(503))
            .andReturn()
            .getResponse();
        var error = read(response);
        assertThat(error.path("errorCode").asText()).isEqualTo("SEARCH_UNAVAILABLE");
        assertThat(error.path("message").asText()).isEqualTo("Search temporarily unavailable.");
        assertThat(error.path("retryable").asBoolean()).isTrue();
        assertThat(response.getHeaders("Retry-After")).containsExactly("5");
        assertThat(error.toString()).doesNotContain("private match SQL error");
        verify(provider, never()).embed(any());
    }

    private void seedIneligibleJobs(UUID company) {
        UUID draft = fixture(10);
        job(company, draft, "Da Nang", "MID", "[]");
        db.update("UPDATE job SET state = 'DRAFT' WHERE id = ?", draft);
        UUID closed = fixture(11);
        job(company, closed, "Da Nang", "MID", "[]");
        db.update("UPDATE job SET state = 'CLOSED', closed_at = clock_timestamp() WHERE id = ?", closed);
        UUID stale = fixture(12);
        UUID staleDoc = job(company, stale, "Da Nang", "MID", "[]");
        db.update("UPDATE search_document SET source_revision = 0 WHERE id = ?", staleDoc);
        job(company(false), fixture(13), "Da Nang", "MID", "[]");
    }

    private UUID company(boolean enabled) {
        UUID id = UUID.randomUUID();
        companies.add(id);
        db.update(
            "INSERT INTO company(id, name, description, enabled) VALUES (?, 'Matching fixture co', '', ?)",
            id,
            enabled
        );
        return id;
    }

    private UUID job(UUID company, UUID id, String location, String band, String requirementsJson) {
        db.update(
            """
            INSERT INTO job(id, company_id, title, description, requirements_text, requirements, location,
                            employment_type, experience_band, state, published_at, cleared_content_revision)
            VALUES (?, ?, 'Synthetic Matching Role', 'Description', 'Requirements', ?::jsonb, ?,
                    'FULL_TIME', ?, 'PUBLISHED', clock_timestamp(), 1)
            """,
            id,
            company,
            requirementsJson,
            location,
            band
        );
        UUID docId = UUID.randomUUID();
        db.update(
            """
            INSERT INTO search_document(id, job_id, authorized_text, source_revision, content_hash,
               fts_vector, projection_version, canonical_skill_ids, location, experience_band, employment_type)
            VALUES (?, ?, '[]', 1, ?, to_tsvector('simple', 'match'), 'v2', '{}'::uuid[], ?, ?, 'FULL_TIME')
            """,
            docId,
            id,
            HASH,
            location,
            band
        );
        return docId;
    }

    private CandidateActor candidateWithProfile(String location, String band, boolean embedded)
        throws Exception {
        var actor = signIn("CANDIDATE");
        UUID profileId = UUID.randomUUID();
        profileIds.add(profileId);
        String proof = embedded
            ? provenance.computeHash(actor.id(), profileId, "Synthetic Match Candidate", location, band)
            : null;
        db.update(
            """
            INSERT INTO profile(id, account_id, headline, location, experience_band, synthetic_fixture,
                                fixture_provenance_hash, discovery_opt_in, revision)
            VALUES (?, ?, 'Synthetic Match Candidate', ?, ?, ?, ?, ?, 1)
            """,
            profileId,
            actor.id(),
            location,
            band,
            embedded,
            proof,
            embedded
        );
        if (embedded) {
            UUID docId = UUID.randomUUID();
            db.update(
                """
                INSERT INTO search_document(id, profile_id, authorized_text, source_revision, content_hash,
                   fts_vector, projection_version, canonical_skill_ids, location, experience_band)
                VALUES (?, ?, '[]', 1, ?, to_tsvector('simple', 'match'), 'v2', '{}'::uuid[], ?, ?)
                """,
                docId,
                profileId,
                HASH,
                location,
                band
            );
            vector(docId, MODEL, HASH, 1f, 0f, DIMENSIONS);
        }
        return new CandidateActor(actor.id(), actor.token(), profileId);
    }

    private void addSkillFact(UUID profileId, UUID skillId, String taxonomy, String status, String value) {
        db.update(
            """
            INSERT INTO profile_fact(id, profile_id, fact_type, canonical_skill_id, taxonomy_version,
                                     assertion_status, value, provenance_kind)
            VALUES (?, ?, 'SKILL', ?, ?, ?, ?, 'OWNER_AUTHORED')
            """,
            UUID.randomUUID(),
            profileId,
            skillId,
            taxonomy,
            status,
            value
        );
    }

    private void vector(UUID document, String model, String hash, float x, float y, int dimensions) {
        String literal = "[" + x + "," + y + ",0".repeat(dimensions - 2) + "]";
        db.update(
            "INSERT INTO embedding(document_id, model_version, content_hash, vec, dimensions) VALUES (?, ?, ?, ?::vector, ?)",
            document,
            model,
            hash,
            literal,
            dimensions
        );
    }

    private Actor signIn(String role) throws Exception {
        String login = "match-it-" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();
        UUID id = accounts.provision(login, password, role);
        accountIds.add(id);
        var response = send(
            post("/api/v1/auth/sessions")
                .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("login", login, "password", password)))
        )
            .andExpect(status().isOk())
            .andReturn()
            .getResponse();
        return new Actor(id, json.readTree(response.getContentAsByteArray()).path("accessToken").asText());
    }

    private static String reqJson(UUID skillId, String taxonomy, String priority) {
        return "[" + reqObj(skillId, taxonomy, priority) + "]";
    }

    private static String reqObj(UUID skillId, String taxonomy, String priority) {
        return (
            "{\"canonicalSkillId\":\"" +
            skillId +
            "\",\"taxonomyVersion\":\"" +
            taxonomy +
            "\",\"priority\":\"" +
            priority +
            "\"}"
        );
    }

    private static UUID fixture(int suffix) {
        return new UUID(0x3400000000004000L, 0x8000000000000000L + suffix);
    }

    private static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, Actor actor) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + actor.token());
    }

    private static MockHttpServletRequestBuilder auth(
        MockHttpServletRequestBuilder request,
        CandidateActor actor
    ) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + actor.token());
    }

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(
            request.with(req -> {
                req.setRemoteAddr(UUID.randomUUID().toString());
                return req;
            })
        );
    }

    private JsonNode ok(MockHttpServletRequestBuilder request) throws Exception {
        return read(send(request).andExpect(status().isOk()).andReturn().getResponse());
    }

    private JsonNode read(org.springframework.mock.web.MockHttpServletResponse response) throws Exception {
        assertThat(response.getHeaders(HttpHeaders.CACHE_CONTROL)).containsExactly("no-store");
        return json.readTree(response.getContentAsByteArray());
    }

    private void error(MockHttpServletRequestBuilder request, int statusCode, String code) throws Exception {
        var result = read(send(request).andExpect(status().is(statusCode)).andReturn().getResponse());
        assertThat(result.path("errorCode").asText()).isEqualTo(code);
    }

    private static List<UUID> jobIds(JsonNode page) {
        return StreamSupport.stream(page.path("items").spliterator(), false)
            .map(item -> UUID.fromString(item.at("/job/jobId").asText()))
            .toList();
    }

    private record Actor(UUID id, String token) {}

    private record CandidateActor(UUID id, String token, UUID profileId) {}
}
