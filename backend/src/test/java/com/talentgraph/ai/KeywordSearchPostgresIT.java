package com.talentgraph.ai;

import static com.talentgraph.ai.discovery.EmbeddingMaterializationService.Outcome.CREATED;
import static com.talentgraph.ai.discovery.EmbeddingMaterializationService.Outcome.GATE_DENIED;
import static com.talentgraph.ai.discovery.EmbeddingMaterializationService.Outcome.REUSED;
import static com.talentgraph.ai.discovery.EmbeddingMaterializationService.Outcome.TRANSIENT_FAILURE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.talentgraph.ai.aiusage.provider.TieredAiProviderGateway;
import com.talentgraph.ai.discovery.DiscoveryProjectionPort;
import com.talentgraph.ai.discovery.EmbeddingMaterializationService;
import com.talentgraph.ai.discovery.ProfileProjectionPort;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import com.talentgraph.ai.profiles.SyntheticProfileProvenance;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingRequest;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingResponse;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@Tag("postgres-it")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
class KeywordSearchPostgresIT {

    private static final String JOBS = "/api/v1/search/jobs";
    private static final String PUBLIC_JOBS = "/api/v1/jobs";
    private static final String KEYWORD = "orchidcatalog";
    private static final String KEYWORD_ONLY = "KEYWORD_ONLY";
    private static final String SCOPED_PACKAGE = "@nestjs/common";
    private static final String PROJECTION_MARKER = "projectionparitycue";
    private static final String CONTACT_EMAIL = "demo@example.invalid";
    private static final String WILDCARD_LOCATION = "Studio %_\\ East";
    private static final String PLAIN_LOCATION = "Studio AX\\ East";
    private static final String MOCK_EMBEDDING_SPACE = "mock:hash-1536:v1:1536";
    private static final UUID SITE = fixtureId(1);
    private static final UUID OTHER_SITE = fixtureId(2);
    private static final UUID DISABLED_SITE = fixtureId(3);
    private static final UUID SKILL_A = fixtureId(11);
    private static final UUID SKILL_B = fixtureId(12);
    private static final UUID MISSING_SKILL = fixtureId(13);
    private static final UUID JOB_TIE_A = fixtureId(21);
    private static final UUID JOB_TIE_B = fixtureId(22);
    private static final UUID JOB_TOP = fixtureId(23);
    private static final UUID PROFILE_TIE_A = fixtureId(31);
    private static final UUID PROFILE_TIE_B = fixtureId(32);
    private static final UUID PROFILE_TOP = fixtureId(33);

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

    @Autowired
    EmbeddingMaterializationService materialization;

    @MockitoSpyBean
    ProfileProjectionPort profileSkills;

    @MockitoSpyBean
    TieredAiProviderGateway embeddingProvider;

    private final List<UUID> accountIds = new ArrayList<>();
    private final List<UUID> companyIds = new ArrayList<>();
    private final List<UUID> profileIds = new ArrayList<>();
    private final List<UUID> auditIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        var migrator = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        for (UUID id : auditIds) migrator.update("DELETE FROM audit_event WHERE id = ?", id);
        for (UUID id : profileIds) {
            db.update("DELETE FROM search_document WHERE profile_id = ?", id);
            db.update("DELETE FROM profile_fact WHERE profile_id = ?", id);
            db.update("DELETE FROM profile WHERE id = ?", id);
        }
        for (UUID id : companyIds) {
            db.update(
                "DELETE FROM search_document WHERE job_id IN (SELECT id FROM job WHERE company_id = ?)",
                id
            );
            db.update("DELETE FROM job WHERE company_id = ?", id);
            db.update("DELETE FROM membership WHERE company_id = ?", id);
            db.update("DELETE FROM company WHERE id = ?", id);
        }
        for (UUID id : accountIds) {
            db.update("DELETE FROM session WHERE account_id = ?", id);
            db.update("DELETE FROM account WHERE id = ?", id);
        }
    }

    @Test
    void ranksJobsByFrequencyThenIdAndPaginatesAcrossTies() throws Exception {
        seedJobs();
        var candidate = candidateWithProfile();
        var expected = List.of(JOB_TOP, JOB_TIE_A, JOB_TIE_B);
        for (int limit : List.of(1, 2)) {
            assertThat(pagedIds(JOBS, candidate, KEYWORD, "jobId", limit)).isEqualTo(expected);
        }
        JsonNode all = result(search(JOBS, candidate, KEYWORD).param("mode", KEYWORD_ONLY));
        assertMode(all, KEYWORD_ONLY, false);
        assertThat(all.at("/items/0/description").asText()).contains(KEYWORD);
        assertThat(all.at("/items/0/companyId").asText()).isEqualTo(SITE.toString());
        JsonNode hybrid = result(search(JOBS, candidate, KEYWORD));
        assertThat(hybrid.path("retrievalMode").asText()).isEqualTo("HYBRID");
        assertThat(hybrid.path("degraded").asBoolean()).isFalse();
        assertThat(hybrid.path("degradedReason").isNull()).isTrue();
        assertThat(hybrid.path("scoringVersion").asText()).isEqualTo("hybrid-rrf-1");
        assertThat(hybrid.path("modelVersion").asText()).isEqualTo(MOCK_EMBEDDING_SPACE);
        assertThat(ids(hybrid, "jobId")).containsExactly(JOB_TOP, JOB_TIE_A, JOB_TIE_B);
        var semantic = result(
            search(JOBS, candidate, KEYWORD)
                .param("mode", "SEMANTIC_ONLY")
                .param("skills", SKILL_A.toString(), SKILL_B.toString())
        );
        assertThat(semantic.path("retrievalMode").asText()).isEqualTo("SEMANTIC_ONLY");
        assertThat(semantic.path("degraded").asBoolean()).isFalse();
        assertThat(semantic.path("degradedReason").isNull()).isTrue();
        assertThat(semantic.path("scoringVersion").asText()).isEqualTo("semantic-cosine-1");
        assertThat(semantic.path("modelVersion").asText()).isEqualTo(MOCK_EMBEDDING_SPACE);
        assertThat(ids(semantic, "jobId")).isEmpty();
        assertThat(
            ids(result(search(JOBS, candidate, null).param("skills", SKILL_A.toString())), "jobId")
        ).containsExactly(JOB_TIE_A, JOB_TIE_B, JOB_TOP);
        JsonNode empty = result(search(JOBS, candidate, "absentsyntheticneedle").param("mode", KEYWORD_ONLY));
        assertThat(empty.path("items").isEmpty()).isTrue();
        assertThat(empty.at("/page/hasMore").asBoolean()).isFalse();
        assertThat(empty.at("/page/nextCursor").isNull()).isTrue();
        assertThat(ids(result(search(JOBS, candidate, "!?")), "jobId")).isEmpty();
        assertPublicBrowse();
    }

    @Test
    void sharesPublishedProjectionVocabularyAndContactRedactionBetweenPublicBrowseAndSearch()
        throws Exception {
        seedCompany(SITE, true);
        var candidate = candidateWithProfile();
        var recruiter = signIn("RECRUITER");
        member(SITE, recruiter);
        UUID jobId = publishProjectionFixture(recruiter);
        assertThat(
            db.queryForObject(
                "SELECT authorized_text FROM search_document WHERE job_id = ?",
                String.class,
                jobId
            )
        )
            .contains(SCOPED_PACKAGE, "Da Nang")
            .doesNotContain(CONTACT_EMAIL);
        assertBrowseAndSearchMatch(candidate, "query", PROJECTION_MARKER + " " + SCOPED_PACKAGE, jobId);
        assertBrowseAndSearchMatch(candidate, "query", PROJECTION_MARKER + " intern", jobId);
        assertBrowseAndSearchMatch(candidate, "location", "da nang " + PROJECTION_MARKER, jobId);
        assertBrowseAndSearchMatch(candidate, "query", PROJECTION_MARKER + " " + CONTACT_EMAIL);
        assertBrowseAndSearchMatch(candidate, "location", PROJECTION_MARKER + " " + CONTACT_EMAIL);
    }

    @Test
    void appliesAllJobFiltersAndRechecksVisibilityWithStaleProjections() throws Exception {
        seedJobs();
        var candidate = candidateWithProfile();
        var matches = result(
            search(JOBS, candidate, KEYWORD)
                .param("skills", SKILL_A.toString(), SKILL_B.toString(), SKILL_A.toString())
                .param("experienceBand", "ENTRY")
                .param("employmentType", "INTERN")
                .param("location", "%_\\ eAsT")
        );
        assertThat(ids(matches, "jobId")).containsExactly(JOB_TIE_A);
        assertSkillAndFilter(JOBS, candidate, "jobId", JOB_TIE_A, JOB_TIE_B);
        db.update(
            "UPDATE search_document SET projection_version='v1', authorized_text='legacy text' WHERE job_id=?",
            JOB_TIE_B
        );
        assertThat(ids(result(search(JOBS, candidate, KEYWORD)), "jobId")).containsExactly(
            JOB_TOP,
            JOB_TIE_A
        );
        assertThat(ids(result(get(PUBLIC_JOBS)), "jobId")).contains(JOB_TIE_B);
        db.update(
            "UPDATE search_document SET projection_version=?, authorized_text='[]' WHERE job_id=?",
            DiscoveryProjectionPort.PROJECTION_VERSION,
            JOB_TIE_B
        );
        db.update("UPDATE job SET content_revision=2, cleared_content_revision=2 WHERE id = ?", JOB_TIE_A);
        assertThat(ids(result(search(JOBS, candidate, KEYWORD)), "jobId")).containsExactly(
            JOB_TOP,
            JOB_TIE_B
        );
        db.update("UPDATE job SET state='CLOSED', closed_at=clock_timestamp() WHERE id = ?", JOB_TIE_B);
        assertThat(ids(result(search(JOBS, candidate, KEYWORD)), "jobId")).containsExactly(JOB_TOP);
        db.update("UPDATE company SET enabled=FALSE WHERE id = ?", SITE);
        assertThat(ids(result(search(JOBS, candidate, KEYWORD)), "jobId")).isEmpty();
    }

    @Test
    void closesSuppressesAndDisablesJobsThroughGovernedHttpMutations() throws Exception {
        seedJobs();
        UUID closedEmbedding = embedJob(JOB_TIE_A);
        UUID suppressedEmbedding = embedJob(JOB_TIE_B);
        UUID companyEmbedding = embedJob(JOB_TOP);
        var candidate = candidateWithProfile();
        var recruiter = signIn("RECRUITER");
        var admin = signIn("ADMIN");
        member(SITE, recruiter);
        send(
            auth(post("/api/v1/companies/" + SITE + "/jobs/" + JOB_TIE_A + "/close"), recruiter)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 0)))
        ).andExpect(status().isOk());
        assertThat(vectorCount(closedEmbedding)).isZero();
        assertThat(
            ids(result(search(JOBS, candidate, KEYWORD).param("mode", KEYWORD_ONLY)), "jobId")
        ).containsExactly(JOB_TOP, JOB_TIE_B);
        assertThat(ids(result(search(JOBS, candidate, KEYWORD)), "jobId")).containsExactly(
            JOB_TIE_B,
            JOB_TOP
        );
        recordModeration(
            post("/api/v1/admin/jobs/" + JOB_TIE_B + "/suppression"),
            admin,
            Map.of("expectedRevision", 0, "contentRevision", 1, "reasonCode", "POLICY_VIOLATION")
        );
        assertThat(
            ids(result(search(JOBS, candidate, KEYWORD).param("mode", KEYWORD_ONLY)), "jobId")
        ).containsExactly(JOB_TOP);
        assertThat(ids(result(search(JOBS, candidate, KEYWORD)), "jobId")).containsExactly(JOB_TOP);
        assertThat(vectorCount(suppressedEmbedding)).isZero();
        recordModeration(
            patch("/api/v1/admin/companies/" + SITE),
            admin,
            Map.of("expectedRevision", 0, "enabled", false, "reasonCode", "POLICY_VIOLATION")
        );
        assertThat(
            ids(result(search(JOBS, candidate, KEYWORD).param("mode", KEYWORD_ONLY)), "jobId")
        ).isEmpty();
        assertThat(ids(result(search(JOBS, candidate, KEYWORD)), "jobId")).isEmpty();
        assertThat(vectorCount(companyEmbedding)).isZero();
        assertThat(
            db.queryForObject(
                """
                SELECT count(*) FROM search_document WHERE job_id IN (?, ?, ?)
                """,
                Long.class,
                JOB_TIE_A,
                JOB_TIE_B,
                JOB_TOP
            )
        ).isZero();
    }

    @Test
    void excludesAnEditedJobFromSearchImmediately() throws Exception {
        seedJobs();
        UUID originalEmbedding = embedJob(JOB_TIE_A);
        var candidate = candidateWithProfile();
        var recruiter = signIn("RECRUITER");
        member(SITE, recruiter);
        assertThat(ids(result(search(JOBS, candidate, KEYWORD)), "jobId")).contains(JOB_TIE_A);
        var input = jobInput(KEYWORD, WILDCARD_LOCATION).put("expectedRevision", 0);
        var edited = result(
            auth(put(companyJobs(SITE) + "/" + JOB_TIE_A), recruiter)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(input))
        );
        assertThat(edited.path("state").asText()).isEqualTo("DRAFT");
        assertThat(edited.path("contentRevision").asLong()).isEqualTo(2L);
        assertThat(edited.path("clearedContentRevision").isNull()).isTrue();
        assertThat(ids(result(search(JOBS, candidate, KEYWORD)), "jobId")).containsExactly(
            JOB_TOP,
            JOB_TIE_B
        );
        assertThat(
            db.queryForObject("SELECT count(*) FROM search_document WHERE job_id = ?", Long.class, JOB_TIE_A)
        ).isZero();
        assertThat(vectorCount(originalEmbedding)).isZero();
    }

    @Test
    void guardsJobSearchAndBindsCursorToCandidateFiltersAndMode() throws Exception {
        seedJobs();
        assertError(get(JOBS), 401, "UNAUTHENTICATED");
        assertError(search(JOBS, signIn("RECRUITER"), KEYWORD), 403, "ROLE_DENIED");
        assertError(search(JOBS, signIn("ADMIN"), KEYWORD), 403, "ROLE_DENIED");
        assertError(search(JOBS, signIn("CANDIDATE"), KEYWORD), 409, "INVALID_STATE");
        var owner = candidateWithProfile();
        var other = candidateWithProfile();
        String cursor = nextCursor(result(search(JOBS, owner, KEYWORD).param("limit", "1")));
        assertCursorError(search(JOBS, other, KEYWORD), cursor);
        assertCursorError(search(JOBS, owner, KEYWORD).param("location", "Studio"), cursor);
        assertCursorError(search(JOBS, owner, KEYWORD).param("mode", KEYWORD_ONLY), cursor);
        assertCursorError(search(JOBS, owner, KEYWORD), cursor + "X");
        assertError(search(JOBS, owner, KEYWORD).param("unknown", "value"), 422, "INVALID_VALUE");
    }

    @Test
    void ranksOnlyLiveVerifiedProfilesAndBindsPagesToRecruiterCompanyAndFilters() throws Exception {
        var recruiter = signIn("RECRUITER");
        var other = signIn("RECRUITER");
        seedProfileCorpus(recruiter, other);
        String route = profiles(SITE);
        assertThat(pagedIds(route, recruiter, KEYWORD, "profileId", 1)).containsExactly(
            PROFILE_TOP,
            PROFILE_TIE_A,
            PROFILE_TIE_B
        );
        JsonNode match = result(
            search(route, recruiter, KEYWORD)
                .param("skills", SKILL_A.toString(), SKILL_B.toString())
                .param("experienceBand", "ENTRY")
                .param("location", "%_\\ eAsT")
        );
        assertThat(ids(match, "profileId")).containsExactly(PROFILE_TIE_A);
        assertSkillAndFilter(route, recruiter, "profileId", PROFILE_TIE_A, PROFILE_TIE_B);
        assertThat(match.at("/items/0/skills/0/taxonomyVersion").asText()).isEqualTo("mvp-1");
        assertThat(match.at("/items/0/accountId").isMissingNode()).isTrue();
        assertThat(match.at("/items/0/login").isMissingNode()).isTrue();
        String cursor = nextCursor(result(search(route, recruiter, KEYWORD).param("limit", "1")));
        assertCursorError(search(route, other, KEYWORD), cursor);
        assertCursorError(search(profiles(OTHER_SITE), recruiter, KEYWORD), cursor);
        assertCursorError(search(route, recruiter, KEYWORD).param("skills", SKILL_B.toString()), cursor);
        assertError(
            search(route, recruiter, KEYWORD).param("employmentType", "INTERN"),
            422,
            "INVALID_VALUE"
        );
        assertError(search(profiles(OTHER_SITE), other, KEYWORD), 404, "NOT_FOUND");
        assertError(search(profiles(DISABLED_SITE), recruiter, KEYWORD), 404, "NOT_FOUND");
        assertError(get(route), 401, "UNAUTHENTICATED");
        assertError(search(route, signIn("CANDIDATE"), KEYWORD), 403, "ROLE_DENIED");
        assertError(search(route, signIn("ADMIN"), KEYWORD), 403, "ROLE_DENIED");
    }

    @Test
    void protectsEligibleProfileDetailWithExactlyOneNoStoreHeader() throws Exception {
        var recruiter = signIn("RECRUITER");
        seedCompany(SITE, true);
        member(SITE, recruiter);
        seedProfile(PROFILE_TOP, new ProfileFixture(1, true, true, true, false, false));
        String route = "/api/v1/companies/" + SITE + "/profiles/" + PROFILE_TOP;
        JsonNode item = result(search(profiles(SITE), recruiter, KEYWORD)).at("/items/0");
        assertThat(item.path("profileId").asText()).isEqualTo(PROFILE_TOP.toString());
        assertThat(result(auth(get(route), recruiter))).isEqualTo(item);
        assertError(get(route), 401, "UNAUTHENTICATED");
        assertError(auth(get(route), signIn("CANDIDATE")), 403, "ROLE_DENIED");
        assertError(auth(get(route), signIn("RECRUITER")), 404, "NOT_FOUND");
        db.update("UPDATE profile SET discovery_opt_in = FALSE WHERE id = ?", PROFILE_TOP);
        assertError(auth(get(route), recruiter), 404, "NOT_FOUND");
    }

    @Test
    void excludesPrivateFactsFromMatchingAndRankWhileRefreshingProjectionRevision() throws Exception {
        var candidate = signIn("CANDIDATE");
        var recruiter = signIn("RECRUITER");
        seedCompany(SITE, true);
        member(SITE, recruiter);
        UUID id = provenance.seedVerifiedSyntheticProfile(
            candidate.accountId(),
            KEYWORD,
            PLAIN_LOCATION,
            "ENTRY"
        );
        profileIds.add(id);
        setOptIn(candidate, 0, true);
        String route = profiles(SITE);
        var before = projection(id);
        UUID document = profileDocument(id);
        assertThat(materialization.materialize(document).outcome()).isEqualTo(CREATED);
        var semanticBefore = result(search(route, recruiter, KEYWORD).param("mode", "SEMANTIC_ONLY"));
        var hybridBefore = result(search(route, recruiter, KEYWORD));
        assertThat(semanticBefore.path("retrievalMode").asText()).isEqualTo("SEMANTIC_ONLY");
        assertThat(hybridBefore.path("retrievalMode").asText()).isEqualTo("HYBRID");
        assertThat(ids(semanticBefore, "profileId")).containsExactly(id);
        assertThat(ids(hybridBefore, "profileId")).containsExactly(id);
        putPrivateFacts(candidate);
        var after = projection(id);
        assertThat(after.authorizedText()).isEqualTo(before.authorizedText());
        assertThat(after.ftsVector()).isEqualTo(before.ftsVector());
        assertThat(after.contentHash()).isEqualTo(before.contentHash());
        assertThat(after.sourceRevision()).isEqualTo(5L);
        assertThat(materialization.materialize(document).outcome()).isEqualTo(REUSED);
        assertThat(result(search(route, recruiter, KEYWORD).param("mode", "SEMANTIC_ONLY"))).isEqualTo(
            semanticBefore
        );
        assertThat(result(search(route, recruiter, KEYWORD))).isEqualTo(hybridBefore);
        assertThat(
            ids(result(search(route, recruiter, "privatejasmine").param("mode", KEYWORD_ONLY)), "profileId")
        ).isEmpty();
        JsonNode visible = result(search(route, recruiter, KEYWORD));
        assertThat(ids(visible, "profileId")).containsExactly(id);
        assertThat(visible.at("/items/0/skills").isEmpty()).isTrue();
        assertThat(
            ids(result(search(route, recruiter, null).param("skills", MISSING_SKILL.toString())), "profileId")
        ).isEmpty();
        long revision = exerciseSupportedSkillMutation(candidate, recruiter, id, route);
        assertThat(materialization.materialize(document).outcome()).isEqualTo(CREATED);
        assertThat(
            ids(result(search(route, recruiter, KEYWORD).param("mode", "SEMANTIC_ONLY")), "profileId")
        ).containsExactly(id);
        setOptIn(candidate, revision, false);
        assertThat(ids(result(search(route, recruiter, KEYWORD)), "profileId")).isEmpty();
        assertThat(
            ids(result(search(route, recruiter, KEYWORD).param("mode", "SEMANTIC_ONLY")), "profileId")
        ).isEmpty();
    }

    @Test
    void returnsRedactedRetryableSearchOutageWhenProfileHydrationFails() throws Exception {
        var recruiter = signIn("RECRUITER");
        seedCompany(SITE, true);
        member(SITE, recruiter);
        seedProfile(PROFILE_TOP, new ProfileFixture(2, true, true, true, false, false));
        ProfileProjectionPort hydration = AopTestUtils.getUltimateTargetObject(profileSkills);
        doThrow(new DataAccessResourceFailureException("synthetic-private-sql-message"))
            .when(hydration)
            .loadSupportedSkillsByProfile(anyList());
        JsonNode body = assertError(search(profiles(SITE), recruiter, KEYWORD), 503, "SEARCH_UNAVAILABLE");
        assertThat(body.path("retryable").asBoolean()).isTrue();
        assertThat(body.path("message").asText()).isEqualTo("Search temporarily unavailable.");
        assertThat(body.toString()).doesNotContain("synthetic-private-sql-message");
    }

    @Test
    void embeddingUsesOnlyRedactedProfileProjectionAndReusesItAfterNonSkillEdit() throws Exception {
        var owner = signIn("CANDIDATE");
        UUID profile = verifiedOptedInProfile(owner, KEYWORD + " " + CONTACT_EMAIL);
        putPrivateFacts(owner);
        UUID document = profileDocument(profile);
        Projection before = projection(profile);
        assertThat(materialization.materialize(document).outcome()).isEqualTo(CREATED);
        assertThat(vectorCount(document)).isEqualTo(1);

        addProjectFact(owner, 5);
        Projection after = projection(profile);
        assertThat(after.sourceRevision()).isEqualTo(before.sourceRevision() + 1);
        assertThat(after.contentHash()).isEqualTo(before.contentHash());
        assertThat(vectorCount(document)).isEqualTo(1);
        assertThat(materialization.materialize(document).outcome()).isEqualTo(REUSED);
        assertEquivalentRedactedRequest(owner, profile, document, before);

        setOptIn(owner, 6, false);
        assertThat(vectorCount(document)).isZero();
    }

    @Test
    void keywordSearchSurvivesProviderFailuresAfterProfileAndJobUpdates() throws Exception {
        seedJobs();
        var candidate = signIn("CANDIDATE");
        var recruiter = signIn("RECRUITER");
        member(SITE, recruiter);
        UUID profile = verifiedOptedInProfile(candidate, KEYWORD);
        UUID document = profileDocument(profile);
        assertThat(materialization.materialize(document).outcome()).isEqualTo(CREATED);
        UUID jobDocument = editAndRepublishEmbeddedJob(recruiter);

        send(
            auth(post("/api/v1/profile/facts"), candidate)
                .contentType(MediaType.APPLICATION_JSON)
                .content(skillBody(1, "orchidfresh"))
        ).andExpect(status().isCreated());
        assertThat(vectorCount(document)).isZero();
        doReturn(
            EmbeddingResponse.transientFailure(
                "BUDGET_GATE_UNAVAILABLE",
                MOCK_EMBEDDING_SPACE,
                "mock",
                BigDecimal.ZERO,
                false
            ),
            EmbeddingResponse.gateDenied("BUDGET_EXECUTION_GATE_DISABLED", MOCK_EMBEDDING_SPACE, "mock")
        )
            .when(embeddingProvider)
            .embed(any());
        assertThat(materialization.materialize(document).outcome()).isEqualTo(TRANSIENT_FAILURE);
        assertThat(materialization.materialize(jobDocument).outcome()).isEqualTo(GATE_DENIED);
        assertThat(vectorCount(document)).isZero();
        assertThat(vectorCount(jobDocument)).isZero();
        assertThat(
            ids(result(search(profiles(SITE), recruiter, "orchidfresh")), "profileId")
        ).containsExactly(profile);
        assertThat(ids(result(search(profiles(SITE), recruiter, KEYWORD)), "profileId")).containsExactly(
            profile
        );
        assertThat(ids(result(search(JOBS, candidate, "orchidfresh")), "jobId")).containsExactly(JOB_TOP);
    }

    private UUID editAndRepublishEmbeddedJob(Actor recruiter) throws Exception {
        UUID previous = embedJob(JOB_TOP);
        var input = jobInput("orchidfresh", PLAIN_LOCATION).put("expectedRevision", 0);
        send(
            auth(put(companyJobs(SITE) + "/" + JOB_TOP), recruiter)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(input))
        ).andExpect(status().isOk());
        assertThat(vectorCount(previous)).isZero();
        recordModeration(
            post("/api/v1/admin/jobs/" + JOB_TOP + "/clearance"),
            signIn("ADMIN"),
            Map.of("expectedRevision", 1, "contentRevision", 2, "reasonCode", "CONTENT_REVIEW_CLEARED")
        );
        send(
            auth(post(companyJobs(SITE) + "/" + JOB_TOP + "/publish"), recruiter)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 2)))
        ).andExpect(status().isOk());
        UUID current = jobDocument(JOB_TOP);
        assertThat(current).isNotEqualTo(previous);
        return current;
    }

    private void assertEquivalentRedactedRequest(
        Actor owner,
        UUID profile,
        UUID document,
        Projection before
    ) {
        var requests = ArgumentCaptor.forClass(EmbeddingRequest.class);
        verify(embeddingProvider).embed(requests.capture());
        var request = requests.getValue();
        assertThat(request.redactedCanonicalText())
            .isEqualTo(before.authorizedText())
            .doesNotContain(CONTACT_EMAIL, "privatejasmine");
        assertThat(request.operationKey())
            .matches("[0-9a-f-]{36}:1")
            .doesNotContain(
                profile.toString(),
                document.toString(),
                owner.accountId().toString(),
                before.contentHash(),
                MOCK_EMBEDDING_SPACE
            );
    }

    private UUID verifiedOptedInProfile(Actor owner, String headline) throws Exception {
        UUID id = provenance.seedVerifiedSyntheticProfile(
            owner.accountId(),
            headline,
            PLAIN_LOCATION,
            "ENTRY"
        );
        profileIds.add(id);
        setOptIn(owner, 0, true);
        return id;
    }

    private void addProjectFact(Actor owner, long revision) throws Exception {
        send(
            auth(post("/api/v1/profile/facts"), owner)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "expectedRevision",
                            revision,
                            "action",
                            "MANUAL",
                            "factType",
                            "PROJECT",
                            "value",
                            "Synthetic non-skill edit",
                            "assertionStatus",
                            "SUPPORTED"
                        )
                    )
                )
        ).andExpect(status().isCreated());
    }

    private UUID embedJob(UUID jobId) {
        UUID doc = jobDocument(jobId);
        assertThat(materialization.materialize(doc).outcome()).isEqualTo(CREATED);
        assertThat(vectorCount(doc)).isEqualTo(1);
        return doc;
    }

    private UUID jobDocument(UUID jobId) {
        return db.queryForObject("SELECT id FROM search_document WHERE job_id = ?", UUID.class, jobId);
    }

    private UUID profileDocument(UUID profileId) {
        return db.queryForObject(
            "SELECT id FROM search_document WHERE profile_id = ?",
            UUID.class,
            profileId
        );
    }

    private int vectorCount(UUID document) {
        return db.queryForObject(
            "SELECT count(*) FROM embedding WHERE document_id = ?",
            Integer.class,
            document
        );
    }

    private static UUID fixtureId(int suffix) {
        return new UUID(0x3000000000004000L, 0x8000000000000000L + suffix);
    }

    private static String profiles(UUID companyId) {
        return "/api/v1/companies/" + companyId + "/search/profiles";
    }

    private static String companyJobs(UUID companyId) {
        return "/api/v1/companies/" + companyId + "/jobs";
    }

    private static String repeatedKeyword(int count) {
        return (KEYWORD + " ").repeat(count).strip();
    }

    private UUID publishProjectionFixture(Actor recruiter) throws Exception {
        var input = jobInput(
            PROJECTION_MARKER + " " + SCOPED_PACKAGE + " " + CONTACT_EMAIL,
            "Da Nang " + PROJECTION_MARKER + " " + CONTACT_EMAIL
        );
        var created = send(
            auth(post(companyJobs(SITE)), recruiter)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(input))
        )
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse();
        UUID jobId = UUID.fromString(
            json.readTree(created.getContentAsByteArray()).required("jobId").asText()
        );
        recordModeration(
            post("/api/v1/admin/jobs/" + jobId + "/clearance"),
            signIn("ADMIN"),
            Map.of("expectedRevision", 0, "contentRevision", 1, "reasonCode", "CONTENT_REVIEW_CLEARED")
        );
        send(
            auth(post(companyJobs(SITE) + "/" + jobId + "/publish"), recruiter)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 1)))
        ).andExpect(status().isOk());
        return jobId;
    }

    private ObjectNode jobInput(String description, String location) {
        var input = json
            .createObjectNode()
            .put("title", "Synthetic projection role")
            .put("description", description)
            .put("requirementsText", "Synthetic requirements")
            .put("location", location)
            .put("employmentType", "INTERN")
            .put("experienceBand", "ENTRY");
        input.putArray("requirements");
        return input;
    }

    private void assertBrowseAndSearchMatch(Actor candidate, String filter, String value, UUID... expected)
        throws Exception {
        assertThat(ids(result(get(PUBLIC_JOBS).param(filter, value)), "jobId")).containsExactly(expected);
        assertThat(ids(result(search(JOBS, candidate, null).param(filter, value)), "jobId")).containsExactly(
            expected
        );
    }

    private void seedJobs() {
        seedCompany(SITE, true);
        seedCompany(DISABLED_SITE, false);
        seedJob(
            new JobFixture(
                JOB_TIE_A,
                SITE,
                "PUBLISHED",
                1,
                1,
                WILDCARD_LOCATION,
                "INTERN",
                "ENTRY",
                List.of(SKILL_A, SKILL_B)
            )
        );
        seedJob(
            new JobFixture(
                JOB_TIE_B,
                SITE,
                "PUBLISHED",
                1,
                1,
                PLAIN_LOCATION,
                "INTERN",
                "ENTRY",
                List.of(SKILL_A, SKILL_B)
            )
        );
        seedJob(
            new JobFixture(
                JOB_TOP,
                SITE,
                "PUBLISHED",
                3,
                1,
                WILDCARD_LOCATION,
                "FULL_TIME",
                "SENIOR",
                List.of(SKILL_A)
            )
        );
        seedIneligibleJob(24, SITE, "DRAFT", 1);
        seedIneligibleJob(25, SITE, "CLOSED", 1);
        seedIneligibleJob(26, DISABLED_SITE, "PUBLISHED", 1);
        seedIneligibleJob(27, SITE, "PUBLISHED", 0);
    }

    private void seedIneligibleJob(int id, UUID company, String state, long projectionRevision) {
        seedJob(
            new JobFixture(
                fixtureId(id),
                company,
                state,
                7,
                projectionRevision,
                WILDCARD_LOCATION,
                "INTERN",
                "ENTRY",
                List.of(SKILL_A, SKILL_B)
            )
        );
    }

    private record JobFixture(
        UUID id,
        UUID company,
        String state,
        int frequency,
        long projectionRevision,
        String location,
        String employmentType,
        String band,
        List<UUID> skills
    ) {}

    private void seedJob(JobFixture job) {
        String requirements =
            "[" +
            job
                .skills()
                .stream()
                .map(
                    id ->
                        "{\"canonicalSkillId\":\"" +
                        id +
                        "\",\"taxonomyVersion\":\"mvp-1\",\"priority\":\"REQUIRED\"}"
                )
                .collect(Collectors.joining(",")) +
            "]";
        boolean published = "PUBLISHED".equals(job.state());
        db.update(
            """
            INSERT INTO job(id, company_id, title, description, requirements_text, requirements, location,
                            employment_type, experience_band, state, published_at, closed_at, cleared_content_revision)
            VALUES (?, ?, 'Synthetic search role', ?, 'Fixture requirements', ?::jsonb, ?, ?, ?, ?,
                    CASE WHEN ? THEN TIMESTAMPTZ '2026-12-13T00:00:00Z' END,
                    CASE WHEN ? THEN TIMESTAMPTZ '2026-12-13T00:00:00Z' END,
                    CASE WHEN ? THEN 1 END)
            """,
            job.id(),
            job.company(),
            repeatedKeyword(job.frequency()),
            requirements,
            job.location(),
            job.employmentType(),
            job.band(),
            job.state(),
            published,
            "CLOSED".equals(job.state()),
            published
        );
        insertProjection(
            new ProjectionFixture(
                null,
                job.id(),
                job.projectionRevision(),
                job.frequency(),
                job.location(),
                job.band(),
                job.employmentType(),
                job.skills()
            )
        );
    }

    private void seedProfileCorpus(Actor recruiter, Actor other) {
        seedCompany(SITE, true);
        seedCompany(OTHER_SITE, true);
        seedCompany(DISABLED_SITE, false);
        member(SITE, recruiter);
        member(SITE, other);
        member(OTHER_SITE, recruiter);
        member(DISABLED_SITE, recruiter);
        seedProfile(PROFILE_TIE_A, new ProfileFixture(1, true, true, true, false, false));
        seedProfile(PROFILE_TIE_B, new ProfileFixture(1, true, true, true, false, false));
        seedProfile(PROFILE_TOP, new ProfileFixture(3, true, true, true, false, false));
        seedProfile(fixtureId(34), new ProfileFixture(7, true, false, true, false, false));
        seedProfile(fixtureId(35), new ProfileFixture(7, false, false, true, false, false));
        seedProfile(fixtureId(36), new ProfileFixture(7, true, true, false, false, false));
        seedProfile(fixtureId(37), new ProfileFixture(7, true, true, true, true, false));
        seedProfile(fixtureId(38), new ProfileFixture(7, true, true, true, false, true));
    }

    private record ProfileFixture(
        int frequency,
        boolean verified,
        boolean optedIn,
        boolean enabled,
        boolean revoked,
        boolean stale
    ) {}

    private void seedProfile(UUID id, ProfileFixture fixture) {
        UUID account = UUID.randomUUID();
        accountIds.add(account);
        profileIds.add(id);
        db.update(
            """
            INSERT INTO account(id, login, password_digest, role, enabled) VALUES (?, ?, 'unused', 'CANDIDATE', ?)
            """,
            account,
            "fixture-" + account,
            fixture.enabled()
        );
        String location = id.equals(PROFILE_TIE_A) ? WILDCARD_LOCATION : PLAIN_LOCATION;
        String headline = repeatedKeyword(fixture.frequency());
        String proof = fixture.verified()
            ? provenance.computeHash(account, id, headline, location, "ENTRY")
            : null;
        db.update(
            """
            INSERT INTO profile(id, account_id, headline, location, experience_band, synthetic_fixture,
                                fixture_provenance_hash, discovery_opt_in, revision, revoked_at)
            VALUES (?, ?, ?, ?, 'ENTRY', ?, ?, ?, 1, CASE WHEN ? THEN clock_timestamp() END)
            """,
            id,
            account,
            headline,
            location,
            fixture.verified(),
            proof,
            fixture.optedIn() && !fixture.revoked(),
            fixture.revoked()
        );
        seedSupportedSkill(id, SKILL_A, "Fixture Skill A");
        boolean bothSkills = !id.equals(PROFILE_TOP);
        if (bothSkills) seedSupportedSkill(id, SKILL_B, "Fixture Skill B");
        insertProjection(
            new ProjectionFixture(
                id,
                null,
                fixture.stale() ? 0 : 1,
                fixture.frequency(),
                location,
                "ENTRY",
                null,
                bothSkills ? List.of(SKILL_A, SKILL_B) : List.of(SKILL_A)
            )
        );
    }

    private void seedSupportedSkill(UUID profile, UUID skill, String value) {
        db.update(
            """
            INSERT INTO profile_fact(id, profile_id, fact_type, canonical_skill_id, taxonomy_version,
                                     assertion_status, value, provenance_kind)
            VALUES (?, ?, 'SKILL', ?, 'mvp-1', 'SUPPORTED', ?, 'OWNER_AUTHORED')
            """,
            UUID.randomUUID(),
            profile,
            skill,
            value
        );
    }

    private record ProjectionFixture(
        UUID profile,
        UUID job,
        long revision,
        int frequency,
        String location,
        String band,
        String employment,
        List<UUID> skills
    ) {}

    private void insertProjection(ProjectionFixture row) {
        String skills = row.skills().stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}"));
        db.update(
            """
            INSERT INTO search_document(id, profile_id, job_id, authorized_text, source_revision, content_hash,
                                        fts_vector, projection_version, canonical_skill_ids, location, experience_band,
                                        employment_type)
            VALUES (?, ?, ?, '[]', ?, repeat('0', 64), to_tsvector('simple', ?), ?, ?::uuid[], ?, ?, ?)
            """,
            UUID.randomUUID(),
            row.profile(),
            row.job(),
            row.revision(),
            repeatedKeyword(row.frequency()),
            DiscoveryProjectionPort.PROJECTION_VERSION,
            skills,
            row.location(),
            row.band(),
            row.employment()
        );
    }

    private record Projection(
        String authorizedText,
        String ftsVector,
        String contentHash,
        long sourceRevision
    ) {}

    private Projection projection(UUID profileId) {
        return db.queryForObject(
            """
            SELECT authorized_text, fts_vector::text, content_hash, source_revision FROM search_document
            WHERE profile_id = ?
            """,
            (rs, row) -> new Projection(rs.getString(1), rs.getString(2), rs.getString(3), rs.getLong(4)),
            profileId
        );
    }

    private void putPrivateFacts(Actor owner) throws Exception {
        long revision = 1;
        for (String type : List.of("PROJECT", "EXPERIENCE", "EDUCATION")) {
            send(
                auth(post("/api/v1/profile/facts"), owner)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        json.writeValueAsBytes(
                            Map.of(
                                "expectedRevision",
                                revision++,
                                "action",
                                "MANUAL",
                                "factType",
                                type,
                                "value",
                                KEYWORD + " privatejasmine",
                                "assertionStatus",
                                "SUPPORTED"
                            )
                        )
                    )
            ).andExpect(status().isCreated());
        }
        send(
            auth(post("/api/v1/profile/facts"), owner)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "expectedRevision",
                            revision,
                            "action",
                            "MANUAL",
                            "factType",
                            "SKILL",
                            "value",
                            KEYWORD + " privatejasmine",
                            "assertionStatus",
                            "CONFIRMED_MISSING",
                            "canonicalSkillId",
                            MISSING_SKILL,
                            "taxonomyVersion",
                            "mvp-1"
                        )
                    )
                )
        ).andExpect(status().isCreated());
    }

    private void setOptIn(Actor owner, long revision, boolean optIn) throws Exception {
        send(
            auth(patch("/api/v1/profile"), owner)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    json.writeValueAsBytes(Map.of("expectedRevision", revision, "discoveryOptIn", optIn))
                )
        ).andExpect(status().isOk());
    }

    private long exerciseSupportedSkillMutation(Actor candidate, Actor recruiter, UUID profile, String route)
        throws Exception {
        var created = send(
            auth(post("/api/v1/profile/facts"), candidate)
                .contentType(MediaType.APPLICATION_JSON)
                .content(skillBody(5, "figkeyword"))
        )
            .andExpect(status().isCreated())
            .andReturn();
        String fact = json
            .readTree(created.getResponse().getContentAsByteArray())
            .at("/fact/factId")
            .asText();
        assertThat(ids(result(search(route, recruiter, "figkeyword")), "profileId")).containsExactly(profile);
        String factPath = "/api/v1/profile/facts/" + fact;
        send(
            auth(put(factPath), candidate)
                .contentType(MediaType.APPLICATION_JSON)
                .content(skillBody(6, "plumkeyword"))
        ).andExpect(status().isOk());
        assertThat(ids(result(search(route, recruiter, "figkeyword")), "profileId")).isEmpty();
        assertThat(ids(result(search(route, recruiter, "plumkeyword")), "profileId")).containsExactly(
            profile
        );
        send(auth(delete(factPath), candidate).header(HttpHeaders.IF_MATCH, "\"7\"")).andExpect(
            status().isNoContent()
        );
        assertThat(ids(result(search(route, recruiter, "plumkeyword")), "profileId")).isEmpty();
        return 8;
    }

    private byte[] skillBody(long revision, String value) throws Exception {
        return json.writeValueAsBytes(
            Map.of(
                "expectedRevision",
                revision,
                "action",
                "MANUAL",
                "factType",
                "SKILL",
                "canonicalSkillId",
                SKILL_A,
                "taxonomyVersion",
                "mvp-1",
                "value",
                value,
                "assertionStatus",
                "SUPPORTED"
            )
        );
    }

    private void recordModeration(
        MockHttpServletRequestBuilder request,
        Actor admin,
        Map<String, Object> data
    ) throws Exception {
        var response = send(
            auth(request, admin).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(data))
        )
            .andExpect(status().isOk())
            .andReturn();
        String id = json.readTree(response.getResponse().getContentAsByteArray()).path("auditId").asText();
        auditIds.add(UUID.fromString(id));
    }

    private record Actor(UUID accountId, String token) {}

    private Actor signIn(String role) throws Exception {
        String login = "keyword-it-" + UUID.randomUUID();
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
            .andReturn();
        return new Actor(
            id,
            json.readTree(response.getResponse().getContentAsByteArray()).path("accessToken").asText()
        );
    }

    private Actor candidateWithProfile() throws Exception {
        var candidate = signIn("CANDIDATE");
        UUID id = UUID.randomUUID();
        profileIds.add(id);
        db.update(
            "INSERT INTO profile(id, account_id, headline) VALUES (?, ?, 'Synthetic search owner')",
            id,
            candidate.accountId()
        );
        return candidate;
    }

    private void seedCompany(UUID id, boolean enabled) {
        companyIds.add(id);
        db.update(
            "INSERT INTO company(id, name, description, enabled) VALUES (?, 'Synthetic search company', '', ?)",
            id,
            enabled
        );
    }

    private void member(UUID company, Actor actor) {
        db.update("INSERT INTO membership(company_id, account_id) VALUES (?, ?)", company, actor.accountId());
    }

    private static MockHttpServletRequestBuilder search(String route, Actor actor, String query) {
        var request = auth(get(route), actor);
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

    private JsonNode result(MockHttpServletRequestBuilder request) throws Exception {
        var response = send(request).andExpect(status().isOk()).andReturn().getResponse();
        assertThat(response.getHeaders(HttpHeaders.CACHE_CONTROL)).containsExactly("no-store");
        return json.readTree(response.getContentAsByteArray());
    }

    private JsonNode assertError(MockHttpServletRequestBuilder request, int statusCode, String code)
        throws Exception {
        var response = send(request).andExpect(status().is(statusCode)).andReturn().getResponse();
        assertThat(response.getHeaders(HttpHeaders.CACHE_CONTROL)).containsExactly("no-store");
        JsonNode body = json.readTree(response.getContentAsByteArray());
        assertThat(body.path("errorCode").asText()).isEqualTo(code);
        return body;
    }

    private void assertCursorError(MockHttpServletRequestBuilder request, String cursor) throws Exception {
        assertError(request.param("cursor", cursor), 400, "INVALID_CURSOR");
    }

    private void assertSkillAndFilter(String route, Actor actor, String key, UUID first, UUID second)
        throws Exception {
        var matches = result(
            search(route, actor, KEYWORD).param("skills", SKILL_B.toString(), SKILL_A.toString())
        );
        assertThat(ids(matches, key)).containsExactly(first, second);
    }

    private void assertPublicBrowse() throws Exception {
        var response = send(get(PUBLIC_JOBS).param("query", KEYWORD)).andExpect(status().isOk()).andReturn();
        JsonNode page = json.readTree(response.getResponse().getContentAsByteArray());
        assertThat(ids(page, "jobId")).containsExactly(JOB_TOP, JOB_TIE_B, JOB_TIE_A);
        assertError(get(PUBLIC_JOBS).param("mode", KEYWORD_ONLY), 400, "INVALID_REQUEST");
    }

    private List<UUID> pagedIds(String route, Actor actor, String query, String key, int limit)
        throws Exception {
        String cursor = null;
        List<UUID> found = new ArrayList<>();
        for (int n = 0; n < 4; n++) {
            var request = search(route, actor, query)
                .param("limit", Integer.toString(limit))
                .param("mode", KEYWORD_ONLY);
            if (cursor != null) request.param("cursor", cursor);
            JsonNode page = result(request);
            found.addAll(ids(page, key));
            if (!page.at("/page/hasMore").asBoolean()) {
                assertThat(page.at("/page/nextCursor").isNull()).isTrue();
                return found;
            }
            cursor = nextCursor(page);
        }
        throw new AssertionError("Unexpected extra fixture page");
    }

    private static String nextCursor(JsonNode page) {
        assertThat(page.at("/page/hasMore").asBoolean()).isTrue();
        String cursor = page.at("/page/nextCursor").asText();
        assertThat(cursor).isNotBlank();
        return cursor;
    }

    private static List<UUID> ids(JsonNode search, String key) {
        return StreamSupport.stream(search.path("items").spliterator(), false)
            .map(item -> UUID.fromString(item.path(key).asText()))
            .toList();
    }

    private static void assertMode(JsonNode search, String expectedMode, boolean degraded) {
        assertThat(search.path("retrievalMode").asText()).isEqualTo(expectedMode);
        assertThat(search.path("degraded").asBoolean()).isEqualTo(degraded);
        assertThat(search.path("scoringVersion").asText()).isEqualTo("keyword-fts-1");
        assertThat(search.path("modelVersion").isNull()).isTrue();
        if (degraded) assertThat(search.path("degradedReason").asText()).isEqualTo("SEMANTIC_UNAVAILABLE");
        else assertThat(search.path("degradedReason").isNull()).isTrue();
    }
}
