package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.identity.AdminPopulationGuard;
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
class JobApplicationsIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate db;

    @Autowired
    AdminPopulationGuard adminGuard;

    @Autowired
    ObjectMapper json;

    @Autowired
    Flyway flyway;

    private final String prefix = "it20-" + UUID.randomUUID() + "-";
    private final String fixturePass = "TG20#" + UUID.randomUUID();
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
                """
                DELETE FROM stage_event WHERE application_id IN (
                    SELECT a.id FROM application a JOIN job j ON j.id = a.job_id WHERE j.company_id = ?)
                """,
                companyId
            );
            db.update(
                "DELETE FROM application WHERE job_id IN (SELECT id FROM job WHERE company_id = ?)",
                companyId
            );
            db.update(
                "DELETE FROM saved_job WHERE job_id IN (SELECT id FROM job WHERE company_id = ?)",
                companyId
            );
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

    private record ActorSession(UUID accountId, String token) {}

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
        return new ActorSession(id, token);
    }

    private void createProfile(ActorSession candidate, String headline) throws Exception {
        send(
            post("/api/v1/profile")
                .header("Authorization", "Bearer " + candidate.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("headline", headline, "syntheticFixture", false)))
        ).andExpect(status().isCreated());
    }

    private UUID createPublishedJob(ActorSession rec, ActorSession admin, UUID companyId, String title)
        throws Exception {
        var jobJson = json.readTree(
            send(
                post("/api/v1/companies/" + companyId + "/jobs")
                    .header("Authorization", "Bearer " + rec.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of(
                                "title",
                                title,
                                "description",
                                "Synthetic role description.",
                                "requirementsText",
                                "Java 21 and PostgreSQL.",
                                "requirements",
                                List.of(),
                                "location",
                                "Ho Chi Minh City",
                                "employmentType",
                                "INTERN",
                                "experienceBand",
                                "ENTRY"
                            )
                        )
                    )
            )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID jobId = UUID.fromString(jobJson.required("jobId").asText());
        var clr = json.readTree(
            send(
                post("/api/v1/admin/jobs/" + jobId + "/clearance")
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
        ownedAuditIds.add(UUID.fromString(clr.required("auditId").asText()));
        send(
            post("/api/v1/companies/" + companyId + "/jobs/" + jobId + "/publish")
                .header("Authorization", "Bearer " + rec.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 1)))
        ).andExpect(status().isOk());
        return jobId;
    }

    @Test
    void savedJobsIdempotentApplyReplayAfterClosureHistoryAndDashboard() throws Exception {
        var rec = createAndSignIn("rec", "RECRUITER");
        var admin = createAndSignIn("adm", "ADMIN");
        var noProfileCand = createAndSignIn("cand-noprof", "CANDIDATE");
        var cand1 = createAndSignIn("cand1", "CANDIDATE");
        var cand2 = createAndSignIn("cand2", "CANDIDATE");
        createProfile(cand1, "Candidate One");
        createProfile(cand2, "Candidate Two");

        var compJson = json.readTree(
            send(
                post("/api/v1/companies")
                    .header("Authorization", "Bearer " + rec.token())
                    .contentType("application/json")
                    .content(json.writeValueAsBytes(Map.of("name", "Apply Labs", "description", "Synthetic")))
            )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID companyId = UUID.fromString(compJson.required("companyId").asText());
        ownedCompanyIds.add(companyId);

        // Draft job is invisible for saving/applying.
        var draftJob = json.readTree(
            send(
                post("/api/v1/companies/" + companyId + "/jobs")
                    .header("Authorization", "Bearer " + rec.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of(
                                "title",
                                "Draft Only",
                                "description",
                                "D",
                                "requirementsText",
                                "R",
                                "requirements",
                                List.of(),
                                "location",
                                "HCMC",
                                "employmentType",
                                "INTERN",
                                "experienceBand",
                                "ENTRY"
                            )
                        )
                    )
            )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID draftJobId = UUID.fromString(draftJob.required("jobId").asText());

        UUID job1Id = createPublishedJob(rec, admin, companyId, "Published Role 1");
        UUID job2Id = createPublishedJob(rec, admin, companyId, "Published Role 2");

        // Role & Self guard ordering (A1: 403 for recruiter, 409 INVALID_STATE for candidate without profile).
        send(get("/api/v1/saved-jobs").header("Authorization", "Bearer " + rec.token()))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));
        send(put("/api/v1/saved-jobs/" + job1Id).header("Authorization", "Bearer " + noProfileCand.token()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INVALID_STATE"));
        send(
            post("/api/v1/jobs/" + job1Id + "/applications")
                .header("Authorization", "Bearer " + noProfileCand.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INVALID_STATE"));

        // Save draft job -> 404; save visible published job twice -> 204 both times; list shows it.
        send(
            put("/api/v1/saved-jobs/" + draftJobId).header("Authorization", "Bearer " + cand1.token())
        ).andExpect(status().isNotFound());
        send(
            put("/api/v1/saved-jobs/" + job1Id).header("Authorization", "Bearer " + cand1.token())
        ).andExpect(status().isNoContent());
        send(
            put("/api/v1/saved-jobs/" + job1Id).header("Authorization", "Bearer " + cand1.token())
        ).andExpect(status().isNoContent());
        send(
            put("/api/v1/saved-jobs/" + job2Id).header("Authorization", "Bearer " + cand1.token())
        ).andExpect(status().isNoContent());
        send(get("/api/v1/saved-jobs").header("Authorization", "Bearer " + cand1.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(2));

        // Unsave returns 204 idempotently even for non-existent jobId without cross-owner lookup.
        send(
            delete("/api/v1/saved-jobs/" + job2Id).header("Authorization", "Bearer " + cand1.token())
        ).andExpect(status().isNoContent());
        send(
            delete("/api/v1/saved-jobs/" + job2Id).header("Authorization", "Bearer " + cand1.token())
        ).andExpect(status().isNoContent());
        send(
            delete("/api/v1/saved-jobs/" + UUID.randomUUID()).header(
                "Authorization",
                "Bearer " + cand1.token()
            )
        ).andExpect(status().isNoContent());
        send(get("/api/v1/saved-jobs").header("Authorization", "Bearer " + cand1.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1));

        // Application validation: missing/bad Idempotency-Key -> 400; stale contentRevision -> 409 REVISION_CONFLICT.
        send(
            post("/api/v1/jobs/" + job1Id + "/applications")
                .header("Authorization", "Bearer " + cand1.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));
        send(
            post("/api/v1/jobs/" + job1Id + "/applications")
                .header("Authorization", "Bearer " + cand1.token())
                .header("Idempotency-Key", "not-a-uuid")
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));
        send(
            post("/api/v1/jobs/" + job1Id + "/applications")
                .header("Authorization", "Bearer " + cand1.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("contentRevision", 9)))
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("REVISION_CONFLICT"));

        // First application commit -> 201 Created, revision 1, SUBMITTED, initial stage_event, no digest returned.
        UUID key1 = UUID.randomUUID();
        var app1Body = send(
            post("/api/v1/jobs/" + job1Id + "/applications")
                .header("Authorization", "Bearer " + cand1.token())
                .header("Idempotency-Key", key1.toString())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
        )
            .andExpect(status().isCreated())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.jobId").value(job1Id.toString()))
            .andExpect(jsonPath("$.stage").value("SUBMITTED"))
            .andExpect(jsonPath("$.revision").value(1))
            .andExpect(jsonPath("$.subjectRevoked").value(false))
            .andExpect(jsonPath("$.submissionIntentDigest").doesNotExist())
            .andExpect(jsonPath("$.history.length()").value(1))
            .andExpect(jsonPath("$.history[0].revision").value(1))
            .andExpect(jsonPath("$.history[0].priorStage").value(nullValue()))
            .andExpect(jsonPath("$.history[0].stage").value("SUBMITTED"))
            .andExpect(jsonPath("$.history[0].actorKind").value("CANDIDATE"))
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
        UUID app1Id = UUID.fromString(json.readTree(app1Body).required("applicationId").asText());

        // Exact replay (even uppercase Idempotency-Key) returns 200 OK with the SAME applicationId.
        send(
            post("/api/v1/jobs/" + job1Id + "/applications")
                .header("Authorization", "Bearer " + cand1.token())
                .header("Idempotency-Key", key1.toString().toUpperCase(Locale.ROOT))
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.applicationId").value(app1Id.toString()));

        // Changed intent (different key OR different contentRevision) -> 409 INTENT_CONFLICT, still only 1 row.
        send(
            post("/api/v1/jobs/" + job1Id + "/applications")
                .header("Authorization", "Bearer " + cand1.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INTENT_CONFLICT"));
        send(
            post("/api/v1/jobs/" + job1Id + "/applications")
                .header("Authorization", "Bearer " + cand1.token())
                .header("Idempotency-Key", key1.toString())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("contentRevision", 2)))
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INTENT_CONFLICT"));

        // Close job1: disappears from saved-jobs, blocks new applicant cand2 (404), YET cand1 exact replay returns 200!
        send(
            post("/api/v1/companies/" + companyId + "/jobs/" + job1Id + "/close")
                .header("Authorization", "Bearer " + rec.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 2)))
        ).andExpect(status().isOk());
        send(get("/api/v1/saved-jobs").header("Authorization", "Bearer " + cand1.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(0));
        send(
            post("/api/v1/jobs/" + job1Id + "/applications")
                .header("Authorization", "Bearer " + cand2.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
        ).andExpect(status().isNotFound());
        send(
            post("/api/v1/jobs/" + job1Id + "/applications")
                .header("Authorization", "Bearer " + cand1.token())
                .header("Idempotency-Key", key1.toString())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.applicationId").value(app1Id.toString()));

        // Cand1 applies to job2 as well to test submittedAt DESC, id DESC pagination, stage filter, foreign 404, and dashboard counts.
        var app2Body = send(
            post("/api/v1/jobs/" + job2Id + "/applications")
                .header("Authorization", "Bearer " + cand1.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
        )
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
        UUID app2Id = UUID.fromString(json.readTree(app2Body).required("applicationId").asText());

        var appsPage1 = json.readTree(
            send(
                get("/api/v1/me/applications?limit=1&stage=SUBMITTED").header(
                    "Authorization",
                    "Bearer " + cand1.token()
                )
            )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].applicationId").value(app2Id.toString()))
                .andExpect(jsonPath("$.page.hasMore").value(true))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        String appCursor = appsPage1.required("page").required("nextCursor").asText();
        send(
            get("/api/v1/me/applications?limit=1&stage=SUBMITTED&cursor=" + appCursor).header(
                "Authorization",
                "Bearer " + cand1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].applicationId").value(app1Id.toString()))
            .andExpect(jsonPath("$.page.hasMore").value(false));

        // Cross-candidate cursor -> 400 INVALID_CURSOR; invalid stage -> 422; foreign application -> 404.
        send(
            get("/api/v1/me/applications?limit=1&stage=SUBMITTED&cursor=" + appCursor).header(
                "Authorization",
                "Bearer " + cand2.token()
            )
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_CURSOR"));
        send(get("/api/v1/me/applications?stage=BOGUS").header("Authorization", "Bearer " + cand1.token()))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.errorCode").value("INVALID_VALUE"));
        send(get("/api/v1/me/applications/" + app1Id).header("Authorization", "Bearer " + cand2.token()))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
        send(get("/api/v1/me/applications/" + app1Id).header("Authorization", "Bearer " + cand1.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.applicationId").value(app1Id.toString()));

        // Dashboard counts strictly scoped per candidate.
        send(get("/api/v1/me/dashboard").header("Authorization", "Bearer " + cand1.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.submitted").value(2))
            .andExpect(jsonPath("$.inReview").value(0))
            .andExpect(jsonPath("$.offered").value(0))
            .andExpect(jsonPath("$.rejected").value(0));
        send(get("/api/v1/me/dashboard").header("Authorization", "Bearer " + cand2.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.submitted").value(0));
    }

    @Test
    void bodylessRejectionVisibilityModerationPaginationAndPurgeRecreationBoundaries() throws Exception {
        var rec = createAndSignIn("rec-edge", "RECRUITER");
        var admin = createAndSignIn("adm-edge", "ADMIN");
        var cand1 = createAndSignIn("cand-edge1", "CANDIDATE");
        var cand2 = createAndSignIn("cand-edge2", "CANDIDATE");
        createProfile(cand1, "Edge Candidate 1");
        createProfile(cand2, "Edge Candidate 2");

        var compJson = json.readTree(
            send(
                post("/api/v1/companies")
                    .header("Authorization", "Bearer " + rec.token())
                    .contentType("application/json")
                    .content(json.writeValueAsBytes(Map.of("name", "Edge Co", "description", "Synthetic")))
            )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID companyId = UUID.fromString(compJson.required("companyId").asText());
        ownedCompanyIds.add(companyId);

        // Create a draft job + two published jobs.
        var draftJson = json.readTree(
            send(
                post("/api/v1/companies/" + companyId + "/jobs")
                    .header("Authorization", "Bearer " + rec.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of(
                                "title",
                                "Draft Edge",
                                "description",
                                "D",
                                "requirementsText",
                                "R",
                                "requirements",
                                List.of(),
                                "location",
                                "HCMC",
                                "employmentType",
                                "INTERN",
                                "experienceBand",
                                "ENTRY"
                            )
                        )
                    )
            )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID draftJobId = UUID.fromString(draftJson.required("jobId").asText());
        UUID jobA = createPublishedJob(rec, admin, companyId, "Visible Job A");
        UUID jobB = createPublishedJob(rec, admin, companyId, "Visible Job B");

        // Bodyless endpoints PUT/DELETE /saved-jobs/{jobId} reject unexpected request bodies with 400 INVALID_REQUEST.
        send(
            put("/api/v1/saved-jobs/" + jobA)
                .header("Authorization", "Bearer " + cand1.token())
                .contentType("application/json")
                .content("{\"role\":\"ADMIN\"}")
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));
        send(
            delete("/api/v1/saved-jobs/" + jobA)
                .header("Authorization", "Bearer " + cand1.token())
                .contentType("application/json")
                .content("{\"role\":\"ADMIN\"}")
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));

        // Stale contentRevision on draft job returns 404 (not 409 REVISION_CONFLICT).
        send(
            post("/api/v1/jobs/" + draftJobId + "/applications")
                .header("Authorization", "Bearer " + cand1.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("contentRevision", 99)))
        )
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));

        // Save both published jobs; verify GET /saved-jobs pagination and cross-candidate INVALID_CURSOR.
        send(put("/api/v1/saved-jobs/" + jobA).header("Authorization", "Bearer " + cand1.token())).andExpect(
            status().isNoContent()
        );
        send(put("/api/v1/saved-jobs/" + jobB).header("Authorization", "Bearer " + cand1.token())).andExpect(
            status().isNoContent()
        );
        var savedPage1 = json.readTree(
            send(get("/api/v1/saved-jobs?limit=1").header("Authorization", "Bearer " + cand1.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.page.hasMore").value(true))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        String savedCursor = savedPage1.required("page").required("nextCursor").asText();
        send(
            get("/api/v1/saved-jobs?limit=1&cursor=" + savedCursor).header(
                "Authorization",
                "Bearer " + cand1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.page.hasMore").value(false));
        send(
            get("/api/v1/saved-jobs?limit=1&cursor=" + savedCursor).header(
                "Authorization",
                "Bearer " + cand2.token()
            )
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_CURSOR"));

        // Candidate applies to jobA, then grabs an applications cursor before simulating D1 profile purge & recreation.
        UUID originalKey = UUID.randomUUID();
        var origAppJson = json.readTree(
            send(
                post("/api/v1/jobs/" + jobA + "/applications")
                    .header("Authorization", "Bearer " + cand1.token())
                    .header("Idempotency-Key", originalKey.toString())
                    .contentType("application/json")
                    .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
            )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID origAppId = UUID.fromString(origAppJson.required("applicationId").asText());
        send(
            post("/api/v1/jobs/" + jobB + "/applications")
                .header("Authorization", "Bearer " + cand1.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
        ).andExpect(status().isCreated());
        String oldAppsCursor = json
            .readTree(
                send(
                    get("/api/v1/me/applications?limit=1").header("Authorization", "Bearer " + cand1.token())
                )
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsByteArray()
            )
            .required("page")
            .required("nextCursor")
            .asText();

        // Simulate D1 profile purge (detach application with subject_revoked = true & NULL digest, delete saved_job + profile) & recreate profile.
        UUID oldProfileId = db.queryForObject(
            "SELECT id FROM profile WHERE account_id = ?",
            UUID.class,
            cand1.accountId()
        );
        db.update(
            "UPDATE application SET profile_id = NULL, subject_revoked = TRUE, submission_intent_digest = NULL WHERE profile_id = ?",
            oldProfileId
        );
        db.update("DELETE FROM saved_job WHERE profile_id = ?", oldProfileId);
        db.update("DELETE FROM profile WHERE id = ?", oldProfileId);
        createProfile(cand1, "Recreated Candidate 1");

        // Old saved-jobs cursor and old applications cursor are rejected (400 INVALID_CURSOR) for the recreated profile incarnation!
        send(
            get("/api/v1/saved-jobs?limit=1&cursor=" + savedCursor).header(
                "Authorization",
                "Bearer " + cand1.token()
            )
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_CURSOR"));
        send(
            get("/api/v1/me/applications?limit=1&cursor=" + oldAppsCursor).header(
                "Authorization",
                "Bearer " + cand1.token()
            )
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_CURSOR"));
        // Old purged application is NOT accessible to recreated profile and does NOT replay as 200 (creates fresh 201 for new profileId).
        send(
            get("/api/v1/me/applications/" + origAppId).header("Authorization", "Bearer " + cand1.token())
        ).andExpect(status().isNotFound());
        var freshAppJson = json.readTree(
            send(
                post("/api/v1/jobs/" + jobA + "/applications")
                    .header("Authorization", "Bearer " + cand1.token())
                    .header("Idempotency-Key", originalKey.toString())
                    .contentType("application/json")
                    .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
            )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        assertThat(freshAppJson.required("applicationId").asText()).isNotEqualTo(origAppId.toString());

        // Saved-job visibility filtering after admin suppression AND company disablement.
        send(put("/api/v1/saved-jobs/" + jobA).header("Authorization", "Bearer " + cand1.token())).andExpect(
            status().isNoContent()
        );
        send(put("/api/v1/saved-jobs/" + jobB).header("Authorization", "Bearer " + cand1.token())).andExpect(
            status().isNoContent()
        );
        var supRes = json.readTree(
            send(
                post("/api/v1/admin/jobs/" + jobA + "/suppression")
                    .header("Authorization", "Bearer " + admin.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of(
                                "expectedRevision",
                                2,
                                "contentRevision",
                                1,
                                "reasonCode",
                                "POLICY_VIOLATION"
                            )
                        )
                    )
            )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        ownedAuditIds.add(UUID.fromString(supRes.required("auditId").asText()));
        send(get("/api/v1/saved-jobs").header("Authorization", "Bearer " + cand1.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].jobId").value(jobB.toString()));
        send(put("/api/v1/saved-jobs/" + jobA).header("Authorization", "Bearer " + cand1.token())).andExpect(
            status().isNotFound()
        );
        // Stale contentRevision on suppressed job also returns 404 (not 409 REVISION_CONFLICT).
        send(
            post("/api/v1/jobs/" + jobA + "/applications")
                .header("Authorization", "Bearer " + cand2.token())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("contentRevision", 99)))
        ).andExpect(status().isNotFound());

        // Disable company -> jobB also disappears from saved-jobs and cannot be saved.
        var disRes = json.readTree(
            send(
                patch("/api/v1/admin/companies/" + companyId)
                    .header("Authorization", "Bearer " + admin.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(
                            Map.of("enabled", false, "expectedRevision", 0, "reasonCode", "POLICY_VIOLATION")
                        )
                    )
            )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        ownedAuditIds.add(UUID.fromString(disRes.required("auditId").asText()));
        send(get("/api/v1/saved-jobs").header("Authorization", "Bearer " + cand1.token()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(0));
        send(put("/api/v1/saved-jobs/" + jobB).header("Authorization", "Bearer " + cand2.token())).andExpect(
            status().isNotFound()
        );
    }

    @Test
    void concurrentDuplicateApplyAndApplyVersusClosureSerializeCleanly() throws Exception {
        var rec = createAndSignIn("rec-race", "RECRUITER");
        var admin = createAndSignIn("adm-race", "ADMIN");
        var candDup = createAndSignIn("cand-dup", "CANDIDATE");
        var candRace = createAndSignIn("cand-race", "CANDIDATE");
        createProfile(candDup, "Duplicate Apply Candidate");
        createProfile(candRace, "Closure Race Candidate");

        var compJson = json.readTree(
            send(
                post("/api/v1/companies")
                    .header("Authorization", "Bearer " + rec.token())
                    .contentType("application/json")
                    .content(
                        json.writeValueAsBytes(Map.of("name", "Apply Race Co", "description", "Concurrency"))
                    )
            )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID companyId = UUID.fromString(compJson.required("companyId").asText());
        ownedCompanyIds.add(companyId);

        UUID job1Id = createPublishedJob(rec, admin, companyId, "Dup Apply Job");
        UUID job2Id = createPublishedJob(rec, admin, companyId, "Close Race Job");

        // Race 1: Concurrent duplicate apply with same Idempotency-Key -> one 201, one 200, same applicationId, 1 row.
        UUID sharedKey = UUID.randomUUID();
        var barrier1 = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<MvcResult> applyCall = () -> {
                barrier1.await(5, TimeUnit.SECONDS);
                return send(
                    post("/api/v1/jobs/" + job1Id + "/applications")
                        .header("Authorization", "Bearer " + candDup.token())
                        .header("Idempotency-Key", sharedKey.toString())
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
                ).andReturn();
            };
            var f1 = pool.submit(applyCall);
            var f2 = pool.submit(applyCall);
            var r1 = f1.get(15, TimeUnit.SECONDS);
            var r2 = f2.get(15, TimeUnit.SECONDS);
            assertThat(
                List.of(r1.getResponse().getStatus(), r2.getResponse().getStatus())
            ).containsExactlyInAnyOrder(201, 200);
            String id1 = json
                .readTree(r1.getResponse().getContentAsByteArray())
                .required("applicationId")
                .asText();
            String id2 = json
                .readTree(r2.getResponse().getContentAsByteArray())
                .required("applicationId")
                .asText();
            assertThat(id1).isEqualTo(id2);
            assertThat(
                db.queryForObject("SELECT count(*) FROM application WHERE job_id = ?", Integer.class, job1Id)
            ).isOne();
            assertThat(
                db.queryForObject(
                    "SELECT count(*) FROM stage_event WHERE application_id = ?",
                    Integer.class,
                    UUID.fromString(id1)
                )
            ).isOne();
        }

        // Race 2: Apply vs Close on job2 -> either (201 + 1 app + 1 event + replay 200) OR (404 + 0 apps + 0 events).
        UUID raceKey = UUID.randomUUID();
        var barrier2 = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<MvcResult> apply = () -> {
                barrier2.await(5, TimeUnit.SECONDS);
                return send(
                    post("/api/v1/jobs/" + job2Id + "/applications")
                        .header("Authorization", "Bearer " + candRace.token())
                        .header("Idempotency-Key", raceKey.toString())
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
                ).andReturn();
            };
            Callable<MvcResult> close = () -> {
                barrier2.await(5, TimeUnit.SECONDS);
                return send(
                    post("/api/v1/companies/" + companyId + "/jobs/" + job2Id + "/close")
                        .header("Authorization", "Bearer " + rec.token())
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("expectedRevision", 2)))
                ).andReturn();
            };
            var fApply = pool.submit(apply);
            var fClose = pool.submit(close);
            var rApply = fApply.get(15, TimeUnit.SECONDS);
            var rClose = fClose.get(15, TimeUnit.SECONDS);
            assertThat(rClose.getResponse().getStatus()).isEqualTo(200);
            int appStatus = rApply.getResponse().getStatus();
            assertThat(appStatus).isIn(201, 404);
            int appCount = db.queryForObject(
                "SELECT count(*) FROM application WHERE job_id = ?",
                Integer.class,
                job2Id
            );
            if (appStatus == 201) {
                assertThat(appCount).isOne();
                // Replay after closure succeeds with 200!
                send(
                    post("/api/v1/jobs/" + job2Id + "/applications")
                        .header("Authorization", "Bearer " + candRace.token())
                        .header("Idempotency-Key", raceKey.toString())
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
                ).andExpect(status().isOk());
            } else {
                assertThat(appCount).isZero();
            }
        }

        // Race 3: Concurrent duplicate apply with DIFFERENT Idempotency-Keys -> one 201, one 409 INTENT_CONFLICT, 1 row.
        UUID job3Id = createPublishedJob(rec, admin, companyId, "Different Key Race Job");
        var barrier3 = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<MvcResult> applyDiffKey = () -> {
                barrier3.await(5, TimeUnit.SECONDS);
                return send(
                    post("/api/v1/jobs/" + job3Id + "/applications")
                        .header("Authorization", "Bearer " + candDup.token())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
                ).andReturn();
            };
            var f1 = pool.submit(applyDiffKey);
            var f2 = pool.submit(applyDiffKey);
            var r1 = f1.get(15, TimeUnit.SECONDS);
            var r2 = f2.get(15, TimeUnit.SECONDS);
            assertThat(
                List.of(r1.getResponse().getStatus(), r2.getResponse().getStatus())
            ).containsExactlyInAnyOrder(201, 409);
            var conflictRes = r1.getResponse().getStatus() == 409 ? r1 : r2;
            assertThat(
                json
                    .readTree(conflictRes.getResponse().getContentAsByteArray())
                    .required("errorCode")
                    .asText()
            ).isEqualTo("INTENT_CONFLICT");
            assertThat(
                db.queryForObject("SELECT count(*) FROM application WHERE job_id = ?", Integer.class, job3Id)
            ).isOne();
            assertThat(
                db.queryForObject(
                    "SELECT count(*) FROM stage_event WHERE application_id IN (SELECT id FROM application WHERE job_id = ?)",
                    Integer.class,
                    job3Id
                )
            ).isOne();
        }
    }
}
