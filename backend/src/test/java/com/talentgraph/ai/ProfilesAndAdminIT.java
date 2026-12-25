package com.talentgraph.ai;

import static com.talentgraph.ai.discovery.EmbeddingMaterializationService.Outcome.CREATED;
import static com.talentgraph.ai.discovery.EmbeddingMaterializationService.Outcome.STALE_OR_INELIGIBLE;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.administration.AdministrationService;
import com.talentgraph.ai.discovery.EmbeddingMaterializationService;
import com.talentgraph.ai.identity.ActorRole;
import com.talentgraph.ai.identity.ActorView;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.profiles.CleanupProcessor;
import com.talentgraph.ai.profiles.SyntheticProfileProvenance;
import com.talentgraph.ai.shared.revocation.LocalRevocationJournal;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@Tag("postgres-it")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
class ProfilesAndAdminIT {

    @TempDir
    static Path testRoot;

    @DynamicPropertySource
    static void isolateRevocationJournal(DynamicPropertyRegistry registry) {
        registry.add("app.revocation.journal-path", () -> testRoot.resolve("revocations.log").toString());
        registry.add("app.revocation.checkpoint-path", () -> testRoot.resolve("checkpoint.json").toString());
        registry.add("app.cleanup.auto-execute-async", () -> "false");
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate db;

    @Autowired
    AdminPopulationGuard adminGuard;

    @Autowired
    AdministrationService administrationService;

    @Autowired
    CleanupProcessor cleanupProcessor;

    @Autowired
    LocalRevocationJournal journal;

    @Autowired
    SyntheticProfileProvenance provenance;

    @Autowired
    ObjectMapper json;

    @Autowired
    Flyway flyway;

    @Autowired
    EmbeddingMaterializationService embeddingMaterialization;

    private final String prefix = "it18-" + UUID.randomUUID() + "-";
    private final String fixturePass = "TG18#" + UUID.randomUUID();
    private final Queue<UUID> ownedAuditIds = new ConcurrentLinkedQueue<>();
    private static final String ORIGIN = "http://localhost:5173";
    private static final String TG007_PAYLOAD =
        "{\"suggestions\":[{\"evidence\":[{\"path\":\"/text\",\"start\":0,\"end\":6}]}]}";

    @BeforeEach
    void verifyTestDb() {
        assertThat(db.queryForObject("SELECT current_database()", String.class)).isEqualTo(
            "talentgraph_test"
        );
        assertThat(db.queryForObject("SHOW server_version_num", Integer.class)).isGreaterThanOrEqualTo(
            160000
        );
    }

    @AfterEach
    void cleanupFixtures() {
        var migratorDb = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        for (UUID auditId : ownedAuditIds) {
            migratorDb.update("DELETE FROM audit_event WHERE id = ?", auditId);
        }
        String pattern = prefix + "%";
        db.update(
            """
            DELETE FROM cleanup WHERE owner_account_id IN (SELECT id FROM account WHERE login LIKE ?)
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
            DELETE FROM resume WHERE profile_id IN (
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

    private ResultActions send(MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(
            req.with(r -> {
                r.setRemoteAddr(UUID.randomUUID().toString());
                return r;
            })
        );
    }

    private record ActorSession(UUID accountId, String token, UUID sessionId) {}

    private ActorSession createAndSignIn(String suffix, String role) throws Exception {
        String login = prefix + suffix;
        UUID id = adminGuard.provision(login, fixturePass, role);
        var res = send(
            post("/api/v1/auth/sessions")
                .header("Origin", ORIGIN)
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("login", login, "password", fixturePass)))
        )
            .andExpect(status().isOk())
            .andReturn();
        String token = json
            .readTree(res.getResponse().getContentAsByteArray())
            .required("accessToken")
            .asText();
        UUID sessionId = db.queryForObject(
            "SELECT id FROM session WHERE account_id = ? AND revoked_at IS NULL ORDER BY expires_at DESC LIMIT 1",
            UUID.class,
            id
        );
        return new ActorSession(id, token, sessionId);
    }

    @Test
    void candidateProfileCrudPrivacyOptInAndProvenanceClearing() throws Exception {
        var cand = createAndSignIn("cand1", "CANDIDATE");

        // Self guard returns 409 INVALID_STATE before profile creation.
        send(get("/api/v1/profile").header("Authorization", "Bearer " + cand.token()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INVALID_STATE"));

        // Unknown field rejected with 400.
        send(
            post("/api/v1/profile")
                .header("Authorization", "Bearer " + cand.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of("headline", "Java Dev", "syntheticFixture", true, "discoveryOptIn", true)
                    )
                )
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));

        // Trimmed enum value rejected with 422 (M-4).
        send(
            post("/api/v1/profile")
                .header("Authorization", "Bearer " + cand.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of("headline", "Java Dev", "experienceBand", " ENTRY ", "syntheticFixture", true)
                    )
                )
        )
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.fieldErrors[0].field").value("experienceBand"));

        // Self-registration syntheticFixture:true declaration alone never grants verified provenance.
        send(
            post("/api/v1/profile")
                .header("Authorization", "Bearer " + cand.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "headline",
                            "Backend Intern",
                            "location",
                            "Ho Chi Minh City",
                            "experienceBand",
                            "ENTRY",
                            "syntheticFixture",
                            true
                        )
                    )
                )
        )
            .andExpect(status().isCreated())
            .andExpect(header().string("ETag", "\"0\""))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.syntheticFixture").value(false))
            .andExpect(jsonPath("$.discoveryOptIn").value(false))
            .andExpect(jsonPath("$.revision").value(0));

        // Unknown GET query parameter rejected with 400 (M-3).
        send(get("/api/v1/profile?role=ADMIN").header("Authorization", "Bearer " + cand.token()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));

        // Duplicate create returns 409 INVALID_STATE.
        send(
            post("/api/v1/profile")
                .header("Authorization", "Bearer " + cand.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("headline", "Another", "syntheticFixture", true)))
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INVALID_STATE"));

        // Empty PATCH returns 422 without misattributing fieldErrors to expectedRevision (M-4).
        send(
            patch("/api/v1/profile")
                .header("Authorization", "Bearer " + cand.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 0)))
        )
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.errorCode").value("INVALID_VALUE"))
            .andExpect(jsonPath("$.fieldErrors").doesNotExist());

        // Unverified profile requesting discoveryOptIn=true fails with 422 and zero writes.
        send(
            patch("/api/v1/profile")
                .header("Authorization", "Bearer " + cand.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 0, "discoveryOptIn", true)))
        )
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.errorCode").value("INVALID_VALUE"))
            .andExpect(jsonPath("$.fieldErrors[0].field").value("discoveryOptIn"));

        // Unsafe JSON integer (> 2^53 - 1) rejected with 422 (M-2).
        send(
            patch("/api/v1/profile")
                .header("Authorization", "Bearer " + cand.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of("expectedRevision", 9_007_199_254_740_992L, "headline", "Updated")
                    )
                )
        ).andExpect(status().isUnprocessableEntity());

        // Stale revision fails with 409 REVISION_CONFLICT.
        send(
            patch("/api/v1/profile")
                .header("Authorization", "Bearer " + cand.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 5, "headline", "Updated")))
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("REVISION_CONFLICT"));

        // Valid PATCH updates headline and increments revision.
        send(
            patch("/api/v1/profile")
                .header("Authorization", "Bearer " + cand.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(Map.of("expectedRevision", 0, "headline", "Spring Boot Intern"))
                )
        )
            .andExpect(status().isOk())
            .andExpect(header().string("ETag", "\"1\""))
            .andExpect(jsonPath("$.headline").value("Spring Boot Intern"))
            .andExpect(jsonPath("$.revision").value(1));

        // POST /profile blocked while revoking profile or pending PROFILE cleanup exists (409 INVALID_STATE).
        var revokingCand = createAndSignIn("cand-revoking", "CANDIDATE");
        UUID revokedProfId = UUID.randomUUID();
        db.update(
            """
            INSERT INTO profile(id, account_id, headline, synthetic_fixture, discovery_opt_in, revision, revoked_at)
            VALUES (?, ?, 'Revoking', FALSE, FALSE, 0, clock_timestamp())
            """,
            revokedProfId,
            revokingCand.accountId()
        );
        send(
            post("/api/v1/profile")
                .header("Authorization", "Bearer " + revokingCand.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("headline", "Recreated", "syntheticFixture", false)))
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INVALID_STATE"));

        var cleanupCand = createAndSignIn("cand-cleanup", "CANDIDATE");
        db.update(
            """
            INSERT INTO cleanup(id, owner_account_id, target_scope, target_id, state)
            VALUES (?, ?, 'PROFILE', ?, 'PENDING')
            """,
            UUID.randomUUID(),
            cleanupCand.accountId(),
            UUID.randomUUID()
        );
        send(
            post("/api/v1/profile")
                .header("Authorization", "Bearer " + cleanupCand.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("headline", "Recreated", "syntheticFixture", false)))
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INVALID_STATE"));

        // Verified seeded synthetic profile can opt in; opt-out and unverified edits synchronously delete search_document.
        var verifiedCand = createAndSignIn("cand-verified", "CANDIDATE");
        UUID verifiedProfileId = provenance.seedVerifiedSyntheticProfile(
            verifiedCand.accountId(),
            "Curated Synthetic Java Engineer",
            "Da Nang",
            "MID"
        );
        seedLegacyTaxonomyCollision(verifiedProfileId);

        send(
            patch("/api/v1/profile")
                .header("Authorization", "Bearer " + verifiedCand.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 0, "discoveryOptIn", true)))
        )
            .andExpect(status().isOk())
            .andExpect(header().string("ETag", "\"1\""))
            .andExpect(jsonPath("$.syntheticFixture").value(true))
            .andExpect(jsonPath("$.discoveryOptIn").value(true));

        UUID docId = db.queryForObject(
            "SELECT id FROM search_document WHERE profile_id = ?",
            UUID.class,
            verifiedProfileId
        );
        assertThat(docId).isNotNull();
        assertThat(
            db.queryForObject("SELECT source_revision FROM search_document WHERE id = ?", Long.class, docId)
        ).isEqualTo(1L);
        assertThat(
            db.queryForObject("SELECT authorized_text FROM search_document WHERE id = ?", String.class, docId)
        )
            .contains("Canonical label")
            .doesNotContain("Legacy alias");
        assertThat(
            db.queryForList(
                "SELECT taxonomy_version FROM profile_fact WHERE profile_id = ?",
                String.class,
                verifiedProfileId
            )
        ).containsExactlyInAnyOrder("demo-1", "demo\u200B-1");
        assertThat(materializeProfile(verifiedProfileId)).isEqualTo(docId);

        // Explicit opt-out synchronously removes search_document and cascaded embedding.
        send(
            patch("/api/v1/profile")
                .header("Authorization", "Bearer " + verifiedCand.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 1, "discoveryOptIn", false)))
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.discoveryOptIn").value(false));
        assertThat(
            db.queryForObject(
                "SELECT count(*) FROM search_document WHERE profile_id = ?",
                Integer.class,
                verifiedProfileId
            )
        ).isZero();
        assertThat(
            db.queryForObject("SELECT count(*) FROM embedding WHERE document_id = ?", Integer.class, docId)
        ).isZero();

        // Re-opt-in, then edit headline -> clears syntheticFixture, provenance hash, and discoveryOptIn atomically.
        send(
            patch("/api/v1/profile")
                .header("Authorization", "Bearer " + verifiedCand.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 2, "discoveryOptIn", true)))
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.discoveryOptIn").value(true));
        assertThat(
            db.queryForObject(
                "SELECT source_revision FROM search_document WHERE profile_id = ?",
                Long.class,
                verifiedProfileId
            )
        ).isEqualTo(3L);
        send(
            patch("/api/v1/profile")
                .header("Authorization", "Bearer " + verifiedCand.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of("expectedRevision", 3, "headline", "Edited Beyond Manifest")
                    )
                )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.syntheticFixture").value(false))
            .andExpect(jsonPath("$.discoveryOptIn").value(false));
        assertThat(
            db.queryForObject(
                "SELECT fixture_provenance_hash FROM profile WHERE id = ?",
                String.class,
                verifiedProfileId
            )
        ).isNull();
        assertThat(
            db.queryForObject(
                "SELECT count(*) FROM search_document WHERE profile_id = ?",
                Integer.class,
                verifiedProfileId
            )
        ).isZero();
    }

    private void seedLegacyTaxonomyCollision(UUID profileId) {
        UUID skillId = UUID.randomUUID();
        db.update(
            """
            INSERT INTO profile_fact(id, profile_id, fact_type, canonical_skill_id, taxonomy_version,
                                     assertion_status, value, provenance_kind)
            VALUES (?, ?, 'SKILL', ?, 'demo-1', 'SUPPORTED', 'Canonical label', 'OWNER_AUTHORED'),
                   (?, ?, 'SKILL', ?, ?, 'SUPPORTED', 'Legacy alias', 'OWNER_AUTHORED')
            """,
            UUID.randomUUID(),
            profileId,
            skillId,
            UUID.randomUUID(),
            profileId,
            skillId,
            "demo\u200B-1"
        );
    }

    @Test
    void resumeDeleteImmediatelyRemovesCvSkillFromSearchAndClearsTheStaleVector() throws Exception {
        assertThat(
            db.queryForObject("SELECT last_sequence FROM revocation_cursor WHERE id = 1", Long.class)
        ).isZero();
        var candidate = createAndSignIn("resume-search-owner", "CANDIDATE");
        var recruiter = createAndSignIn("resume-search-reader", "RECRUITER");
        UUID profileId = provenance.seedVerifiedSyntheticProfile(
            candidate.accountId(),
            "Finchboat Engineer",
            "Da Nang",
            "MID"
        );
        UUID resumeId = UUID.randomUUID();
        UUID companyId = linkSearchCompany(recruiter.accountId());
        try {
            seedWorkerProfileFacts(profileId, resumeId);
            optInFromRevisionZero(candidate.token());
            UUID docId = materializeProfile(profileId);
            assertThat(attachSearchVector(profileId)).isEqualTo(docId);
            String oldHash = documentHash(docId);
            expectProfileHits(companyId, recruiter.token(), "Finchboat Docker", 1);
            assertThat(
                semanticProfile(companyId, recruiter.token(), "Finchboat Docker", profileId)
            ).hasValueSatisfying(item -> assertThat(item.path("skills").toString()).contains("Docker"));

            send(
                delete("/api/v1/resumes/" + resumeId).header("Authorization", "Bearer " + candidate.token())
            ).andExpect(status().isAccepted());
            expectProfileHits(companyId, recruiter.token(), "Finchboat Docker", 0);
            expectProfileHits(companyId, recruiter.token(), "Finchboat Kubernetes", 1);
            assertThat(
                semanticProfile(companyId, recruiter.token(), "Finchboat Docker", profileId)
            ).isEmpty();
            assertThat(
                db.queryForObject(
                    "SELECT source_revision FROM search_document WHERE id = ?",
                    Long.class,
                    docId
                )
            ).isEqualTo(2L);
            assertThat(
                db.queryForObject(
                    "SELECT count(*) FROM embedding WHERE document_id = ?",
                    Integer.class,
                    docId
                )
            ).isZero();
            assertThat(documentHash(docId)).isNotEqualTo(oldHash);
            assertThat(embeddingMaterialization.materialize(docId).outcome()).isEqualTo(CREATED);
            assertThat(
                db.queryForObject(
                    "SELECT content_hash FROM embedding WHERE document_id = ?",
                    String.class,
                    docId
                )
            ).isEqualTo(documentHash(docId));
            assertThat(
                semanticProfile(companyId, recruiter.token(), "Finchboat Kubernetes", profileId)
            ).hasValueSatisfying(item ->
                assertThat(item.path("skills").toString()).contains("Kubernetes").doesNotContain("Docker")
            );
        } finally {
            db.update("DELETE FROM membership WHERE company_id = ?", companyId);
            db.update("DELETE FROM company WHERE id = ?", companyId);
            // This test writes the singleton cursor. Restore it with the isolated journal before later suites start.
            resetRevocationFixture();
        }
    }

    @Test
    void profileDeletionRevokesMaterializedEmbeddingInTheRequestTransaction() throws Exception {
        var candidate = createAndSignIn("embedding-profile-delete", "CANDIDATE");
        var recruiter = createAndSignIn("embedding-deletion-reader", "RECRUITER");
        UUID profileId = provenance.seedVerifiedSyntheticProfile(
            candidate.accountId(),
            "Synthetic Cleanup Engineer",
            "Da Nang",
            "MID"
        );
        UUID company = linkSearchCompany(recruiter.accountId());
        try {
            optInFromRevisionZero(candidate.token());
            UUID document = materializeProfile(profileId);
            assertThat(
                semanticProfile(company, recruiter.token(), "Synthetic Cleanup Engineer", profileId)
            ).isPresent();
            send(
                delete("/api/v1/profile")
                    .header("Authorization", "Bearer " + candidate.token())
                    .header("X-Profile-Id", profileId.toString())
            ).andExpect(status().isAccepted());
            assertThat(
                db.queryForObject(
                    "SELECT count(*) FROM search_document WHERE id = ?",
                    Integer.class,
                    document
                )
            ).isZero();
            assertThat(
                db.queryForObject(
                    "SELECT count(*) FROM embedding WHERE document_id = ?",
                    Integer.class,
                    document
                )
            ).isZero();
            assertThat(embeddingMaterialization.materialize(document).outcome()).isEqualTo(
                STALE_OR_INELIGIBLE
            );
            assertThat(
                semanticProfile(company, recruiter.token(), "Synthetic Cleanup Engineer", profileId)
            ).isEmpty();
        } finally {
            db.update("DELETE FROM membership WHERE company_id = ?", company);
            db.update("DELETE FROM company WHERE id = ?", company);
            resetRevocationFixture();
        }
    }

    private void resetRevocationFixture() throws IOException {
        db.update("UPDATE revocation_cursor SET last_sequence = 0, last_mac_hex = NULL WHERE id = 1");
        journal.resetForEmptyCursorTest();
    }

    private UUID materializeProfile(UUID profileId) {
        UUID document = db.queryForObject(
            "SELECT id FROM search_document WHERE profile_id = ?",
            UUID.class,
            profileId
        );
        assertThat(embeddingMaterialization.materialize(document).outcome()).isEqualTo(CREATED);
        assertThat(
            db.queryForObject("SELECT count(*) FROM embedding WHERE document_id = ?", Integer.class, document)
        ).isEqualTo(1);
        return document;
    }

    private String documentHash(UUID document) {
        return db.queryForObject(
            "SELECT content_hash FROM search_document WHERE id = ?",
            String.class,
            document
        );
    }

    private UUID linkSearchCompany(UUID recruiterId) {
        UUID companyId = UUID.randomUUID();
        db.update(
            "INSERT INTO company(id, name, description) VALUES (?, 'Finchboat Studio', 'Synthetic search fixture')",
            companyId
        );
        db.update("INSERT INTO membership(company_id, account_id) VALUES (?, ?)", companyId, recruiterId);
        return companyId;
    }

    private void optInFromRevisionZero(String token) throws Exception {
        send(
            patch("/api/v1/profile")
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 0, "discoveryOptIn", true)))
        ).andExpect(status().isOk());
    }

    private UUID attachSearchVector(UUID profileId) {
        return db.queryForObject(
            """
            INSERT INTO embedding(document_id, model_version, content_hash, vec, dimensions)
            SELECT id, 'mock-v1', content_hash, '[1,0]'::vector, 2 FROM search_document WHERE profile_id = ?
            RETURNING document_id
            """,
            UUID.class,
            profileId
        );
    }

    private void expectProfileHits(UUID companyId, String token, String terms, int count) throws Exception {
        send(
            get("/api/v1/companies/" + companyId + "/search/profiles")
                .header("Authorization", "Bearer " + token)
                .param("query", terms)
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(count));
    }

    private Optional<JsonNode> semanticProfile(UUID company, String token, String query, UUID profile)
        throws Exception {
        var response = send(
            get("/api/v1/companies/" + company + "/search/profiles")
                .header("Authorization", "Bearer " + token)
                .param("mode", "SEMANTIC_ONLY")
                .param("query", query)
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.retrievalMode").value("SEMANTIC_ONLY"))
            .andReturn()
            .getResponse();
        assertThat(response.getHeaders("Cache-Control")).containsExactly("no-store");
        for (JsonNode item : json.readTree(response.getContentAsByteArray()).path("items")) {
            if (profile.toString().equals(item.path("profileId").asText())) return Optional.of(item);
        }
        return Optional.empty();
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void resumeWorkerRefreshesEligibleProjectionWhenDerivedCleanupWasPending(boolean replayRemovedFacts)
        throws Exception {
        var cand = createAndSignIn("worker-projection", "CANDIDATE");
        UUID profileId = provenance.seedVerifiedSyntheticProfile(
            cand.accountId(),
            "Build engineer",
            "Da Nang",
            "MID"
        );
        UUID resumeId = UUID.randomUUID();
        seedWorkerProfileFacts(profileId, resumeId);
        optInFromRevisionZero(cand.token());
        assertThat(
            db.queryForObject(
                "SELECT authorized_text FROM search_document WHERE profile_id = ?",
                String.class,
                profileId
            )
        ).contains("Kubernetes", "Docker");

        UUID cleanupId = seedPendingResumeCleanup(cand.accountId(), profileId, resumeId);
        if (replayRemovedFacts) {
            db.update(
                "DELETE FROM profile_fact WHERE profile_id = ? AND provenance_kind = 'EXTRACTION_ACCEPTED'",
                profileId
            );
            db.update("UPDATE profile SET revision = revision + 1 WHERE id = ?", profileId);
            db.update("DELETE FROM search_document WHERE profile_id = ?", profileId);
        }

        assertThat(cleanupProcessor.processCleanup(cleanupId, true)).isTrue();
        assertThat(
            db.queryForObject(
                "SELECT authorized_text FROM search_document WHERE profile_id = ?",
                String.class,
                profileId
            )
        )
            .contains("Kubernetes")
            .doesNotContain("Docker");
        assertThat(
            db.queryForObject(
                "SELECT source_revision FROM search_document WHERE profile_id = ?",
                Long.class,
                profileId
            )
        ).isEqualTo(2L);
    }

    private void seedWorkerProfileFacts(UUID profileId, UUID resumeId) {
        db.update(
            """
            INSERT INTO resume(id, profile_id, request_key, object_key, content_digest, media_type, byte_size)
            VALUES (?, ?, ?, ?, repeat('c', 64), 'application/pdf', 100)
            """,
            resumeId,
            profileId,
            UUID.randomUUID(),
            "objects/" + resumeId
        );
        UUID extractionId = UUID.randomUUID();
        db.update(
            "INSERT INTO processing_job(id, resume_id, processing_version, state) VALUES (?, ?, 1, 'COMPLETED')",
            extractionId,
            resumeId
        );
        db.update(
            """
            INSERT INTO extraction(processing_job_id, source_revision, schema_version, prompt_version,
                                   model_version, taxonomy_version, payload_json)
            VALUES (?, 0, 's1', 'p1', 'mock', 'v1', ?::jsonb)
            """,
            extractionId,
            TG007_PAYLOAD
        );
        db.update(
            """
            INSERT INTO profile_fact(id, profile_id, extraction_id, fact_type, canonical_skill_id, taxonomy_version,
                                     assertion_status, value, provenance_kind, evidence_path)
            VALUES (?, ?, NULL, 'SKILL', ?, 'v1', 'SUPPORTED', 'Kubernetes', 'OWNER_AUTHORED', NULL),
                   (?, ?, ?, 'SKILL', ?, 'v1', 'SUPPORTED', 'Docker', 'EXTRACTION_ACCEPTED', '/suggestions/0/evidence/0')
            """,
            UUID.randomUUID(),
            profileId,
            UUID.randomUUID(),
            UUID.randomUUID(),
            profileId,
            extractionId,
            UUID.randomUUID()
        );
    }

    private UUID seedPendingResumeCleanup(UUID accountId, UUID profileId, UUID resumeId) {
        db.update("UPDATE resume SET revoked_at = clock_timestamp() WHERE id = ?", resumeId);
        UUID cleanupId = UUID.randomUUID();
        db.update(
            """
            INSERT INTO cleanup(id, owner_account_id, target_scope, target_id, profile_id, resume_id, state, step_receipts)
            VALUES (?, ?, 'RESUME', ?, ?, ?, 'PENDING', '{"DERIVED":"PENDING","PROJECTIONS":"DONE"}'::jsonb)
            """,
            cleanupId,
            accountId,
            resumeId,
            profileId,
            resumeId
        );
        return cleanupId;
    }

    @Test
    void factD2ProvenanceCrossOwnerDenialAndSequentialIfMatchDeletes() throws Exception {
        var owner = createAndSignIn("fact-owner", "CANDIDATE");
        var foreign = createAndSignIn("fact-foreign", "CANDIDATE");

        var ownerProfile = json.readTree(
            send(
                post("/api/v1/profile")
                    .header("Authorization", "Bearer " + owner.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of("headline", "Java Candidate", "syntheticFixture", false)
                        )
                    )
            )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID ownerProfileId = UUID.fromString(ownerProfile.required("profileId").asText());

        var foreignProfile = json.readTree(
            send(
                post("/api/v1/profile")
                    .header("Authorization", "Bearer " + foreign.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of("headline", "Other Candidate", "syntheticFixture", false)
                        )
                    )
            )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID foreignProfileId = UUID.fromString(foreignProfile.required("profileId").asText());

        UUID javaSkillId = UUID.randomUUID();
        UUID dockerSkillId = UUID.randomUUID();

        // MANUAL SKILL creation succeeds -> rev 1.
        var fact1Res = send(
            post("/api/v1/profile/facts")
                .header("Authorization", "Bearer " + owner.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "expectedRevision",
                            0,
                            "action",
                            "MANUAL",
                            "factType",
                            "SKILL",
                            "value",
                            "Java 21",
                            "assertionStatus",
                            "SUPPORTED",
                            "canonicalSkillId",
                            javaSkillId.toString(),
                            "taxonomyVersion",
                            "v1"
                        )
                    )
                )
        )
            .andExpect(status().isCreated())
            .andExpect(header().string("ETag", "\"1\""))
            .andExpect(jsonPath("$.fact.provenanceKind").value("OWNER_AUTHORED"))
            .andReturn();
        UUID fact1Id = UUID.fromString(
            json
                .readTree(fact1Res.getResponse().getContentAsByteArray())
                .required("fact")
                .required("factId")
                .asText()
        );

        // Duplicate POST on same mapped skill yields 409 INTENT_CONFLICT.
        send(
            post("/api/v1/profile/facts")
                .header("Authorization", "Bearer " + owner.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "expectedRevision",
                            1,
                            "action",
                            "MANUAL",
                            "factType",
                            "SKILL",
                            "value",
                            "Java 21",
                            "assertionStatus",
                            "SUPPORTED",
                            "canonicalSkillId",
                            javaSkillId.toString(),
                            "taxonomyVersion",
                            "v1"
                        )
                    )
                )
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INTENT_CONFLICT"));

        assertTaxonomyVersionRejected(post("/api/v1/profile/facts"), owner.token(), javaSkillId, "v\u200B1");
        assertTaxonomyVersionRejected(
            put("/api/v1/profile/facts/" + fact1Id),
            owner.token(),
            javaSkillId,
            " v1"
        );

        // Non-MANUAL cannot assert CONFIRMED_MISSING.
        send(
            post("/api/v1/profile/facts")
                .header("Authorization", "Bearer " + owner.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "expectedRevision",
                            1,
                            "action",
                            "KEEP_INDEPENDENTLY",
                            "factType",
                            "SKILL",
                            "value",
                            "Docker",
                            "assertionStatus",
                            "CONFIRMED_MISSING",
                            "canonicalSkillId",
                            dockerSkillId.toString(),
                            "taxonomyVersion",
                            "v1"
                        )
                    )
                )
        )
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.errorCode").value("INVALID_VALUE"));

        // Seed owner extraction (TG-007 compliant path "/text") + stale source_revision + revoked + foreign extraction.
        UUID ownerResumeId = UUID.randomUUID(),
            ownerExtractionId = UUID.randomUUID();
        UUID staleSourceRevJobId = UUID.randomUUID();
        UUID revokedResumeId = UUID.randomUUID(),
            revokedJobId = UUID.randomUUID();
        UUID foreignResumeId = UUID.randomUUID(),
            foreignExtractionId = UUID.randomUUID();

        db.update(
            "INSERT INTO resume(id, profile_id, request_key, object_key, content_digest, source_revision, media_type, byte_size) VALUES (?, ?, ?, ?, repeat('c', 64), 1, 'application/pdf', 100)",
            ownerResumeId,
            ownerProfileId,
            UUID.randomUUID(),
            "obj-" + ownerResumeId
        );
        db.update(
            "INSERT INTO processing_job(id, resume_id, processing_version, state) VALUES (?, ?, 1, 'COMPLETED')",
            ownerExtractionId,
            ownerResumeId
        );
        db.update(
            "INSERT INTO extraction(processing_job_id, source_revision, schema_version, prompt_version, model_version, taxonomy_version, payload_json) VALUES (?, 1, 's1', 'p1', 'mock', 'v1', ?::jsonb)",
            ownerExtractionId,
            TG007_PAYLOAD
        );

        // Mismatched source_revision extraction (H-1).
        db.update(
            "INSERT INTO processing_job(id, resume_id, processing_version, state) VALUES (?, ?, 2, 'COMPLETED')",
            staleSourceRevJobId,
            ownerResumeId
        );
        db.update(
            "INSERT INTO extraction(processing_job_id, source_revision, schema_version, prompt_version, model_version, taxonomy_version, payload_json) VALUES (?, 9, 's1', 'p1', 'mock', 'v1', ?::jsonb)",
            staleSourceRevJobId,
            TG007_PAYLOAD
        );

        // Revoked resume extraction.
        db.update(
            "INSERT INTO resume(id, profile_id, request_key, object_key, content_digest, source_revision, media_type, byte_size, revoked_at) VALUES (?, ?, ?, ?, repeat('e', 64), 1, 'application/pdf', 100, clock_timestamp())",
            revokedResumeId,
            ownerProfileId,
            UUID.randomUUID(),
            "obj-" + revokedResumeId
        );
        db.update(
            "INSERT INTO processing_job(id, resume_id, processing_version, state) VALUES (?, ?, 1, 'COMPLETED')",
            revokedJobId,
            revokedResumeId
        );
        db.update(
            "INSERT INTO extraction(processing_job_id, source_revision, schema_version, prompt_version, model_version, taxonomy_version, payload_json) VALUES (?, 1, 's1', 'p1', 'mock', 'v1', ?::jsonb)",
            revokedJobId,
            TG007_PAYLOAD
        );

        // Foreign extraction.
        db.update(
            "INSERT INTO resume(id, profile_id, request_key, object_key, content_digest, source_revision, media_type, byte_size) VALUES (?, ?, ?, ?, repeat('d', 64), 1, 'application/pdf', 100)",
            foreignResumeId,
            foreignProfileId,
            UUID.randomUUID(),
            "obj-" + foreignResumeId
        );
        db.update(
            "INSERT INTO processing_job(id, resume_id, processing_version, state) VALUES (?, ?, 1, 'COMPLETED')",
            foreignExtractionId,
            foreignResumeId
        );
        db.update(
            "INSERT INTO extraction(processing_job_id, source_revision, schema_version, prompt_version, model_version, taxonomy_version, payload_json) VALUES (?, 1, 's1', 'p1', 'mock', 'v1', ?::jsonb)",
            foreignExtractionId,
            TG007_PAYLOAD
        );

        // Foreign, stale source_revision, revoked resume, literal "/text", and out-of-range pointers -> 422 INVALID_EVIDENCE (C-1, H-1).
        for (var bad : List.of(
            Map.entry(foreignExtractionId, "/suggestions/0/evidence/0"),
            Map.entry(staleSourceRevJobId, "/suggestions/0/evidence/0"),
            Map.entry(revokedJobId, "/suggestions/0/evidence/0"),
            Map.entry(ownerExtractionId, "/text"),
            Map.entry(ownerExtractionId, "/suggestions/9/evidence/0"),
            Map.entry(ownerExtractionId, " /suggestions/0/evidence/0 ")
        )) {
            send(
                post("/api/v1/profile/facts")
                    .header("Authorization", "Bearer " + owner.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of(
                                "expectedRevision",
                                1,
                                "action",
                                "ACCEPT_FROM_CV",
                                "factType",
                                "SKILL",
                                "value",
                                "Docker",
                                "assertionStatus",
                                "SUPPORTED",
                                "canonicalSkillId",
                                dockerSkillId.toString(),
                                "taxonomyVersion",
                                "v1",
                                "extractionId",
                                bad.getKey().toString(),
                                "evidencePath",
                                bad.getValue()
                            )
                        )
                    )
            )
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("INVALID_EVIDENCE"));
        }

        // Valid same-profile TG-007 JSON Pointer accepted -> rev 2, EXTRACTION_ACCEPTED (C-1).
        var fact2Res = send(
            post("/api/v1/profile/facts")
                .header("Authorization", "Bearer " + owner.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "expectedRevision",
                            1,
                            "action",
                            "ACCEPT_FROM_CV",
                            "factType",
                            "SKILL",
                            "value",
                            "Docker",
                            "assertionStatus",
                            "SUPPORTED",
                            "canonicalSkillId",
                            dockerSkillId.toString(),
                            "taxonomyVersion",
                            "v1",
                            "extractionId",
                            ownerExtractionId.toString(),
                            "evidencePath",
                            "/suggestions/0/evidence/0"
                        )
                    )
                )
        )
            .andExpect(status().isCreated())
            .andExpect(header().string("ETag", "\"2\""))
            .andExpect(jsonPath("$.fact.provenanceKind").value("EXTRACTION_ACCEPTED"))
            .andExpect(jsonPath("$.fact.extractionId").value(ownerExtractionId.toString()))
            .andExpect(jsonPath("$.fact.evidencePath").value("/suggestions/0/evidence/0"))
            .andReturn();
        UUID fact2Id = UUID.fromString(
            json
                .readTree(fact2Res.getResponse().getContentAsByteArray())
                .required("fact")
                .required("factId")
                .asText()
        );

        // PUT colliding on another existing mapped skill returns 409 INTENT_CONFLICT.
        send(
            put("/api/v1/profile/facts/" + fact2Id)
                .header("Authorization", "Bearer " + owner.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "expectedRevision",
                            2,
                            "action",
                            "KEEP_INDEPENDENTLY",
                            "factType",
                            "SKILL",
                            "value",
                            "Java 21",
                            "assertionStatus",
                            "SUPPORTED",
                            "canonicalSkillId",
                            javaSkillId.toString(),
                            "taxonomyVersion",
                            "v1"
                        )
                    )
                )
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INTENT_CONFLICT"));

        // D2 explicit KEEP_INDEPENDENTLY clears extractionId and evidencePath -> rev 3.
        send(
            put("/api/v1/profile/facts/" + fact2Id)
                .header("Authorization", "Bearer " + owner.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "expectedRevision",
                            2,
                            "action",
                            "KEEP_INDEPENDENTLY",
                            "factType",
                            "SKILL",
                            "value",
                            "Docker Compose",
                            "assertionStatus",
                            "SUPPORTED",
                            "canonicalSkillId",
                            dockerSkillId.toString(),
                            "taxonomyVersion",
                            "v1"
                        )
                    )
                )
        )
            .andExpect(status().isOk())
            .andExpect(header().string("ETag", "\"3\""))
            .andExpect(jsonPath("$.fact.provenanceKind").value("OWNER_AUTHORED"))
            .andExpect(jsonPath("$.fact.extractionId").doesNotExist())
            .andExpect(jsonPath("$.fact.evidencePath").doesNotExist());

        // A1 ordering on PUT: foreign factId with bad extractionId MUST return 404 NOT_FOUND, not 422 (H-2).
        send(
            put("/api/v1/profile/facts/" + fact1Id)
                .header("Authorization", "Bearer " + foreign.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "expectedRevision",
                            99,
                            "action",
                            "ACCEPT_FROM_CV",
                            "factType",
                            "SKILL",
                            "value",
                            "Docker",
                            "assertionStatus",
                            "SUPPORTED",
                            "canonicalSkillId",
                            dockerSkillId.toString(),
                            "taxonomyVersion",
                            "v1",
                            "extractionId",
                            UUID.randomUUID().toString(),
                            "evidencePath",
                            "/suggestions/0/evidence/0"
                        )
                    )
                )
        )
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));

        // Foreign candidate cannot delete owner's fact -> 404 NOT_FOUND.
        send(
            delete("/api/v1/profile/facts/" + fact1Id)
                .header("Authorization", "Bearer " + foreign.token())
                .header("If-Match", "\"0\"")
        )
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));

        // Missing/unsafe If-Match -> 400; stale If-Match -> 409; sequential ETag deletes -> 204 ("4"), then 204 ("5").
        send(
            delete("/api/v1/profile/facts/" + fact1Id).header("Authorization", "Bearer " + owner.token())
        ).andExpect(status().isBadRequest());
        send(
            delete("/api/v1/profile/facts/" + fact1Id)
                .header("Authorization", "Bearer " + owner.token())
                .header("If-Match", "\"9007199254740992\"")
        ).andExpect(status().isBadRequest());
        send(
            delete("/api/v1/profile/facts/" + fact1Id)
                .header("Authorization", "Bearer " + owner.token())
                .header("If-Match", "\"1\"")
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("REVISION_CONFLICT"));

        var del1 = send(
            delete("/api/v1/profile/facts/" + fact1Id)
                .header("Authorization", "Bearer " + owner.token())
                .header("If-Match", "\"3\"")
        )
            .andExpect(status().isNoContent())
            .andExpect(header().string("ETag", "\"4\""))
            .andReturn();
        String nextIfMatch = del1.getResponse().getHeader("ETag");

        send(
            delete("/api/v1/profile/facts/" + fact2Id)
                .header("Authorization", "Bearer " + owner.token())
                .header("If-Match", nextIfMatch)
        )
            .andExpect(status().isNoContent())
            .andExpect(header().string("ETag", "\"5\""));
    }

    private void assertTaxonomyVersionRejected(
        MockHttpServletRequestBuilder request,
        String token,
        UUID skillId,
        String taxonomyVersion
    ) throws Exception {
        var body = Map.of(
            "expectedRevision",
            1,
            "action",
            "MANUAL",
            "factType",
            "SKILL",
            "value",
            "Java 21",
            "assertionStatus",
            "SUPPORTED",
            "canonicalSkillId",
            skillId.toString(),
            "taxonomyVersion",
            taxonomyVersion
        );
        send(
            request
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content(json.writeValueAsBytes(body))
        )
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.errorCode").value("INVALID_VALUE"))
            .andExpect(jsonPath("$.fieldErrors[0].field").value("taxonomyVersion"));
    }

    @Test
    void adminModerationAuditPaginationAndConcurrentLastAdminProtection() throws Exception {
        assertThat(
            db.queryForObject("SELECT count(*) FROM account WHERE role = 'ADMIN' AND enabled", Integer.class)
        ).isZero();

        var admin1 = createAndSignIn("adm1", "ADMIN");
        var admin2 = createAndSignIn("adm2", "ADMIN");
        var rec = createAndSignIn("rec1", "RECRUITER");
        var cand = createAndSignIn("cand-mod", "CANDIDATE");

        // Role matrix enforcement (A1).
        send(get("/api/v1/admin/moderation/accounts").header("Authorization", "Bearer " + cand.token()))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));
        send(get("/api/v1/admin/audit-events").header("Authorization", "Bearer " + rec.token()))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));
        send(
            post("/api/v1/profile")
                .header("Authorization", "Bearer " + rec.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("headline", "Nope", "syntheticFixture", false)))
        )
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));

        // Unknown query param and blank cursor rejected (M-3).
        send(
            get("/api/v1/admin/moderation/accounts?unknown=1").header(
                "Authorization",
                "Bearer " + admin1.token()
            )
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));
        send(
            get("/api/v1/admin/moderation/accounts?cursor=").header(
                "Authorization",
                "Bearer " + admin1.token()
            )
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_CURSOR"));

        // Paginated account list with HMAC cursor + cross-admin cursor rejection (400 INVALID_CURSOR).
        var page1 = json.readTree(
            send(
                get("/api/v1/admin/moderation/accounts?limit=2").header(
                    "Authorization",
                    "Bearer " + admin1.token()
                )
            )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.page.hasMore").value(true))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        String cursor = page1.required("page").required("nextCursor").asText();
        send(
            get("/api/v1/admin/moderation/accounts?limit=2&cursor=" + cursor).header(
                "Authorization",
                "Bearer " + admin1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(2));
        send(
            get("/api/v1/admin/moderation/accounts?limit=2&cursor=" + cursor).header(
                "Authorization",
                "Bearer " + admin2.token()
            )
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_CURSOR"));

        // Disable candidate: wrong reason -> 422, stale epoch -> 409, valid -> 200 + auditId + immediate session invalidation.
        send(
            patch("/api/v1/admin/accounts/" + cand.accountId())
                .header("Authorization", "Bearer " + admin1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of("enabled", false, "expectedSessionEpoch", 0, "reasonCode", "ACCESS_RESTORED")
                    )
                )
        ).andExpect(status().isUnprocessableEntity());
        send(
            patch("/api/v1/admin/accounts/" + cand.accountId())
                .header("Authorization", "Bearer " + admin1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of("enabled", false, "expectedSessionEpoch", 9, "reasonCode", "POLICY_VIOLATION")
                    )
                )
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("REVISION_CONFLICT"));

        Instant beforeMod = Instant.now().minusSeconds(5);
        var disRes = json.readTree(
            send(
                patch("/api/v1/admin/accounts/" + cand.accountId())
                    .header("Authorization", "Bearer " + admin1.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of(
                                "enabled",
                                false,
                                "expectedSessionEpoch",
                                0,
                                "reasonCode",
                                "POLICY_VIOLATION"
                            )
                        )
                    )
            )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.sessionEpoch").value(1))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID disAuditId = UUID.fromString(disRes.required("auditId").asText());
        ownedAuditIds.add(disAuditId);

        // Candidate's existing Bearer token is immediately rejected with 401.
        send(get("/api/v1/me").header("Authorization", "Bearer " + cand.token())).andExpect(
            status().isUnauthorized()
        );

        // Same-state disable returns 409 INVALID_STATE.
        send(
            patch("/api/v1/admin/accounts/" + cand.accountId())
                .header("Authorization", "Bearer " + admin1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of("enabled", false, "expectedSessionEpoch", 1, "reasonCode", "POLICY_VIOLATION")
                    )
                )
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INVALID_STATE"));

        // Restore candidate with ACCESS_RESTORED -> 200, epoch 2.
        var restRes = json.readTree(
            send(
                patch("/api/v1/admin/accounts/" + cand.accountId())
                    .header("Authorization", "Bearer " + admin1.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of(
                                "enabled",
                                true,
                                "expectedSessionEpoch",
                                1,
                                "reasonCode",
                                "ACCESS_RESTORED"
                            )
                        )
                    )
            )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.sessionEpoch").value(2))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        ownedAuditIds.add(UUID.fromString(restRes.required("auditId").asText()));

        // Redacted audit endpoint returns opaque targetToken, filters cleanly, and rejects empty/reversed/extreme intervals (H-4, M-3).
        String nowPlus = Instant.now().plusSeconds(60).toString();
        var auditPage = json.readTree(
            send(
                get(
                    "/api/v1/admin/audit-events?action=ACCOUNT_DISABLED&from=" + beforeMod + "&to=" + nowPlus
                ).header("Authorization", "Bearer " + admin1.token())
            )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        assertThat(auditPage.toString())
            .contains(disAuditId.toString())
            .doesNotContain(cand.accountId().toString());
        String opaqueTarget = auditPage.required("items").get(0).required("targetToken").asText();
        send(
            get("/api/v1/admin/audit-events?targetToken=" + opaqueTarget).header(
                "Authorization",
                "Bearer " + admin1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(2));

        // Reversed, empty (from == to), overflowing, and blank timestamps all yield 422 INVALID_VALUE (H-4).
        for (String qs : List.of(
            "from=" + nowPlus + "&to=" + beforeMod,
            "from=" + beforeMod + "&to=" + beforeMod,
            "from=%2B1000000000-01-01T00:00:00Z",
            "from=999999-01-01T00:00:00Z",
            "from="
        )) {
            send(get("/api/v1/admin/audit-events?" + qs).header("Authorization", "Bearer " + admin1.token()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("INVALID_VALUE"));
        }

        // Concurrent HTTP last-admin disable race: exactly one succeeds (200) and the loser fails (401 after being disabled or 409 last-admin) (C-2).
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<MvcResult> disableAdm2 = () -> {
                barrier.await(5, TimeUnit.SECONDS);
                return send(
                    patch("/api/v1/admin/accounts/" + admin2.accountId())
                        .header("Authorization", "Bearer " + admin1.token())
                        .contentType("application/json")
                        .content(
                            json.writeValueAsBytes(
                                Map.of(
                                    "enabled",
                                    false,
                                    "expectedSessionEpoch",
                                    0,
                                    "reasonCode",
                                    "POLICY_VIOLATION"
                                )
                            )
                        )
                ).andReturn();
            };
            Callable<MvcResult> disableAdm1 = () -> {
                barrier.await(5, TimeUnit.SECONDS);
                return send(
                    patch("/api/v1/admin/accounts/" + admin1.accountId())
                        .header("Authorization", "Bearer " + admin2.token())
                        .contentType("application/json")
                        .content(
                            json.writeValueAsBytes(
                                Map.of(
                                    "enabled",
                                    false,
                                    "expectedSessionEpoch",
                                    0,
                                    "reasonCode",
                                    "POLICY_VIOLATION"
                                )
                            )
                        )
                ).andReturn();
            };
            var f1 = pool.submit(disableAdm2);
            var f2 = pool.submit(disableAdm1);
            var r1 = f1.get(15, TimeUnit.SECONDS);
            var r2 = f2.get(15, TimeUnit.SECONDS);
            int wins = 0;
            for (var r : List.of(r1, r2)) {
                if (r.getResponse().getStatus() == 200) {
                    wins++;
                    ownedAuditIds.add(
                        UUID.fromString(
                            json
                                .readTree(r.getResponse().getContentAsByteArray())
                                .required("auditId")
                                .asText()
                        )
                    );
                } else {
                    assertThat(r.getResponse().getStatus()).isIn(401, 409);
                }
            }
            assertThat(wins).isOne();
            assertThat(
                db.queryForObject(
                    "SELECT count(*) FROM account WHERE role = 'ADMIN' AND enabled",
                    Integer.class
                )
            ).isOne();
        }

        // Verify surviving admin trying to self-disable (last enabled admin) returns 409 INVALID_STATE.
        var survivor = db.queryForObject(
                "SELECT enabled FROM account WHERE id = ?",
                Boolean.class,
                admin1.accountId()
            )
            ? admin1
            : admin2;
        var loser = survivor == admin1 ? admin2 : admin1;
        send(
            patch("/api/v1/admin/accounts/" + survivor.accountId())
                .header("Authorization", "Bearer " + survivor.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of("enabled", false, "expectedSessionEpoch", 0, "reasonCode", "POLICY_VIOLATION")
                    )
                )
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INVALID_STATE"));

        // Revoked/disabled admin principal rejected under lock with 401 UNAUTHENTICATED even if bypassing HTTP filter (C-2).
        var rollbackTarget = createAndSignIn("cand-rollback", "CANDIDATE");
        var disabledAdminPrincipal = new AuthenticatedPrincipal(
            new ActorView(loser.accountId(), ActorRole.ADMIN),
            loser.sessionId(),
            0L
        );
        assertThatThrownBy(() ->
            administrationService.moderateAccount(
                disabledAdminPrincipal,
                rollbackTarget.accountId(),
                false,
                0L,
                "POLICY_VIOLATION",
                UUID.randomUUID()
            )
        ).isInstanceOfSatisfying(com.talentgraph.ai.shared.api.ApiException.class, e ->
            assertThat(e.code()).isEqualTo(com.talentgraph.ai.shared.api.ApiErrorCode.UNAUTHENTICATED)
        );

        // Audit insert failure with live surviving admin session atomically rolls back account enabled flag and session_epoch.
        var liveAdminPrincipal = new AuthenticatedPrincipal(
            new ActorView(survivor.accountId(), ActorRole.ADMIN),
            survivor.sessionId(),
            0L
        );
        assertThatThrownBy(() ->
            administrationService.moderateAccount(
                liveAdminPrincipal,
                rollbackTarget.accountId(),
                false,
                0L,
                "POLICY_VIOLATION",
                null
            )
        ).isInstanceOf(RuntimeException.class);
        assertThat(
            db.queryForObject(
                "SELECT enabled FROM account WHERE id = ?",
                Boolean.class,
                rollbackTarget.accountId()
            )
        ).isTrue();
        assertThat(
            db.queryForObject(
                "SELECT session_epoch FROM account WHERE id = ?",
                Long.class,
                rollbackTarget.accountId()
            )
        ).isZero();
    }
}
