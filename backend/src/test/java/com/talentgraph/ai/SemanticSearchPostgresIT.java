package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
class SemanticSearchPostgresIT {

    private static final String JOBS = "/api/v1/search/jobs";
    private static final String PUBLIC_JOBS = "/api/v1/jobs";
    private static final String QUERY = "semanticquartzneedle";
    private static final String LOCATION = "TG032 Quartz %_\\ East";
    private static final String SIMILAR_LOCATION = "TG032 Quartz AX\\ East";
    private static final String SEMANTIC = "SEMANTIC_ONLY";
    private static final String MODEL = "mock:hash-1536:v1:1536";
    private static final String OTHER_MODEL = "mock:other-1536:v1:1536";
    private static final String HASH = "0".repeat(64);
    private static final int DIMENSIONS = 1536;
    private static final UUID A = fixture(1);
    private static final UUID B = fixture(2);
    private static final UUID TOP = fixture(3);
    private static final UUID LAST = fixture(4);
    private static final UUID SKILL_A = fixture(50);
    private static final UUID SKILL_B = fixture(51);
    private static final String BOTH = "{" + SKILL_A + "," + SKILL_B + "}";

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
    void ranksExactCosineAcrossTiedKeysetPagesAndRedactsTheOutboundQuery() throws Exception {
        var candidate = candidateWithProfile();
        seedRankedJobs();
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return success();
        })
            .when(provider)
            .embed(any());
        String withContact = QUERY + " demo@example.invalid";
        for (int limit : List.of(1, 2)) {
            assertThat(paged(JOBS, candidate, withContact, "jobId", limit)).containsExactly(TOP, A, B, LAST);
        }
        var calls = ArgumentCaptor.forClass(EmbeddingRequest.class);
        verify(provider, times(6)).embed(calls.capture());
        assertThat(calls.getAllValues()).allSatisfy(request -> {
            assertThat(request.redactedCanonicalText()).isEqualTo(QUERY);
            assertThat(request.requestedModelSpace()).isEqualTo(MODEL);
            assertThat(request.expectedDimensions()).isEqualTo(DIMENSIONS);
            assertThat(request.operationKey()).matches("[0-9a-f-]{36}:1");
        });
        assertThat(calls.getAllValues()).extracting(EmbeddingRequest::operationKey).doesNotHaveDuplicates();
    }

    @Test
    void querylessSemanticPagesByIdAndSharesJobFiltersWithKeyword() throws Exception {
        var candidate = candidateWithProfile();
        seedRankedJobs();
        assertThat(paged(JOBS, candidate, null, "jobId", 1)).containsExactly(A, B, TOP, LAST);
        for (String mode : List.of(SEMANTIC, "KEYWORD_ONLY")) {
            JsonNode result = ok(
                search(JOBS, candidate, null, "%_\\ eAsT")
                    .param("mode", mode)
                    .param("skills", SKILL_A.toString(), SKILL_B.toString())
                    .param("experienceBand", "ENTRY")
                    .param("employmentType", "INTERN")
            );
            assertThat(ids(result, "jobId")).containsExactly(A);
        }
        verify(provider, never()).embed(any());
    }

    @Test
    void excludesIncompatibleAndStaleRowsBeforeRanking() throws Exception {
        var candidate = candidateWithProfile();
        var company = company(true);
        UUID healthy = job(company, TOP);
        vector(healthy, MODEL, HASH, 1, 0, DIMENSIONS);
        job(company, A);
        vector(job(company, B), OTHER_MODEL, HASH, 1, 0, DIMENSIONS);
        vector(job(company, LAST), MODEL, HASH, 1, 0, 2);
        vector(job(company, fixture(5)), MODEL, "1".repeat(64), 1, 0, DIMENSIONS);
        vector(job(company, fixture(12)), MODEL, HASH, 1e-23f, 0f, DIMENSIONS);
        vector(job(company, fixture(13)), MODEL, HASH, 0f, 1e-23f, DIMENSIONS);
        vector(job(company, fixture(14)), MODEL, HASH, 1e20f, 0f, DIMENSIONS);
        seedIneligibleJobs(company);
        doReturn(success()).when(provider).embed(any());
        var results = ok(semantic(JOBS, candidate, QUERY));
        assertSemantic(results);
        assertThat(ids(results, "jobId")).containsExactly(TOP);
        db.update("DELETE FROM embedding WHERE document_id = ?", healthy);
        JsonNode empty = ok(semantic(JOBS, candidate, QUERY));
        assertSemantic(empty);
        assertThat(ids(empty, "jobId")).isEmpty();
    }

    @Test
    void ranksOptedInProfilesAndReturnsTheSameProjectionAsDirectDetail() throws Exception {
        var recruiter = signIn("RECRUITER");
        var company = company(true);
        addMember(company, recruiter);
        profile(A, 0, 1, BOTH, LOCATION);
        profile(B, 0, -1, BOTH, SIMILAR_LOCATION);
        profile(TOP, 1, 0, "{" + SKILL_A + "}", LOCATION);
        doReturn(success()).when(provider).embed(any());
        assertThat(paged(profiles(company), recruiter, QUERY, "profileId", 1)).containsExactly(TOP, A, B);
        var match = ok(
            search(profiles(company), recruiter, QUERY, "%_\\ eAsT")
                .param("mode", SEMANTIC)
                .param("skills", SKILL_A.toString(), SKILL_B.toString())
                .param("experienceBand", "ENTRY")
        );
        assertThat(ids(match, "profileId")).containsExactly(A);
        var item = match.at("/items/0");
        assertThat(item).isEqualTo(
            ok(auth(get("/api/v1/companies/" + company + "/profiles/" + A), recruiter))
        );
        assertThat(item.has("accountId")).isFalse();
        assertThat(item.has("login")).isFalse();
    }

    @Test
    void refusesInvalidPreflightRequestsAndPublicBrowseKeepsZeroDispatch() throws Exception {
        var candidate = candidateWithProfile();
        var recruiter = signIn("RECRUITER");
        var company = company(true);
        addMember(company, recruiter);
        seedRankedJobs();
        error(get(JOBS).param("mode", SEMANTIC).param("query", QUERY), 401, "UNAUTHENTICATED");
        error(semantic(JOBS, recruiter, QUERY), 403, "ROLE_DENIED");
        error(semantic(JOBS, signIn("CANDIDATE"), QUERY), 409, "INVALID_STATE");
        error(get(profiles(company)).param("mode", SEMANTIC).param("query", QUERY), 401, "UNAUTHENTICATED");
        error(semantic(profiles(company), candidate, QUERY), 403, "ROLE_DENIED");
        error(semantic(profiles(company(true)), recruiter, QUERY), 404, "NOT_FOUND");
        error(
            semantic(profiles(company), recruiter, QUERY).param("employmentType", "INTERN"),
            422,
            "INVALID_VALUE"
        );
        error(semantic(JOBS, candidate, QUERY).param("cursor", "tampered.cursor"), 400, "INVALID_CURSOR");
        assertThat(ids(ok(get(PUBLIC_JOBS).param("query", QUERY)), "jobId")).contains(TOP);
        error(get(PUBLIC_JOBS).param("mode", SEMANTIC), 400, "INVALID_REQUEST");
        assertFallback(ok(semantic(JOBS, candidate, "demo@example.invalid")));
        ok(search(JOBS, candidate, QUERY).param("mode", "KEYWORD_ONLY"));
        ok(search(JOBS, candidate, null).param("mode", "HYBRID"));
        verify(provider, never()).embed(any());
    }

    @Test
    void rejectsSemanticCursorChangesBeforeCallingTheProvider() throws Exception {
        var candidate = candidateWithProfile();
        var differentCandidate = candidateWithProfile();
        seedRankedJobs();
        doReturn(success()).when(provider).embed(any());
        var token = cursor(ok(semantic(JOBS, candidate, QUERY).param("limit", "1")));
        clearInvocations(provider);
        invalidCursor(semantic(JOBS, differentCandidate, QUERY), token);
        invalidCursor(semantic(JOBS, candidate, QUERY).param("skills", SKILL_A.toString()), token);
        invalidCursor(search(JOBS, candidate, QUERY).param("mode", "KEYWORD_ONLY"), token);
        invalidCursor(semantic(JOBS, candidate, QUERY), token + "A");
        doReturn(OTHER_MODEL).when(provider).activeEmbeddingModelSpace();
        invalidCursor(semantic(JOBS, candidate, QUERY), token);
        verify(provider, never()).embed(any());
    }

    @Test
    void keepsFallbackPaginationDuringOutageAndRejectsEitherTransition() throws Exception {
        var candidate = candidateWithProfile();
        seedRankedJobs();
        doReturn(success()).when(provider).embed(any());
        String semanticCursor = cursor(ok(semantic(JOBS, candidate, QUERY).param("limit", "1")));
        doReturn(denied()).when(provider).embed(any());
        invalidCursor(semantic(JOBS, candidate, QUERY), semanticCursor);
        var fallback = ok(semantic(JOBS, candidate, QUERY).param("limit", "1"));
        assertFallback(fallback);
        assertThat(ids(fallback, "jobId")).containsExactly(A);
        String fallbackCursor = cursor(fallback);
        var continued = ok(
            semantic(JOBS, candidate, QUERY).param("cursor", fallbackCursor).param("limit", "1")
        );
        assertFallback(continued);
        assertThat(ids(continued, "jobId")).containsExactly(B);
        doReturn(success()).when(provider).embed(any());
        invalidCursor(semantic(JOBS, candidate, QUERY), fallbackCursor);
    }

    @Test
    void transientMismatchAndThrownProviderFailuresKeepKeywordResultsAvailable() throws Exception {
        var candidate = candidateWithProfile();
        seedRankedJobs();
        var temporary = EmbeddingResponse.transientFailure(
            "private fixture refusal",
            MODEL,
            "mock",
            BigDecimal.ZERO,
            false
        );
        doReturn(temporary, success(OTHER_MODEL)).when(provider).embed(any());
        assertHealthyFallback(candidate);
        assertHealthyFallback(candidate);
        doThrow(new IllegalArgumentException("private fixture provider diagnostic"))
            .when(provider)
            .embed(any());
        assertHealthyFallback(candidate);
    }

    private void assertHealthyFallback(Actor candidate) throws Exception {
        var response = ok(semantic(JOBS, candidate, QUERY));
        assertFallback(response);
        assertThat(ids(response, "jobId")).containsExactly(A, B, TOP, LAST);
        assertThat(response.toString()).doesNotContain("private fixture", OTHER_MODEL);
    }

    @Test
    void healthySemanticIgnoresKeywordOutageAndDualOutageIsRedacted() throws Exception {
        var candidate = candidateWithProfile();
        seedRankedJobs();
        Object target = AopTestUtils.getUltimateTargetObject(keywordRepository);
        Object stub = doThrow(new DataAccessResourceFailureException("private fixture SQL diagnostic")).when(
            target
        );
        ReflectionTestUtils.invokeMethod(stub, "jobs", any(), any());
        doReturn(success()).when(provider).embed(any());
        var semanticOnly = ok(semantic(JOBS, candidate, QUERY));
        assertSemantic(semanticOnly);
        assertThat(ids(semanticOnly, "jobId")).containsExactly(TOP, A, B, LAST);
        doThrow(new IllegalArgumentException("private fixture provider diagnostic"))
            .when(provider)
            .embed(any());
        var response = send(semantic(JOBS, candidate, QUERY))
            .andExpect(status().is(503))
            .andReturn()
            .getResponse();
        var error = read(response);
        assertThat(error.path("errorCode").asText()).isEqualTo("SEARCH_UNAVAILABLE");
        assertThat(error.path("message").asText()).isEqualTo("Search temporarily unavailable.");
        assertThat(error.path("retryable").asBoolean()).isTrue();
        assertThat(response.getHeaders("Retry-After")).containsExactly("5");
        assertThat(error.toString()).doesNotContain("private fixture", QUERY);
    }

    @Test
    void rechecksCompanyAndCandidateVisibilityAfterTheProviderReturns() throws Exception {
        var recruiter = signIn("RECRUITER");
        var company = company(true);
        addMember(company, recruiter);
        profile(A, 1, 0, BOTH, LOCATION);
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            db.update("UPDATE profile SET discovery_opt_in = FALSE WHERE id = ?", A);
            return success();
        })
            .when(provider)
            .embed(any());
        var revoked = ok(semantic(profiles(company), recruiter, QUERY));
        assertSemantic(revoked);
        assertThat(ids(revoked, "profileId")).isEmpty();
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            db.update("UPDATE company SET enabled = FALSE WHERE id = ?", company);
            return success();
        })
            .when(provider)
            .embed(any());
        error(semantic(profiles(company), recruiter, QUERY), 404, "NOT_FOUND");
    }

    @ParameterizedTest
    @EnumSource(Revocation.class)
    void rechecksCandidateAccessAfterTheProviderReturns(Revocation change) throws Exception {
        var candidate = candidateWithProfile();
        seedRankedJobs();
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
        if (change == Revocation.PROFILE) error(semantic(JOBS, candidate, QUERY), 409, "INVALID_STATE");
        else error(semantic(JOBS, candidate, QUERY), 401, "UNAUTHENTICATED");
    }

    private enum Revocation {
        SESSION,
        ACCOUNT,
        PROFILE,
    }

    private void seedRankedJobs() {
        var company = company(true);
        vector(job(company, A), MODEL, HASH, 0, 1, DIMENSIONS);
        vector(job(company, B, SIMILAR_LOCATION, "INTERN", "ENTRY", BOTH), MODEL, HASH, 0, -1, DIMENSIONS);
        vector(
            job(company, TOP, LOCATION, "FULL_TIME", "SENIOR", "{" + SKILL_A + "}"),
            MODEL,
            HASH,
            1,
            0,
            DIMENSIONS
        );
        vector(job(company, LAST, LOCATION, "INTERN", "MID", BOTH), MODEL, HASH, -1, 0, DIMENSIONS);
    }

    private void seedIneligibleJobs(UUID company) {
        var stale = job(company, fixture(6));
        db.update("UPDATE search_document SET source_revision = 0 WHERE id = ?", stale);
        var legacy = job(company, fixture(7));
        db.update("UPDATE search_document SET projection_version = 'v1' WHERE id = ?", legacy);
        var closed = job(company, fixture(8));
        db.update("UPDATE job SET state = 'CLOSED', closed_at = clock_timestamp() WHERE id = ?", fixture(8));
        var suppressed = job(company, fixture(9));
        db.update("UPDATE job SET state = 'DRAFT', cleared_content_revision = NULL WHERE id = ?", fixture(9));
        var disabled = job(company(false), fixture(10));
        var draft = job(company, fixture(11));
        db.update("UPDATE job SET state = 'DRAFT' WHERE id = ?", fixture(11));
        for (UUID id : List.of(stale, legacy, closed, suppressed, disabled, draft)) {
            vector(id, MODEL, HASH, 1, 0, DIMENSIONS);
        }
    }

    private UUID company(boolean enabled) {
        UUID id = UUID.randomUUID();
        companies.add(id);
        db.update(
            "INSERT INTO company(id, name, description, enabled) VALUES (?, 'Semantic fixture', '', ?)",
            id,
            enabled
        );
        return id;
    }

    private void addMember(UUID company, Actor recruiter) {
        db.update("INSERT INTO membership(company_id, account_id) VALUES (?, ?)", company, recruiter.id());
    }

    private UUID job(UUID company, UUID id) {
        return job(company, id, LOCATION, "INTERN", "ENTRY", BOTH);
    }

    private UUID job(UUID company, UUID id, String location, String employment, String band, String skills) {
        db.update(
            """
            INSERT INTO job(id, company_id, title, description, requirements_text, location,
                            employment_type, experience_band, state, published_at, cleared_content_revision)
            VALUES (?, ?, ?, 'Fixture role', 'Fixture requirements', ?, ?, ?, 'PUBLISHED', clock_timestamp(), 1)
            """,
            id,
            company,
            QUERY,
            location,
            employment,
            band
        );
        return projection(id, null, location, employment, band, skills);
    }

    private void profile(UUID profile, float x, float y, String skills, String location) {
        UUID account = UUID.randomUUID();
        accountIds.add(account);
        profileIds.add(profile);
        db.update(
            "INSERT INTO account(id, login, password_digest, role) VALUES (?, ?, 'unused', 'CANDIDATE')",
            account,
            "semantic-profile-" + account
        );
        db.update(
            """
            INSERT INTO profile(id, account_id, headline, location, experience_band, synthetic_fixture,
                                fixture_provenance_hash, discovery_opt_in, revision)
            VALUES (?, ?, ?, ?, 'ENTRY', TRUE, ?, TRUE, 1)
            """,
            profile,
            account,
            QUERY,
            location,
            provenance.computeHash(account, profile, QUERY, location, "ENTRY")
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
        vector(projection(null, profile, location, null, "ENTRY", skills), MODEL, HASH, x, y, DIMENSIONS);
    }

    private UUID projection(
        UUID job,
        UUID profile,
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
            QUERY,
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
        String login = "semantic-it-" + UUID.randomUUID();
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
            "INSERT INTO profile(id, account_id, headline) VALUES (?, ?, 'Semantic search owner')",
            id,
            actor.id()
        );
        return actor;
    }

    private List<UUID> paged(String route, Actor actor, String query, String key, int limit)
        throws Exception {
        var results = new ArrayList<UUID>();
        String after = null;
        for (int n = 0; n < 5; n++) {
            var request = semantic(route, actor, query).param("limit", Integer.toString(limit));
            if (after != null) request.param("cursor", after);
            var page = ok(request);
            assertSemantic(page);
            results.addAll(ids(page, key));
            if (!page.at("/page/hasMore").asBoolean()) {
                assertThat(page.at("/page/nextCursor").isNull()).isTrue();
                return results;
            }
            after = cursor(page);
        }
        throw new AssertionError("Unexpected extra semantic fixture page");
    }

    private static EmbeddingResponse success() {
        return success(MODEL);
    }

    private static EmbeddingResponse success(String model) {
        float[] vec = new float[DIMENSIONS];
        vec[0] = 1;
        return EmbeddingResponse.success(
            vec,
            model,
            "mock",
            1,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            false,
            null
        );
    }

    private static EmbeddingResponse denied() {
        return EmbeddingResponse.gateDenied("BUDGET_EXECUTION_GATE_DISABLED", MODEL, "mock");
    }

    private static UUID fixture(int suffix) {
        return new UUID(0x3200000000004000L, 0x8000000000000000L + suffix);
    }

    private static String profiles(UUID company) {
        return "/api/v1/companies/" + company + "/search/profiles";
    }

    private static MockHttpServletRequestBuilder semantic(String route, Actor actor, String query) {
        return search(route, actor, query).param("mode", SEMANTIC);
    }

    private static MockHttpServletRequestBuilder search(String route, Actor actor, String query) {
        return search(route, actor, query, "TG032 Quartz");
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

    private static void assertSemantic(JsonNode page) {
        assertThat(page.path("retrievalMode").asText()).isEqualTo(SEMANTIC);
        assertThat(page.path("degraded").asBoolean()).isFalse();
        assertThat(page.path("degradedReason").isNull()).isTrue();
        assertThat(page.path("scoringVersion").asText()).isEqualTo("semantic-cosine-1");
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
