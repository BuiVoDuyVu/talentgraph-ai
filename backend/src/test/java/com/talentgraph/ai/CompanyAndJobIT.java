package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.administration.AdministrationService;
import com.talentgraph.ai.administration.AuditTrailService;
import com.talentgraph.ai.identity.ActorRole;
import com.talentgraph.ai.identity.ActorView;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@Tag("postgres-it")
@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
class CompanyAndJobIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate db;

    @Autowired
    AdminPopulationGuard adminGuard;

    @Autowired
    AdministrationService administrationService;

    @Autowired
    AuditTrailService auditTrail;

    @Autowired
    ObjectMapper json;

    @Autowired
    Flyway flyway;

    private final String prefix = "it19-" + UUID.randomUUID() + "-";
    private final String fixturePass = "TG19#" + UUID.randomUUID();
    private final Queue<UUID> ownedAuditIds = new ConcurrentLinkedQueue<>();
    private final Queue<UUID> ownedCompanyIds = new ConcurrentLinkedQueue<>();
    private static final String ORIGIN = "http://localhost:5173";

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
        for (UUID companyId : ownedCompanyIds) {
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

    private Map<String, Object> jobBody(String title, UUID skillId, String location) {
        return Map.of(
            "title",
            title,
            "description",
            "Build explainable recruitment search services in Java 21.\nPostgreSQL FTS + pgvector.",
            "requirementsText",
            "Strong SQL, Spring Boot.\nREST API design.",
            "requirements",
            List.of(
                Map.of(
                    "canonicalSkillId",
                    skillId.toString(),
                    "taxonomyVersion",
                    "v1",
                    "priority",
                    "REQUIRED",
                    "minimumLevel",
                    "INTERMEDIATE"
                )
            ),
            "location",
            location,
            "employmentType",
            "INTERN",
            "experienceBand",
            "ENTRY"
        );
    }

    private static List<Map<String, String>> requirementsWithTaxonomyAlias(UUID skillId, String alias) {
        return List.of(
            Map.of("canonicalSkillId", skillId.toString(), "taxonomyVersion", "v1", "priority", "REQUIRED"),
            Map.of("canonicalSkillId", skillId.toString(), "taxonomyVersion", alias, "priority", "PREFERRED")
        );
    }

    private void assertTaxonomyVersionRejected(
        MockHttpServletRequestBuilder request,
        String token,
        Map<String, Object> body
    ) throws Exception {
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
    void companyMembershipJobClearancePublishEditBrowseAndClosureLifecycle() throws Exception {
        var rec1 = createAndSignIn("rec1", "RECRUITER");
        var rec2 = createAndSignIn("rec2", "RECRUITER");
        var cand = createAndSignIn("cand1", "CANDIDATE");
        var admin = createAndSignIn("adm1", "ADMIN");

        // Role enforcement (A1): candidate & admin denied on recruiter routes; recruiter & candidate denied on admin routes.
        send(
            post("/api/v1/companies")
                .header("Authorization", "Bearer " + cand.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("name", "Denied Co", "description", "Synthetic")))
        )
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));
        send(
            post("/api/v1/companies")
                .header("Authorization", "Bearer " + admin.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("name", "Denied Co", "description", "Synthetic")))
        )
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));
        send(get("/api/v1/admin/moderation/companies").header("Authorization", "Bearer " + rec1.token()))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));

        // Unknown body field or unknown query parameter on write rejected with 400 (TG19-L-3).
        send(
            post("/api/v1/companies?role=ADMIN")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("name", "Bad Co", "description", "Desc")))
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));
        send(
            post("/api/v1/companies")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "companyId",
                            UUID.randomUUID().toString(),
                            "name",
                            "Bad Co",
                            "description",
                            "Desc"
                        )
                    )
                )
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));

        // Recruiter 1 creates fictional company (multiline description allowed, TG19-M-2) + active membership atomically.
        var compJson = json.readTree(
            send(
                post("/api/v1/companies")
                    .header("Authorization", "Bearer " + rec1.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of("name", "Synthetic Labs VN", "description", "Line 1\nLine 2")
                        )
                    )
            )
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.revision").value(0))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID companyId = UUID.fromString(compJson.required("companyId").asText());
        ownedCompanyIds.add(companyId);

        // Public company lookup returns CompanyPublic; GET /me/companies lists it only for rec1.
        send(get("/api/v1/companies/" + companyId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("Synthetic Labs VN"))
            .andExpect(jsonPath("$.revision").doesNotExist());
        send(get("/api/v1/me/companies").header("Authorization", "Bearer " + rec1.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].companyId").value(companyId.toString()));
        send(get("/api/v1/me/companies").header("Authorization", "Bearer " + rec2.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(0));

        // Foreign recruiter gets 404 (A1) even with stale revision on PATCH.
        send(
            patch("/api/v1/companies/" + companyId)
                .header("Authorization", "Bearer " + rec2.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 99, "name", "Hijack")))
        )
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));

        // Owner PATCH with stale revision -> 409; unchanged -> 422; valid -> 200 rev 1.
        send(
            patch("/api/v1/companies/" + companyId)
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 5, "name", "Updated")))
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("REVISION_CONFLICT"));
        send(
            patch("/api/v1/companies/" + companyId)
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 0, "name", "Synthetic Labs VN")))
        ).andExpect(status().isUnprocessableEntity());
        send(
            patch("/api/v1/companies/" + companyId)
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(Map.of("expectedRevision", 0, "name", "Synthetic Labs Saigon"))
                )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.revision").value(1));

        // Duplicate (canonicalSkillId, taxonomyVersion) requirement rejected with 422 (TG19-M-1).
        UUID javaSkill = UUID.randomUUID();
        UUID sqlSkill = UUID.randomUUID();
        var dupReqBody = new HashMap<>(jobBody("Dup Skill Job", javaSkill, "Ho Chi Minh City"));
        dupReqBody.put(
            "requirements",
            List.of(
                Map.of(
                    "canonicalSkillId",
                    javaSkill.toString(),
                    "taxonomyVersion",
                    "v1",
                    "priority",
                    "REQUIRED"
                ),
                Map.of(
                    "canonicalSkillId",
                    javaSkill.toString(),
                    "taxonomyVersion",
                    "v1",
                    "priority",
                    "PREFERRED"
                )
            )
        );
        send(
            post("/api/v1/companies/" + companyId + "/jobs")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(dupReqBody))
        )
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.fieldErrors[0].field").value("requirements"));

        var malformedCreate = new HashMap<>(jobBody("Invalid Taxonomy Job", javaSkill, "Ho Chi Minh City"));
        malformedCreate.put("requirements", requirementsWithTaxonomyAlias(javaSkill, "v\u200B1"));
        assertTaxonomyVersionRejected(
            post("/api/v1/companies/" + companyId + "/jobs"),
            rec1.token(),
            malformedCreate
        );

        // Control char \u0007 rejected in multiline description (TG19-M-2).
        var ctrlBody = new HashMap<>(jobBody("Ctrl Job", javaSkill, "Ho Chi Minh City"));
        ctrlBody.put("description", "Bad\u0007control");
        send(
            post("/api/v1/companies/" + companyId + "/jobs")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(ctrlBody))
        ).andExpect(status().isUnprocessableEntity());

        // Create draft job with multiline description/requirementsText and structured skill.
        var job1 = json.readTree(
            send(
                post("/api/v1/companies/" + companyId + "/jobs")
                    .header("Authorization", "Bearer " + rec1.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            jobBody("Java Backend Intern " + prefix, javaSkill, "Ho Chi Minh City")
                        )
                    )
            )
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("DRAFT"))
                .andExpect(jsonPath("$.rowRevision").value(0))
                .andExpect(jsonPath("$.contentRevision").value(1))
                .andExpect(jsonPath("$.clearedContentRevision").value(nullValue()))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID job1Id = UUID.fromString(job1.required("jobId").asText());

        // Foreign recruiter gets 404 on job routes even with stale revision (A1) and leaves DB unchanged.
        var foreignEdit = new HashMap<>(jobBody("Hijack", javaSkill, "HCMC"));
        foreignEdit.put("expectedRevision", 99);
        send(
            put("/api/v1/companies/" + companyId + "/jobs/" + job1Id)
                .header("Authorization", "Bearer " + rec2.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(foreignEdit))
        )
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
        assertThat(db.queryForObject("SELECT title FROM job WHERE id = ?", String.class, job1Id)).isEqualTo(
            "Java Backend Intern " + prefix
        );
        send(
            get("/api/v1/companies/" + companyId + "/jobs/" + job1Id).header(
                "Authorization",
                "Bearer " + rec2.token()
            )
        )
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));

        // Uncleared draft cannot be published (409 INVALID_STATE) and is invisible publicly (404).
        send(
            post("/api/v1/companies/" + companyId + "/jobs/" + job1Id + "/publish")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 0)))
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INVALID_STATE"));
        send(get("/api/v1/jobs/" + job1Id)).andExpect(status().isNotFound());

        // Admin clears contentRevision 1 (rowRevision 0 -> 1); double clearance -> 409 INVALID_STATE.
        var clear1 = json.readTree(
            send(
                post("/api/v1/admin/jobs/" + job1Id + "/clearance")
                    .header("Authorization", "Bearer " + admin.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of(
                                "expectedRevision",
                                0,
                                "contentRevision",
                                1,
                                "reasonCode",
                                "CONTENT_REVIEW_CLEARED"
                            )
                        )
                    )
            )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rowRevision").value(1))
                .andExpect(jsonPath("$.clearedContentRevision").value(1))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        ownedAuditIds.add(UUID.fromString(clear1.required("auditId").asText()));
        send(
            post("/api/v1/admin/jobs/" + job1Id + "/clearance")
                .header("Authorization", "Bearer " + admin.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "expectedRevision",
                            1,
                            "contentRevision",
                            1,
                            "reasonCode",
                            "CONTENT_REVIEW_CLEARED"
                        )
                    )
                )
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INVALID_STATE"));

        // Recruiter edits draft after clearance -> contentRevision 2, rowRevision 2, clearedContentRevision null!
        var editBody = new HashMap<>(
            jobBody("Java 21 Search Intern " + prefix, javaSkill, "Ho Chi Minh City")
        );
        editBody.put("expectedRevision", 1);
        var malformedEdit = new HashMap<>(editBody);
        malformedEdit.put("requirements", requirementsWithTaxonomyAlias(javaSkill, " v1"));
        assertTaxonomyVersionRejected(
            put("/api/v1/companies/" + companyId + "/jobs/" + job1Id),
            rec1.token(),
            malformedEdit
        );
        send(
            put("/api/v1/companies/" + companyId + "/jobs/" + job1Id)
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(editBody))
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.rowRevision").value(2))
            .andExpect(jsonPath("$.contentRevision").value(2))
            .andExpect(jsonPath("$.clearedContentRevision").value(nullValue()));

        // Admin clears contentRevision 2 (rowRevision 2 -> 3), recruiter publishes (rowRevision 3 -> 4).
        var clear2 = json.readTree(
            send(
                post("/api/v1/admin/jobs/" + job1Id + "/clearance")
                    .header("Authorization", "Bearer " + admin.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of(
                                "expectedRevision",
                                2,
                                "contentRevision",
                                2,
                                "reasonCode",
                                "CONTENT_REVIEW_CLEARED"
                            )
                        )
                    )
            )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        ownedAuditIds.add(UUID.fromString(clear2.required("auditId").asText()));

        var pub1 = json.readTree(
            send(
                post("/api/v1/companies/" + companyId + "/jobs/" + job1Id + "/publish")
                    .header("Authorization", "Bearer " + rec1.token())
                    .contentType("application/json")
                    .content(json.writeValueAsBytes(Map.of("expectedRevision", 3)))
            )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("PUBLISHED"))
                .andExpect(jsonPath("$.rowRevision").value(4))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        Instant firstPublishedAt = Instant.parse(pub1.required("publishedAt").asText());

        // Attach synthetic embedding row to verify cascade/invalidation on edit & stale source_revision exclusion (TG19-H-1, TG19-M-6).
        UUID docId1 = db.queryForObject(
            "SELECT id FROM search_document WHERE job_id = ?",
            UUID.class,
            job1Id
        );
        String hash1 = db.queryForObject(
            "SELECT content_hash FROM search_document WHERE id = ?",
            String.class,
            docId1
        );
        db.update(
            "INSERT INTO embedding(document_id, model_version, content_hash, vec, dimensions) VALUES (?, 'mock-v1', ?, '[1,0]', 2)",
            docId1,
            hash1
        );

        // Public GET /jobs with properly encoded location, skills, keyword, and mode rejection.
        send(get("/api/v1/jobs?mode=HYBRID"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));
        send(
            get("/api/v1/jobs")
                .queryParam("query", prefix)
                .queryParam("skills", javaSkill.toString())
                .queryParam("experienceBand", "ENTRY")
                .queryParam("employmentType", "INTERN")
                .queryParam("location", "Ho Chi Minh")
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].jobId").value(job1Id.toString()));
        send(get("/api/v1/jobs").queryParam("query", prefix).queryParam("skills", sqlSkill.toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(0));

        // Stale search_document.source_revision excluded immediately on public browse (TG19-H-1).
        db.update("UPDATE search_document SET source_revision = 1 WHERE id = ?", docId1);
        send(get("/api/v1/jobs").queryParam("query", prefix))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(0));
        db.update("UPDATE search_document SET source_revision = 2 WHERE id = ?", docId1);

        // Publish a second job to verify publishedAt DESC, id DESC tuple keyset pagination + invalid cursors across routes.
        var job2 = json.readTree(
            send(
                post("/api/v1/companies/" + companyId + "/jobs")
                    .header("Authorization", "Bearer " + rec1.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(jobBody("Second Java Intern " + prefix, javaSkill, "Da Nang"))
                    )
            )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID job2Id = UUID.fromString(job2.required("jobId").asText());
        var cJob2 = json.readTree(
            send(
                post("/api/v1/admin/jobs/" + job2Id + "/clearance")
                    .header("Authorization", "Bearer " + admin.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of(
                                "expectedRevision",
                                0,
                                "contentRevision",
                                1,
                                "reasonCode",
                                "CONTENT_REVIEW_CLEARED"
                            )
                        )
                    )
            )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        ownedAuditIds.add(UUID.fromString(cJob2.required("auditId").asText()));
        send(
            post("/api/v1/companies/" + companyId + "/jobs/" + job2Id + "/publish")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 1)))
        ).andExpect(status().isOk());

        var browseP1 = json.readTree(
            send(get("/api/v1/jobs").queryParam("query", prefix).queryParam("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].jobId").value(job2Id.toString()))
                .andExpect(jsonPath("$.page.hasMore").value(true))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        String browseCursor = browseP1.required("page").required("nextCursor").asText();
        send(
            get("/api/v1/jobs")
                .queryParam("query", prefix)
                .queryParam("limit", "1")
                .queryParam("cursor", browseCursor)
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].jobId").value(job1Id.toString()))
            .andExpect(jsonPath("$.page.hasMore").value(false));

        // Cursor filter/route/tamper rejection across all 5 paginated routes (TG19-M-6).
        send(get("/api/v1/jobs").queryParam("query", "different").queryParam("cursor", browseCursor))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_CURSOR"));
        send(
            get("/api/v1/me/companies")
                .header("Authorization", "Bearer " + rec1.token())
                .queryParam("cursor", browseCursor)
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_CURSOR"));
        send(
            get("/api/v1/companies/" + companyId + "/jobs")
                .header("Authorization", "Bearer " + rec1.token())
                .queryParam("cursor", browseCursor)
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_CURSOR"));
        send(
            get("/api/v1/admin/moderation/companies")
                .header("Authorization", "Bearer " + admin.token())
                .queryParam("cursor", browseCursor)
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_CURSOR"));
        send(
            get("/api/v1/admin/moderation/jobs")
                .header("Authorization", "Bearer " + admin.token())
                .queryParam("cursor", browseCursor)
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_CURSOR"));

        // Editing a PUBLISHED job returns it to DRAFT, cascades embedding + search_document delete, hides publicly.
        var editPubBody = new HashMap<>(
            jobBody("Java 21 Search Intern v3 " + prefix, javaSkill, "Ho Chi Minh City")
        );
        editPubBody.put("expectedRevision", 4);
        send(
            put("/api/v1/companies/" + companyId + "/jobs/" + job1Id)
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(editPubBody))
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("DRAFT"))
            .andExpect(jsonPath("$.clearedContentRevision").value(nullValue()));
        assertThat(
            db.queryForObject("SELECT count(*) FROM search_document WHERE job_id = ?", Integer.class, job1Id)
        ).isZero();
        assertThat(
            db.queryForObject("SELECT count(*) FROM embedding WHERE document_id = ?", Integer.class, docId1)
        ).isZero();

        // Re-clear + republish yields fresh publishedAt >= firstPublishedAt.
        var clear3 = json.readTree(
            send(
                post("/api/v1/admin/jobs/" + job1Id + "/clearance")
                    .header("Authorization", "Bearer " + admin.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of(
                                "expectedRevision",
                                5,
                                "contentRevision",
                                3,
                                "reasonCode",
                                "CONTENT_REVIEW_CLEARED"
                            )
                        )
                    )
            )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        ownedAuditIds.add(UUID.fromString(clear3.required("auditId").asText()));
        var pub2 = json.readTree(
            send(
                post("/api/v1/companies/" + companyId + "/jobs/" + job1Id + "/publish")
                    .header("Authorization", "Bearer " + rec1.token())
                    .contentType("application/json")
                    .content(json.writeValueAsBytes(Map.of("expectedRevision", 6)))
            )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        assertThat(Instant.parse(pub2.required("publishedAt").asText())).isAfterOrEqualTo(firstPublishedAt);

        // Admin suppression hides immediately, clears approval, deletes search_document, and writes JOB_SUPPRESSED audit.
        var sup = json.readTree(
            send(
                post("/api/v1/admin/jobs/" + job1Id + "/suppression")
                    .header("Authorization", "Bearer " + admin.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of(
                                "expectedRevision",
                                7,
                                "contentRevision",
                                3,
                                "reasonCode",
                                "POLICY_VIOLATION"
                            )
                        )
                    )
            )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("DRAFT"))
                .andExpect(jsonPath("$.clearedContentRevision").value(nullValue()))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID supAuditId = UUID.fromString(sup.required("auditId").asText());
        ownedAuditIds.add(supAuditId);
        assertThat(
            db.queryForObject("SELECT count(*) FROM search_document WHERE job_id = ?", Integer.class, job1Id)
        ).isZero();

        // Disabling company hides public company, job2, search_document, blocks recruiter; re-enabling restores search_document.
        var compDis = json.readTree(
            send(
                patch("/api/v1/admin/companies/" + companyId)
                    .header("Authorization", "Bearer " + admin.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of("enabled", false, "expectedRevision", 1, "reasonCode", "POLICY_VIOLATION")
                        )
                    )
            )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID disAuditId = UUID.fromString(compDis.required("auditId").asText());
        ownedAuditIds.add(disAuditId);
        assertThat(
            db.queryForObject("SELECT count(*) FROM search_document WHERE job_id = ?", Integer.class, job2Id)
        ).isZero();
        send(get("/api/v1/companies/" + companyId)).andExpect(status().isNotFound());
        send(get("/api/v1/jobs/" + job2Id)).andExpect(status().isNotFound());
        send(
            get("/api/v1/companies/" + companyId + "/jobs").header("Authorization", "Bearer " + rec1.token())
        ).andExpect(status().isNotFound());
        // Same-state disable returns 409 INVALID_STATE.
        send(
            patch("/api/v1/admin/companies/" + companyId)
                .header("Authorization", "Bearer " + admin.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of("enabled", false, "expectedRevision", 2, "reasonCode", "POLICY_VIOLATION")
                    )
                )
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INVALID_STATE"));

        var compEn = json.readTree(
            send(
                patch("/api/v1/admin/companies/" + companyId)
                    .header("Authorization", "Bearer " + admin.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of("enabled", true, "expectedRevision", 2, "reasonCode", "ACCESS_RESTORED")
                        )
                    )
            )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        ownedAuditIds.add(UUID.fromString(compEn.required("auditId").asText()));
        assertThat(
            db.queryForObject("SELECT count(*) FROM search_document WHERE job_id = ?", Integer.class, job2Id)
        ).isOne();
        send(get("/api/v1/jobs").queryParam("query", prefix))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].jobId").value(job2Id.toString()));

        // Verify redacted audit events recorded for JOB_SUPPRESSED and COMPANY_DISABLED.
        String jobTargetToken = auditTrail.opaqueToken("JOB", job1Id);
        var supAuditPage = send(
            get("/api/v1/admin/audit-events?action=JOB_SUPPRESSED&targetToken=" + jobTargetToken).header(
                "Authorization",
                "Bearer " + admin.token()
            )
        )
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
        assertThat(supAuditPage).contains(supAuditId.toString()).doesNotContain(job1Id.toString());
        String companyTargetToken = auditTrail.opaqueToken("COMPANY", companyId);
        var disAuditPage = send(
            get(
                "/api/v1/admin/audit-events?action=COMPANY_DISABLED&targetToken=" + companyTargetToken
            ).header("Authorization", "Bearer " + admin.token())
        )
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
        assertThat(disAuditPage).contains(disAuditId.toString()).doesNotContain(companyId.toString());

        // Inactive membership immediately denies company reads and omits company from /me/companies (TG19-H-3, TG19-M-6).
        db.update(
            "UPDATE membership SET active = FALSE WHERE company_id = ? AND account_id = ?",
            companyId,
            rec1.accountId()
        );
        send(get("/api/v1/me/companies").header("Authorization", "Bearer " + rec1.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(0));
        send(
            get("/api/v1/companies/" + companyId + "/jobs/" + job2Id).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        ).andExpect(status().isNotFound());
        db.update(
            "UPDATE membership SET active = TRUE WHERE company_id = ? AND account_id = ?",
            companyId,
            rec1.accountId()
        );

        // Closing job2 is terminal.
        send(
            post("/api/v1/companies/" + companyId + "/jobs/" + job2Id + "/close")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 2)))
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("CLOSED"));
        assertThat(
            db.queryForObject("SELECT count(*) FROM search_document WHERE job_id = ?", Integer.class, job2Id)
        ).isZero();
        send(
            post("/api/v1/admin/jobs/" + job2Id + "/clearance")
                .header("Authorization", "Bearer " + admin.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "expectedRevision",
                            3,
                            "contentRevision",
                            1,
                            "reasonCode",
                            "CONTENT_REVIEW_CLEARED"
                        )
                    )
                )
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INVALID_STATE"));

        // Atomic audit rollback on company moderation failure + disabled-admin rejection under lock.
        var adminPrincipal = new AuthenticatedPrincipal(
            new ActorView(admin.accountId(), ActorRole.ADMIN),
            admin.sessionId(),
            0L
        );
        assertThatThrownBy(() ->
            administrationService.moderateCompany(
                adminPrincipal,
                companyId,
                false,
                3L,
                "POLICY_VIOLATION",
                null
            )
        ).isInstanceOf(RuntimeException.class);
        assertThat(
            db.queryForObject("SELECT enabled FROM company WHERE id = ?", Boolean.class, companyId)
        ).isTrue();
        var staleEpochAdmin = new AuthenticatedPrincipal(
            new ActorView(admin.accountId(), ActorRole.ADMIN),
            admin.sessionId(),
            99L
        );
        assertThatThrownBy(() ->
            administrationService.moderateCompany(
                staleEpochAdmin,
                companyId,
                false,
                3L,
                "POLICY_VIOLATION",
                UUID.randomUUID()
            )
        ).isInstanceOfSatisfying(ApiException.class, e ->
            assertThat(e.code()).isEqualTo(ApiErrorCode.UNAUTHENTICATED)
        );
    }

    @Test
    void concurrentPublishVersusSuppressionAndCompanyDisablementSerializeCleanly() throws Exception {
        var rec = createAndSignIn("rec-race", "RECRUITER");
        var admin = createAndSignIn("adm-race", "ADMIN");
        UUID skill = UUID.randomUUID();

        var compJson = json.readTree(
            send(
                post("/api/v1/companies")
                    .header("Authorization", "Bearer " + rec.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of("name", "Race Labs", "description", "Concurrency fixture")
                        )
                    )
            )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID companyId = UUID.fromString(compJson.required("companyId").asText());
        ownedCompanyIds.add(companyId);

        // Race 1: publishJob vs suppressJob on a cleared draft (both target rowRevision=1).
        var j1 = json.readTree(
            send(
                post("/api/v1/companies/" + companyId + "/jobs")
                    .header("Authorization", "Bearer " + rec.token())
                    .contentType("application/json")
                    .content(json.writeValueAsBytes(jobBody("Race Job 1", skill, "Da Nang")))
            )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID job1Id = UUID.fromString(j1.required("jobId").asText());
        var clr1 = json.readTree(
            send(
                post("/api/v1/admin/jobs/" + job1Id + "/clearance")
                    .header("Authorization", "Bearer " + admin.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of(
                                "expectedRevision",
                                0,
                                "contentRevision",
                                1,
                                "reasonCode",
                                "CONTENT_REVIEW_CLEARED"
                            )
                        )
                    )
            )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        ownedAuditIds.add(UUID.fromString(clr1.required("auditId").asText()));

        var barrier1 = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<MvcResult> pub = () -> {
                barrier1.await(5, TimeUnit.SECONDS);
                return send(
                    post("/api/v1/companies/" + companyId + "/jobs/" + job1Id + "/publish")
                        .header("Authorization", "Bearer " + rec.token())
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("expectedRevision", 1)))
                ).andReturn();
            };
            Callable<MvcResult> sup = () -> {
                barrier1.await(5, TimeUnit.SECONDS);
                return send(
                    post("/api/v1/admin/jobs/" + job1Id + "/suppression")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType("application/json")
                        .content(
                            json.writeValueAsBytes(
                                Map.of(
                                    "expectedRevision",
                                    1,
                                    "contentRevision",
                                    1,
                                    "reasonCode",
                                    "POLICY_VIOLATION"
                                )
                            )
                        )
                ).andReturn();
            };
            var fPub = pool.submit(pub);
            var fSup = pool.submit(sup);
            var rPub = fPub.get(15, TimeUnit.SECONDS);
            var rSup = fSup.get(15, TimeUnit.SECONDS);
            if (rSup.getResponse().getStatus() == 200) {
                ownedAuditIds.add(
                    UUID.fromString(
                        json.readTree(rSup.getResponse().getContentAsByteArray()).required("auditId").asText()
                    )
                );
            }
            assertThat(
                List.of(rPub.getResponse().getStatus(), rSup.getResponse().getStatus())
            ).containsExactlyInAnyOrder(200, 409);
            int docCount = db.queryForObject(
                "SELECT count(*) FROM search_document WHERE job_id = ?",
                Integer.class,
                job1Id
            );
            String state = db.queryForObject("SELECT state FROM job WHERE id = ?", String.class, job1Id);
            assertThat(docCount).isEqualTo("PUBLISHED".equals(state) ? 1 : 0);
        }

        // Race 2: publishJob vs toggleCompanyEnabled(false) on a fresh cleared draft (no deadlock; invisible afterward).
        var j2 = json.readTree(
            send(
                post("/api/v1/companies/" + companyId + "/jobs")
                    .header("Authorization", "Bearer " + rec.token())
                    .contentType("application/json")
                    .content(json.writeValueAsBytes(jobBody("Race Job 2", skill, "Ha Noi")))
            )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID job2Id = UUID.fromString(j2.required("jobId").asText());
        var clr2 = json.readTree(
            send(
                post("/api/v1/admin/jobs/" + job2Id + "/clearance")
                    .header("Authorization", "Bearer " + admin.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of(
                                "expectedRevision",
                                0,
                                "contentRevision",
                                1,
                                "reasonCode",
                                "CONTENT_REVIEW_CLEARED"
                            )
                        )
                    )
            )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        ownedAuditIds.add(UUID.fromString(clr2.required("auditId").asText()));

        var barrier2 = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<MvcResult> pub2 = () -> {
                barrier2.await(5, TimeUnit.SECONDS);
                return send(
                    post("/api/v1/companies/" + companyId + "/jobs/" + job2Id + "/publish")
                        .header("Authorization", "Bearer " + rec.token())
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("expectedRevision", 1)))
                ).andReturn();
            };
            Callable<MvcResult> dis = () -> {
                barrier2.await(5, TimeUnit.SECONDS);
                return send(
                    patch("/api/v1/admin/companies/" + companyId)
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType("application/json")
                        .content(
                            json.writeValueAsBytes(
                                Map.of(
                                    "enabled",
                                    false,
                                    "expectedRevision",
                                    0,
                                    "reasonCode",
                                    "POLICY_VIOLATION"
                                )
                            )
                        )
                ).andReturn();
            };
            var fPub2 = pool.submit(pub2);
            var fDis = pool.submit(dis);
            var rPub2 = fPub2.get(15, TimeUnit.SECONDS);
            var rDis = fDis.get(15, TimeUnit.SECONDS);
            assertThat(rDis.getResponse().getStatus()).isEqualTo(200);
            ownedAuditIds.add(
                UUID.fromString(
                    json.readTree(rDis.getResponse().getContentAsByteArray()).required("auditId").asText()
                )
            );
            assertThat(rPub2.getResponse().getStatus()).isIn(200, 404);
            // Regardless of which committed first, once company disablement commits, job2 is invisible publicly and has 0 search_document rows.
            assertThat(
                db.queryForObject(
                    "SELECT count(*) FROM search_document WHERE job_id = ?",
                    Integer.class,
                    job2Id
                )
            ).isZero();
            send(get("/api/v1/jobs/" + job2Id)).andExpect(status().isNotFound());
        }
    }
}
