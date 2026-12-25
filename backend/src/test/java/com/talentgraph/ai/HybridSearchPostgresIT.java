package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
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
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingRequest;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingResponse;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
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
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Tag("postgres-it")
@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class HybridSearchPostgresIT {

    private static final String JOBS = "/api/v1/search/jobs";
    private static final String PUBLIC_JOBS = "/api/v1/jobs";
    private static final String QUERY = "hybridtopazneedle";
    private static final String LOCATION = "TG033 Topaz %_\\ West";
    private static final String SIMILAR_LOCATION = "TG033 Topaz AX\\ West";
    private static final String MODEL = "mock:hash-1536:v1:1536";
    private static final String OTHER_MODEL = "mock:other-1536:v1:1536";
    private static final String HASH = "0".repeat(64);
    private static final int DIMENSIONS = 1536;
    private static final UUID JOB_BOTH = fixture(1);
    private static final UUID JOB_KW_ONLY = fixture(2);
    private static final UUID JOB_SEM_ONLY = fixture(3);
    private static final UUID JOB_TIE_LOW = UUID.fromString("03300000-0000-4000-8000-000000000004");
    private static final UUID JOB_TIE_HIGH = UUID.fromString("93300000-0000-4000-8000-000000000005");
    private static final UUID SKILL_A = fixture(50);
    private static final UUID SKILL_B = fixture(51);
    private static final String BOTH_SKILLS = "{" + SKILL_A + "," + SKILL_B + "}";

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

    @MockitoSpyBean(name = "jdbcKeywordSearchRepository")
    Object keywordRepository;

    @MockitoSpyBean(name = "jdbcSemanticSearchRepository")
    Object semanticRepository;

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
            db.update("DELETE FROM membership WHERE company_id = ?", id);
            db.update("DELETE FROM job WHERE company_id = ?", id);
            db.update("DELETE FROM company WHERE id = ?", id);
        }
        for (UUID id : accountIds) {
            db.update("DELETE FROM session WHERE account_id = ?", id);
            db.update("DELETE FROM account WHERE id = ?", id);
        }
    }

    @Test
    void fusesKeywordAndSemanticListsWithExactRrfOrderUnsignedTieBreakAndKeysetPagination() throws Exception {
        var candidate = candidateWithProfile();
        seedHybridJobs();
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return success();
        })
            .when(provider)
            .embed(any());

        // Keyword list: [JOB_KW_ONLY(1, 3x), JOB_BOTH(2, 2x), JOB_TIE_LOW(3, 1x), JOB_TIE_HIGH(4, 1x)]
        // Semantic list: [JOB_SEM_ONLY(1, vec=[1,0]), JOB_BOTH(2, vec=[0.8,0.6]),
        //                 JOB_TIE_HIGH(3, vec=[0,1]), JOB_TIE_LOW(4, vec=[0,-1])]
        // Exact RRF scores:
        //   JOB_BOTH     = 1/62 + 1/62 = 1/31      (0.032258) -> #1 (beats both single-list #1s!)
        //   JOB_TIE_LOW  = 1/63 + 1/64 = 127/4032  (0.031498) -> #2 (ties JOB_TIE_HIGH -> 0330... < 9330... unsigned!)
        //   JOB_TIE_HIGH = 1/64 + 1/63 = 127/4032  (0.031498) -> #3
        //   JOB_KW_ONLY  = 1/61                    (0.016393) -> #4 (ties JOB_SEM_ONLY -> fixture(2) < fixture(3))
        //   JOB_SEM_ONLY = 1/61                    (0.016393) -> #5
        var expected = List.of(JOB_BOTH, JOB_TIE_LOW, JOB_TIE_HIGH, JOB_KW_ONLY, JOB_SEM_ONLY);

        // Confirm keyword-only and semantic-only have distinct orders from the fused RRF order.
        assertThat(
            ids(ok(search(JOBS, candidate, QUERY).param("mode", "KEYWORD_ONLY")), "jobId")
        ).containsExactly(JOB_KW_ONLY, JOB_BOTH, JOB_TIE_LOW, JOB_TIE_HIGH);
        assertThat(
            ids(ok(search(JOBS, candidate, QUERY).param("mode", "SEMANTIC_ONLY")), "jobId")
        ).containsExactly(JOB_SEM_ONLY, JOB_BOTH, JOB_TIE_HIGH, JOB_TIE_LOW);

        // Default omitted mode and explicit mode=HYBRID paginate identically across limits 1 and 2.
        for (int limit : List.of(1, 2)) {
            assertThat(pagedHybrid(JOBS, candidate, QUERY, "jobId", limit, false)).isEqualTo(expected);
        }
        assertThat(pagedHybrid(JOBS, candidate, QUERY, "jobId", 2, true)).isEqualTo(expected);
        // Contact email is stripped before outbound embedding and never matches redacted FTS vectors.
        String withContact = QUERY + " demo@example.invalid";
        assertThat(pagedHybrid(JOBS, candidate, withContact, "jobId", 2, false)).containsExactly(
            JOB_SEM_ONLY,
            JOB_BOTH,
            JOB_TIE_HIGH,
            JOB_TIE_LOW
        );

        var calls = ArgumentCaptor.forClass(EmbeddingRequest.class);
        verify(provider, org.mockito.Mockito.atLeastOnce()).embed(calls.capture());
        assertThat(calls.getAllValues()).allSatisfy(request -> {
            assertThat(request.redactedCanonicalText()).isEqualTo(QUERY);
            assertThat(request.requestedModelSpace()).isEqualTo(MODEL);
            assertThat(request.expectedDimensions()).isEqualTo(DIMENSIONS);
            assertThat(request.operationKey()).matches("[0-9a-f-]{36}:1");
        });
        assertThat(calls.getAllValues()).extracting(EmbeddingRequest::operationKey).doesNotHaveDuplicates();
    }

    @Test
    void querylessHybridFusesWithoutCallingProviderAndAppliesIdenticalFilters() throws Exception {
        var candidate = candidateWithProfile();
        var company = company(true);
        // JOB_KW_ONLY (id 2) has no vector; JOB_SEM_ONLY (id 3) has a compatible vector -> RRF puts id 3 first.
        job(company, JOB_KW_ONLY, 1, LOCATION, "INTERN", "ENTRY", BOTH_SKILLS);
        UUID embeddedDoc = job(
            company,
            JOB_SEM_ONLY,
            1,
            SIMILAR_LOCATION,
            "FULL_TIME",
            "SENIOR",
            "{" + SKILL_A + "}"
        );
        vector(embeddedDoc, MODEL, HASH, 1, 0, DIMENSIONS);

        assertThat(pagedHybrid(JOBS, candidate, null, "jobId", 1, true)).containsExactly(
            JOB_SEM_ONLY,
            JOB_KW_ONLY
        );
        var filtered = ok(
            search(JOBS, candidate, null, "%_\\ wEsT")
                .param("mode", "HYBRID")
                .param("skills", SKILL_A.toString(), SKILL_B.toString())
                .param("experienceBand", "ENTRY")
                .param("employmentType", "INTERN")
        );
        assertHybrid(filtered);
        assertThat(ids(filtered, "jobId")).containsExactly(JOB_KW_ONLY);
        verify(provider, never()).embed(any());
    }

    @Test
    void fusesOptedInProfilesWithAllowlistedProjectionParityAndExcludesIneligibleRows() throws Exception {
        var recruiter = signIn("RECRUITER");
        var company = company(true);
        addMember(company, recruiter);
        // PROFILE 1: kw=2x + vec=[0.8, 0.6] -> appears in both -> #1
        // PROFILE 2: kw=3x, no vector -> kw rank 1 only -> #2
        // PROFILE 3: kw=0x, vec=[1, 0] -> sem rank 1 only -> #3 (ties #2 -> fixture(2) < fixture(3))
        profile(JOB_BOTH, 2, 0.8f, 0.6f, true, BOTH_SKILLS, LOCATION);
        profile(JOB_KW_ONLY, 3, 0f, 0f, false, BOTH_SKILLS, LOCATION);
        profile(JOB_SEM_ONLY, 0, 1f, 0f, true, "{" + SKILL_A + "}", SIMILAR_LOCATION);
        // Underflow, overflow, mixed-dim vectors should never surface via semantic list
        UUID badVecProfile = fixture(12);
        profile(badVecProfile, 0, 1e-23f, 0f, true, BOTH_SKILLS, LOCATION);
        UUID ovfVecProfile = fixture(13);
        profile(ovfVecProfile, 0, 1e20f, 0f, true, BOTH_SKILLS, LOCATION);

        doReturn(success()).when(provider).embed(any());
        var expected = List.of(JOB_BOTH, JOB_KW_ONLY, JOB_SEM_ONLY);
        assertThat(pagedHybrid(profiles(company), recruiter, QUERY, "profileId", 1, true)).isEqualTo(
            expected
        );

        var page = ok(search(profiles(company), recruiter, QUERY).param("mode", "HYBRID"));
        assertHybrid(page);
        var item = page.at("/items/0");
        assertThat(item).isEqualTo(
            ok(auth(get("/api/v1/companies/" + company + "/profiles/" + JOB_BOTH), recruiter))
        );
        assertThat(item.has("accountId")).isFalse();
        assertThat(item.has("login")).isFalse();
    }

    @Test
    void degradesToKeywordFallbackOnSemanticFailureAndRejectsHybridFallbackCursorTransitions()
        throws Exception {
        var candidate = candidateWithProfile();
        seedHybridJobs();
        doReturn(success()).when(provider).embed(any());

        String hybridCursor = cursor(
            ok(search(JOBS, candidate, QUERY).param("mode", "HYBRID").param("limit", "1"))
        );
        // Semantic SQL outage cannot continue a hybrid cursor and triggers KEYWORD_FALLBACK for fresh queries.
        Object semTarget = AopTestUtils.getUltimateTargetObject(semanticRepository);
        Object semStub = doThrow(new DataAccessResourceFailureException("private semantic SQL")).when(
            semTarget
        );
        ReflectionTestUtils.invokeMethod(semStub, "jobIds", any(), any(), anyInt(), any(), anyInt());

        invalidCursor(search(JOBS, candidate, QUERY).param("mode", "HYBRID"), hybridCursor);
        var fallbackPage1 = ok(search(JOBS, candidate, QUERY).param("mode", "HYBRID").param("limit", "1"));
        assertFallback(fallbackPage1);
        assertThat(ids(fallbackPage1, "jobId")).containsExactly(JOB_KW_ONLY);
        String fallbackCursor = cursor(fallbackPage1);

        // Provider outage continues fallback cursor cleanly.
        doReturn(EmbeddingResponse.gateDenied("BUDGET_EXECUTION_GATE_DISABLED", MODEL, "mock"))
            .when(provider)
            .embed(any());
        var fallbackPage2 = ok(
            search(JOBS, candidate, QUERY)
                .param("mode", "HYBRID")
                .param("cursor", fallbackCursor)
                .param("limit", "1")
        );
        assertFallback(fallbackPage2);
        assertThat(ids(fallbackPage2, "jobId")).containsExactly(JOB_BOTH);

        // Once semantic recovers, fallback cursor is rejected cleanly with 400 INVALID_CURSOR.
        doReturn(success()).when(provider).embed(any());
        invalidCursor(search(JOBS, candidate, QUERY).param("mode", "HYBRID"), fallbackCursor);

        // Model change rejects hybrid cursor before provider dispatch.
        clearInvocations(provider);
        doReturn(OTHER_MODEL).when(provider).activeEmbeddingModelSpace();
        invalidCursor(search(JOBS, candidate, QUERY).param("mode", "HYBRID"), hybridCursor);
        verify(provider, never()).embed(any());
    }

    @Test
    void keywordOutageDuringHybridReturns503AndPublicBrowseRemainsKeywordOnly() throws Exception {
        var candidate = candidateWithProfile();
        seedHybridJobs();
        Object kwTarget = AopTestUtils.getUltimateTargetObject(keywordRepository);
        Object kwStub = doThrow(new DataAccessResourceFailureException("private keyword SQL")).when(kwTarget);
        ReflectionTestUtils.invokeMethod(kwStub, "jobIds", any(), anyInt());
        doReturn(success()).when(provider).embed(any());

        var response = send(search(JOBS, candidate, QUERY).param("mode", "HYBRID"))
            .andExpect(status().is(503))
            .andReturn()
            .getResponse();
        var error = read(response);
        assertThat(error.path("errorCode").asText()).isEqualTo("SEARCH_UNAVAILABLE");
        assertThat(error.path("message").asText()).isEqualTo("Search temporarily unavailable.");
        assertThat(error.path("retryable").asBoolean()).isTrue();
        assertThat(response.getHeaders("Retry-After")).containsExactly("5");
        assertThat(error.toString()).doesNotContain("private keyword SQL", QUERY);

        clearInvocations(provider);
        assertThat(ids(ok(get(PUBLIC_JOBS).param("query", QUERY)), "jobId")).contains(JOB_KW_ONLY);
        error(get(PUBLIC_JOBS).param("mode", "HYBRID"), 400, "INVALID_REQUEST");
        verify(provider, never()).embed(any());
    }

    @ParameterizedTest
    @EnumSource(Revocation.class)
    void rechecksCandidateAccessAfterProviderReturnsInHybridMode(Revocation change) throws Exception {
        var candidate = candidateWithProfile();
        seedHybridJobs();
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            switch (change) {
                case SESSION -> db.update(
                    "UPDATE session SET revoked_at = clock_timestamp() WHERE account_id = ?",
                    candidate.id()
                );
                case ACCOUNT -> db.update("UPDATE account SET enabled = FALSE WHERE id = ?", candidate.id());
                case PROFILE -> db.update(
                    "UPDATE profile SET revoked_at = clock_timestamp() WHERE account_id = ?",
                    candidate.id()
                );
            }
            return success();
        })
            .when(provider)
            .embed(any());

        if (change == Revocation.PROFILE) {
            error(search(JOBS, candidate, QUERY).param("mode", "HYBRID"), 409, "INVALID_STATE");
        } else {
            error(search(JOBS, candidate, QUERY).param("mode", "HYBRID"), 401, "UNAUTHENTICATED");
        }
    }

    private enum Revocation {
        SESSION,
        ACCOUNT,
        PROFILE,
    }

    private void seedHybridJobs() {
        var company = company(true);
        job(company, JOB_KW_ONLY, 3, LOCATION, "INTERN", "ENTRY", BOTH_SKILLS);
        vector(
            job(company, JOB_BOTH, 2, LOCATION, "FULL_TIME", "MID", BOTH_SKILLS),
            MODEL,
            HASH,
            0.8f,
            0.6f,
            DIMENSIONS
        );
        vector(
            job(company, JOB_SEM_ONLY, 0, LOCATION, "FULL_TIME", "SENIOR", BOTH_SKILLS),
            MODEL,
            HASH,
            1f,
            0f,
            DIMENSIONS
        );
        vector(
            job(company, JOB_TIE_LOW, 1, LOCATION, "INTERN", "ENTRY", BOTH_SKILLS),
            MODEL,
            HASH,
            0f,
            1f,
            DIMENSIONS
        );
        vector(
            job(company, JOB_TIE_HIGH, 1, LOCATION, "INTERN", "ENTRY", BOTH_SKILLS),
            MODEL,
            HASH,
            0.6f,
            0.8f,
            DIMENSIONS
        );
    }

    private UUID company(boolean enabled) {
        UUID id = UUID.randomUUID();
        companies.add(id);
        db.update(
            "INSERT INTO company(id, name, description, enabled) VALUES (?, 'Hybrid fixture', '', ?)",
            id,
            enabled
        );
        return id;
    }

    private void addMember(UUID company, Actor recruiter) {
        db.update("INSERT INTO membership(company_id, account_id) VALUES (?, ?)", company, recruiter.id());
    }

    private UUID job(
        UUID company,
        UUID id,
        int keywordFrequency,
        String location,
        String employment,
        String band,
        String skills
    ) {
        String text = keywordFrequency == 0
            ? "unrelatedrole"
            : (QUERY + " ").repeat(keywordFrequency).strip();
        db.update(
            """
            INSERT INTO job(id, company_id, title, description, requirements_text, location,
                            employment_type, experience_band, state, published_at, cleared_content_revision)
            VALUES (?, ?, ?, 'Fixture role', 'Fixture requirements', ?, ?, ?, 'PUBLISHED', clock_timestamp(), 1)
            """,
            id,
            company,
            text,
            location,
            employment,
            band
        );
        return projection(id, null, text, location, employment, band, skills);
    }

    private void profile(
        UUID profile,
        int keywordFrequency,
        float x,
        float y,
        boolean withVector,
        String skills,
        String location
    ) {
        UUID account = UUID.randomUUID();
        accountIds.add(account);
        profileIds.add(profile);
        String headline = keywordFrequency == 0
            ? "unrelatedprofile"
            : (QUERY + " ").repeat(keywordFrequency).strip();
        db.update(
            "INSERT INTO account(id, login, password_digest, role) VALUES (?, ?, 'unused', 'CANDIDATE')",
            account,
            "hybrid-profile-" + account
        );
        db.update(
            """
            INSERT INTO profile(id, account_id, headline, location, experience_band, synthetic_fixture,
                                fixture_provenance_hash, discovery_opt_in, revision)
            VALUES (?, ?, ?, ?, 'ENTRY', TRUE, ?, TRUE, 1)
            """,
            profile,
            account,
            headline,
            location,
            provenance.computeHash(account, profile, headline, location, "ENTRY")
        );
        db.update(
            """
            INSERT INTO profile_fact(id, profile_id, fact_type, canonical_skill_id, taxonomy_version,
                                     assertion_status, value, provenance_kind)
            VALUES (?, ?, 'SKILL', ?, 'mvp-1', 'SUPPORTED', 'Fixture skill', 'OWNER_AUTHORED')
            """,
            UUID.randomUUID(),
            profile,
            SKILL_A
        );
        UUID doc = projection(null, profile, headline, location, null, "ENTRY", skills);
        if (withVector) vector(doc, MODEL, HASH, x, y, DIMENSIONS);
    }

    private UUID projection(
        UUID job,
        UUID profile,
        String ftsText,
        String location,
        String employment,
        String band,
        String skills
    ) {
        UUID id = UUID.randomUUID();
        db.update(
            """
            INSERT INTO search_document(id, job_id, profile_id, authorized_text, source_revision, content_hash,
               fts_vector, projection_version, canonical_skill_ids, location, experience_band, employment_type)
            VALUES (?, ?, ?, '[]', 1, ?, to_tsvector('simple', ?), 'v2', ?::uuid[], ?, ?, ?)
            """,
            id,
            job,
            profile,
            HASH,
            ftsText,
            skills,
            location,
            band,
            employment
        );
        return id;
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
        String login = "hybrid-it-" + UUID.randomUUID();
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

    private Actor candidateWithProfile() throws Exception {
        var actor = signIn("CANDIDATE");
        UUID id = UUID.randomUUID();
        profileIds.add(id);
        db.update(
            "INSERT INTO profile(id, account_id, headline) VALUES (?, ?, 'Hybrid search owner')",
            id,
            actor.id()
        );
        return actor;
    }

    private List<UUID> pagedHybrid(
        String route,
        Actor actor,
        String query,
        String key,
        int limit,
        boolean explicitMode
    ) throws Exception {
        var results = new ArrayList<UUID>();
        String after = null;
        for (int n = 0; n < 8; n++) {
            var request = search(route, actor, query).param("limit", Integer.toString(limit));
            if (explicitMode) request.param("mode", "HYBRID");
            if (after != null) request.param("cursor", after);
            var page = ok(request);
            assertHybrid(page);
            results.addAll(ids(page, key));
            if (!page.at("/page/hasMore").asBoolean()) {
                assertThat(page.at("/page/nextCursor").isNull()).isTrue();
                return results;
            }
            after = cursor(page);
        }
        throw new AssertionError("Unexpected extra hybrid fixture page");
    }

    private static EmbeddingResponse success() {
        float[] vec = new float[DIMENSIONS];
        vec[0] = 1;
        return EmbeddingResponse.success(
            vec,
            MODEL,
            "mock",
            1,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            false,
            null
        );
    }

    private static UUID fixture(int suffix) {
        return new UUID(0x3300000000004000L, 0x8000000000000000L + suffix);
    }

    private static String profiles(UUID company) {
        return "/api/v1/companies/" + company + "/search/profiles";
    }

    private static MockHttpServletRequestBuilder search(String route, Actor actor, String query) {
        return search(route, actor, query, "TG033 Topaz");
    }

    private static MockHttpServletRequestBuilder search(
        String route,
        Actor actor,
        String query,
        String location
    ) {
        var request = auth(get(route), actor).param("location", location);
        return query == null ? request : request.param("query", query);
    }

    private static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, Actor actor) {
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

    private void invalidCursor(MockHttpServletRequestBuilder request, String token) throws Exception {
        error(request.param("cursor", token), 400, "INVALID_CURSOR");
    }

    private static String cursor(JsonNode page) {
        assertThat(page.at("/page/hasMore").asBoolean()).isTrue();
        String cursor = page.at("/page/nextCursor").asText();
        assertThat(cursor).isNotBlank();
        return cursor;
    }

    private static List<UUID> ids(JsonNode page, String key) {
        return StreamSupport.stream(page.path("items").spliterator(), false)
            .map(item -> UUID.fromString(item.path(key).asText()))
            .toList();
    }

    private static void assertHybrid(JsonNode page) {
        assertThat(page.path("retrievalMode").asText()).isEqualTo("HYBRID");
        assertThat(page.path("degraded").asBoolean()).isFalse();
        assertThat(page.path("degradedReason").isNull()).isTrue();
        assertThat(page.path("scoringVersion").asText()).isEqualTo("hybrid-rrf-1");
        assertThat(page.path("modelVersion").asText()).isEqualTo(MODEL);
    }

    private static void assertFallback(JsonNode page) {
        assertThat(page.path("retrievalMode").asText()).isEqualTo("KEYWORD_FALLBACK");
        assertThat(page.path("degraded").asBoolean()).isTrue();
        assertThat(page.path("degradedReason").asText()).isEqualTo("SEMANTIC_UNAVAILABLE");
        assertThat(page.path("scoringVersion").asText()).isEqualTo("keyword-fts-1");
        assertThat(page.path("modelVersion").isNull()).isTrue();
    }

    private record Actor(UUID id, String token) {}
}
