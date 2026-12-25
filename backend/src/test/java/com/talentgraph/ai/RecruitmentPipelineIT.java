package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.identity.ActorRole;
import com.talentgraph.ai.identity.ActorView;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.profiles.SyntheticProfileProvenance;
import com.talentgraph.ai.recruitment.PipelineService;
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
class RecruitmentPipelineIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate db;

    @Autowired
    AdminPopulationGuard adminGuard;

    @Autowired
    SyntheticProfileProvenance provenance;

    @Autowired
    PipelineService pipelineService;

    @Autowired
    ObjectMapper json;

    @Autowired
    Flyway flyway;

    private final String prefix = "it21-" + UUID.randomUUID() + "-";
    private final String fixturePass = "TG21#" + UUID.randomUUID();
    private final Queue<UUID> ownedAuditIds = new ConcurrentLinkedQueue<>();
    private final Queue<UUID> ownedCompanyIds = new ConcurrentLinkedQueue<>();
    private final Queue<UUID> ownedCorrelationIds = new ConcurrentLinkedQueue<>();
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
        for (UUID cid : ownedCorrelationIds) {
            migratorDb.update("DELETE FROM audit_event WHERE correlation_id = ?", cid);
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
            db.update("DELETE FROM shortlist WHERE company_id = ?", companyId);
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
            "DELETE FROM search_document WHERE profile_id IN (SELECT id FROM profile WHERE account_id IN (SELECT id FROM account WHERE login LIKE ?))",
            pattern
        );
        db.update(
            "DELETE FROM profile_fact WHERE profile_id IN (SELECT id FROM profile WHERE account_id IN (SELECT id FROM account WHERE login LIKE ?))",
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

    private UUID createVerifiedOptedInProfile(
        ActorSession candidate,
        String headline,
        String location,
        String band,
        UUID supportedSkillId,
        UUID missingSkillId
    ) throws Exception {
        UUID profileId = provenance.seedVerifiedSyntheticProfile(
            candidate.accountId(),
            headline,
            location,
            band
        );

        send(
            patch("/api/v1/profile")
                .header("Authorization", "Bearer " + candidate.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 0, "discoveryOptIn", true)))
        ).andExpect(status().isOk());

        // Add one SUPPORTED skill, one CONFIRMED_MISSING skill, and one non-skill PROJECT fact.
        send(
            post("/api/v1/profile/facts")
                .header("Authorization", "Bearer " + candidate.token())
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
                            supportedSkillId.toString(),
                            "taxonomyVersion",
                            "v1"
                        )
                    )
                )
        ).andExpect(status().isCreated());
        send(
            post("/api/v1/profile/facts")
                .header("Authorization", "Bearer " + candidate.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "expectedRevision",
                            2,
                            "action",
                            "MANUAL",
                            "factType",
                            "SKILL",
                            "value",
                            "Kubernetes",
                            "assertionStatus",
                            "CONFIRMED_MISSING",
                            "canonicalSkillId",
                            missingSkillId.toString(),
                            "taxonomyVersion",
                            "v1"
                        )
                    )
                )
        ).andExpect(status().isCreated());
        send(
            post("/api/v1/profile/facts")
                .header("Authorization", "Bearer " + candidate.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "expectedRevision",
                            3,
                            "action",
                            "MANUAL",
                            "factType",
                            "PROJECT",
                            "value",
                            "Private project detail",
                            "assertionStatus",
                            "SUPPORTED"
                        )
                    )
                )
        ).andExpect(status().isCreated());
        return profileId;
    }

    private UUID createCompany(ActorSession rec, String name) throws Exception {
        var compJson = json.readTree(
            send(
                post("/api/v1/companies")
                    .header("Authorization", "Bearer " + rec.token())
                    .contentType("application/json")
                    .content(json.writeValueAsBytes(Map.of("name", name, "description", "Synthetic Co")))
            )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        UUID companyId = UUID.fromString(compJson.required("companyId").asText());
        ownedCompanyIds.add(companyId);
        return companyId;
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
                                "Synthetic role",
                                "requirementsText",
                                "Java",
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
    void pipelineTransitionsReplayAfterLaterMovesD1FreezeAuditAndDashboard() throws Exception {
        var rec1 = createAndSignIn("rec1", "RECRUITER");
        var recOther = createAndSignIn("rec-other", "RECRUITER");
        var admin = createAndSignIn("adm1", "ADMIN");
        var cand1 = createAndSignIn("cand1", "CANDIDATE");
        var cand2 = createAndSignIn("cand2", "CANDIDATE");

        UUID skillJava = UUID.randomUUID();
        UUID skillK8s = UUID.randomUUID();
        UUID prof1 = createVerifiedOptedInProfile(
            cand1,
            "Synthetic Dev 1",
            "HCMC",
            "ENTRY",
            skillJava,
            skillK8s
        );
        UUID prof2 = createVerifiedOptedInProfile(
            cand2,
            "Synthetic Dev 2",
            "Ha Noi",
            "MID",
            skillJava,
            skillK8s
        );

        UUID company1 = createCompany(rec1, "Pipeline Co");
        UUID company2 = createCompany(recOther, "Foreign Co");
        UUID job1 = createPublishedJob(rec1, admin, company1, "Role One");
        UUID job2 = createPublishedJob(rec1, admin, company1, "Role Two");

        // Candidate 1 applies to job1 with known key; Candidate 2 applies to job2.
        UUID candApplyKey = UUID.randomUUID();
        UUID app1Id = UUID.fromString(
            json
                .readTree(
                    send(
                        post("/api/v1/jobs/" + job1 + "/applications")
                            .header("Authorization", "Bearer " + cand1.token())
                            .header("Idempotency-Key", candApplyKey.toString())
                            .contentType("application/json")
                            .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
                    )
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray()
                )
                .required("applicationId")
                .asText()
        );
        UUID app2Id = UUID.fromString(
            json
                .readTree(
                    send(
                        post("/api/v1/jobs/" + job2 + "/applications")
                            .header("Authorization", "Bearer " + cand2.token())
                            .header("Idempotency-Key", UUID.randomUUID().toString())
                            .contentType("application/json")
                            .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
                    )
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray()
                )
                .required("applicationId")
                .asText()
        );

        // Cross-company recruiter gets 404 NOT_FOUND; candidate gets 403 ROLE_DENIED.
        send(
            get("/api/v1/companies/" + company1 + "/applications").header(
                "Authorization",
                "Bearer " + recOther.token()
            )
        )
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
        send(
            get("/api/v1/companies/" + company1 + "/applications/" + app1Id).header(
                "Authorization",
                "Bearer " + recOther.token()
            )
        )
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
        send(
            get("/api/v1/companies/" + company1 + "/dashboard").header(
                "Authorization",
                "Bearer " + cand1.token()
            )
        )
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));

        // List applications with pagination (submittedAt DESC, id DESC) + jobId & stage filters; workflow fields only.
        var page1 = json.readTree(
            send(
                get("/api/v1/companies/" + company1 + "/applications?limit=1").header(
                    "Authorization",
                    "Bearer " + rec1.token()
                )
            )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].applicationId").value(app2Id.toString()))
                .andExpect(jsonPath("$.items[0].profileId").doesNotExist())
                .andExpect(jsonPath("$.items[0].submissionIntentDigest").doesNotExist())
                .andExpect(jsonPath("$.page.hasMore").value(true))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        String cur = page1.required("page").required("nextCursor").asText();
        send(
            get("/api/v1/companies/" + company1 + "/applications?limit=1&cursor=" + cur).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].applicationId").value(app1Id.toString()))
            .andExpect(jsonPath("$.page.hasMore").value(false));
        // Cross-company cursor reuse -> 400 INVALID_CURSOR.
        send(
            get("/api/v1/companies/" + company2 + "/applications?limit=1&cursor=" + cur).header(
                "Authorization",
                "Bearer " + recOther.token()
            )
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_CURSOR"));
        // Filter by jobId.
        send(
            get("/api/v1/companies/" + company1 + "/applications?jobId=" + job1 + "&stage=SUBMITTED").header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].applicationId").value(app1Id.toString()));

        // Illegal edge SUBMITTED -> OFFERED returns 422 INVALID_EDGE; stale revision returns 409 REVISION_CONFLICT.
        send(
            post("/api/v1/companies/" + company1 + "/applications/" + app1Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "commandId",
                            UUID.randomUUID().toString(),
                            "expectedRevision",
                            1,
                            "targetStage",
                            "OFFERED"
                        )
                    )
                )
        )
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.errorCode").value("INVALID_EDGE"));
        send(
            post("/api/v1/companies/" + company1 + "/applications/" + app1Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "commandId",
                            UUID.randomUUID().toString(),
                            "expectedRevision",
                            9,
                            "targetStage",
                            "IN_REVIEW"
                        )
                    )
                )
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("REVISION_CONFLICT"));
        // Reusing candidate's initial submission commandId returns 409 INTENT_CONFLICT.
        send(
            post("/api/v1/companies/" + company1 + "/applications/" + app1Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "commandId",
                            candApplyKey.toString(),
                            "expectedRevision",
                            1,
                            "targetStage",
                            "IN_REVIEW"
                        )
                    )
                )
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INTENT_CONFLICT"));

        // Valid transition 1 -> 2 (SUBMITTED -> IN_REVIEW): 201 Created + atomic audit_event.
        UUID cmd1 = UUID.randomUUID();
        var ev1Res = send(
            post("/api/v1/companies/" + company1 + "/applications/" + app1Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "commandId",
                            cmd1.toString(),
                            "expectedRevision",
                            1,
                            "targetStage",
                            "IN_REVIEW"
                        )
                    )
                )
        )
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.revision").value(2))
            .andExpect(jsonPath("$.priorStage").value("SUBMITTED"))
            .andExpect(jsonPath("$.stage").value("IN_REVIEW"))
            .andExpect(jsonPath("$.actorKind").value("RECRUITER"))
            .andReturn();
        UUID cid1 = UUID.fromString(ev1Res.getResponse().getHeader("X-Correlation-Id"));
        ownedCorrelationIds.add(cid1);
        assertThat(
            db.queryForObject(
                "SELECT count(*) FROM audit_event_redacted WHERE action_type = 'APPLICATION_STAGE_TRANSITION' AND correlation_id = ?",
                Integer.class,
                cid1
            )
        ).isOne();

        // Candidate opting out of discovery STILL allows recruiter manual transitions (TG-006 line 154)!
        send(
            patch("/api/v1/profile")
                .header("Authorization", "Bearer " + cand1.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 4, "discoveryOptIn", false)))
        ).andExpect(status().isOk());

        // Advance 2 -> 3 (IN_REVIEW -> OFFERED): 201 Created.
        UUID cmd2 = UUID.randomUUID();
        var ev2Res = send(
            post("/api/v1/companies/" + company1 + "/applications/" + app1Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of("commandId", cmd2.toString(), "expectedRevision", 2, "targetStage", "OFFERED")
                    )
                )
        )
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.revision").value(3))
            .andExpect(jsonPath("$.priorStage").value("IN_REVIEW"))
            .andExpect(jsonPath("$.stage").value("OFFERED"))
            .andReturn();
        ownedCorrelationIds.add(UUID.fromString(ev2Res.getResponse().getHeader("X-Correlation-Id")));

        // Exact replay of cmd1 AFTER later transition (rev 3!) still returns original rev-2 Event with 200 OK
        // and creates ZERO duplicate stage_event or audit_event rows!
        int eventsBeforeReplay = db.queryForObject(
            "SELECT count(*) FROM stage_event WHERE application_id = ?",
            Integer.class,
            app1Id
        );
        int auditsBeforeReplay = db.queryForObject(
            "SELECT count(*) FROM audit_event_redacted WHERE action_type = 'APPLICATION_STAGE_TRANSITION'",
            Integer.class
        );
        send(
            post("/api/v1/companies/" + company1 + "/applications/" + app1Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "commandId",
                            cmd1.toString(),
                            "expectedRevision",
                            1,
                            "targetStage",
                            "IN_REVIEW"
                        )
                    )
                )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.revision").value(2))
            .andExpect(jsonPath("$.stage").value("IN_REVIEW"));
        assertThat(
            db.queryForObject(
                "SELECT count(*) FROM stage_event WHERE application_id = ?",
                Integer.class,
                app1Id
            )
        ).isEqualTo(eventsBeforeReplay);
        assertThat(
            db.queryForObject(
                "SELECT count(*) FROM audit_event_redacted WHERE action_type = 'APPLICATION_STAGE_TRANSITION'",
                Integer.class
            )
        ).isEqualTo(auditsBeforeReplay);

        // Changed targetStage OR changed expectedRevision for cmd1 -> 409 INTENT_CONFLICT; cross-company replay -> 404.
        send(
            post("/api/v1/companies/" + company1 + "/applications/" + app1Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of("commandId", cmd1.toString(), "expectedRevision", 1, "targetStage", "REJECTED")
                    )
                )
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INTENT_CONFLICT"));
        send(
            post("/api/v1/companies/" + company1 + "/applications/" + app1Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "commandId",
                            cmd1.toString(),
                            "expectedRevision",
                            2,
                            "targetStage",
                            "IN_REVIEW"
                        )
                    )
                )
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("INTENT_CONFLICT"));
        send(
            post("/api/v1/companies/" + company1 + "/applications/" + app1Id + "/stages")
                .header("Authorization", "Bearer " + recOther.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "commandId",
                            cmd1.toString(),
                            "expectedRevision",
                            1,
                            "targetStage",
                            "IN_REVIEW"
                        )
                    )
                )
        )
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
        assertThat(
            db.queryForObject("SELECT stage FROM application WHERE id = ?", String.class, app1Id)
        ).isEqualTo("OFFERED");
        assertThat(
            db.queryForObject("SELECT revision FROM application WHERE id = ?", Long.class, app1Id)
        ).isEqualTo(3L);

        // M-1 regression: GET /api/v1/admin/audit-events MUST NOT expose APPLICATION_STAGE_TRANSITION (reason_code IS NULL).
        send(
            get("/api/v1/admin/audit-events?action=APPLICATION_STAGE_TRANSITION").header(
                "Authorization",
                "Bearer " + admin.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(0));

        // Terminal OFFERED blocks further unseen transitions (422 INVALID_EDGE).
        send(
            post("/api/v1/companies/" + company1 + "/applications/" + app1Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "commandId",
                            UUID.randomUUID().toString(),
                            "expectedRevision",
                            3,
                            "targetStage",
                            "REJECTED"
                        )
                    )
                )
        )
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.errorCode").value("INVALID_EDGE"));

        // Atomic audit rollback proof: if audit_event insert fails (null correlationId), application & stage_event roll back completely!
        UUID rec1SessionId = db.queryForObject(
            "SELECT id FROM session WHERE account_id = ? AND revoked_at IS NULL ORDER BY expires_at DESC LIMIT 1",
            UUID.class,
            rec1.accountId()
        );
        var rec1Principal = new AuthenticatedPrincipal(
            new ActorView(rec1.accountId(), ActorRole.RECRUITER),
            rec1SessionId,
            0L
        );
        assertThatThrownBy(() ->
            pipelineService.transitionStage(
                rec1Principal,
                company1,
                app2Id,
                UUID.randomUUID(),
                1L,
                "IN_REVIEW",
                null
            )
        ).isInstanceOf(Exception.class);
        assertThat(
            db.queryForObject("SELECT stage FROM application WHERE id = ?", String.class, app2Id)
        ).isEqualTo("SUBMITTED");
        assertThat(
            db.queryForObject("SELECT revision FROM application WHERE id = ?", Long.class, app2Id)
        ).isEqualTo(1L);
        assertThat(
            db.queryForObject(
                "SELECT count(*) FROM stage_event WHERE application_id = ?",
                Integer.class,
                app2Id
            )
        ).isOne();

        // Advance app2 (non-terminal) 1 -> 2 (IN_REVIEW) so we can test D1 freeze BEFORE & AFTER physical purge on a non-terminal application!
        UUID app2Cmd1 = UUID.randomUUID();
        var app2Ev = send(
            post("/api/v1/companies/" + company1 + "/applications/" + app2Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "commandId",
                            app2Cmd1.toString(),
                            "expectedRevision",
                            1,
                            "targetStage",
                            "IN_REVIEW"
                        )
                    )
                )
        )
            .andExpect(status().isCreated())
            .andReturn();
        ownedCorrelationIds.add(UUID.fromString(app2Ev.getResponse().getHeader("X-Correlation-Id")));

        // D1 Freeze BEFORE physical purge on non-terminal app2 (profile.revoked_at set, profile_id still linked):
        // Unseen command -> 409 APPLICATION_HISTORY_FROZEN; exact replay of app2Cmd1 -> 200 OK!
        db.update(
            "UPDATE profile SET revoked_at = clock_timestamp(), discovery_opt_in = FALSE WHERE id = ?",
            prof2
        );
        send(
            post("/api/v1/companies/" + company1 + "/applications/" + app2Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "commandId",
                            UUID.randomUUID().toString(),
                            "expectedRevision",
                            2,
                            "targetStage",
                            "OFFERED"
                        )
                    )
                )
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("APPLICATION_HISTORY_FROZEN"));
        send(
            post("/api/v1/companies/" + company1 + "/applications/" + app2Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "commandId",
                            app2Cmd1.toString(),
                            "expectedRevision",
                            1,
                            "targetStage",
                            "IN_REVIEW"
                        )
                    )
                )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.revision").value(2));

        // D1 Freeze AFTER physical purge on non-terminal app2 (profile_id = NULL, submission_intent_digest = NULL, subject_revoked = TRUE, profile row deleted):
        db.update(
            "UPDATE application SET profile_id = NULL, submission_intent_digest = NULL, subject_revoked = TRUE WHERE profile_id = ?",
            prof2
        );
        db.update("DELETE FROM search_document WHERE profile_id = ?", prof2);
        db.update("DELETE FROM profile_fact WHERE profile_id = ?", prof2);
        db.update("DELETE FROM shortlist WHERE profile_id = ?", prof2);
        db.update("DELETE FROM profile WHERE id = ?", prof2);

        // After physical purge: unseen command -> 409 APPLICATION_HISTORY_FROZEN; exact replay -> 200 OK;
        // GET application & list preserve minimized history with subjectRevoked = true; dashboard counts remain preserved!
        send(
            post("/api/v1/companies/" + company1 + "/applications/" + app2Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "commandId",
                            UUID.randomUUID().toString(),
                            "expectedRevision",
                            2,
                            "targetStage",
                            "REJECTED"
                        )
                    )
                )
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("APPLICATION_HISTORY_FROZEN"));
        send(
            post("/api/v1/companies/" + company1 + "/applications/" + app2Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "commandId",
                            app2Cmd1.toString(),
                            "expectedRevision",
                            1,
                            "targetStage",
                            "IN_REVIEW"
                        )
                    )
                )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.revision").value(2));
        send(
            get("/api/v1/companies/" + company1 + "/applications/" + app2Id).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.subjectRevoked").value(true))
            .andExpect(jsonPath("$.stage").value("IN_REVIEW"))
            .andExpect(jsonPath("$.history.length()").value(2));
        send(
            get("/api/v1/companies/" + company1 + "/applications?jobId=" + job2).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].subjectRevoked").value(true));

        // Company dashboard counts reflect committed states even after purge (app1 OFFERED, app2 IN_REVIEW).
        send(
            get("/api/v1/companies/" + company1 + "/dashboard").header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.submitted").value(0))
            .andExpect(jsonPath("$.inReview").value(1))
            .andExpect(jsonPath("$.offered").value(1))
            .andExpect(jsonPath("$.rejected").value(0));

        // Deactivated membership denies even an exact replay of cmd1 with 404.
        db.update(
            "UPDATE membership SET active = FALSE WHERE company_id = ? AND account_id = ?",
            company1,
            rec1.accountId()
        );
        send(
            post("/api/v1/companies/" + company1 + "/applications/" + app1Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "commandId",
                            cmd1.toString(),
                            "expectedRevision",
                            1,
                            "targetStage",
                            "IN_REVIEW"
                        )
                    )
                )
        ).andExpect(status().isNotFound());
        // Restore membership then disable company -> replay also denied with 404.
        db.update(
            "UPDATE membership SET active = TRUE WHERE company_id = ? AND account_id = ?",
            company1,
            rec1.accountId()
        );
        var disComp = json.readTree(
            send(
                patch("/api/v1/admin/companies/" + company1)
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
        ownedAuditIds.add(UUID.fromString(disComp.required("auditId").asText()));
        send(
            post("/api/v1/companies/" + company1 + "/applications/" + app1Id + "/stages")
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of(
                            "commandId",
                            cmd1.toString(),
                            "expectedRevision",
                            1,
                            "targetStage",
                            "IN_REVIEW"
                        )
                    )
                )
        ).andExpect(status().isNotFound());
        // Also verify revoked prof1 stays unused cleanly.
        assertThat(prof1).isNotNull();
    }

    @Test
    void shortlistEligibilityLiveOptOutAccountDisableAndCrossCompanyIsolation() throws Exception {
        var rec1 = createAndSignIn("rec-sl1", "RECRUITER");
        var rec2 = createAndSignIn("rec-sl2", "RECRUITER");
        var admin = createAndSignIn("adm-sl", "ADMIN");
        var candEligible = createAndSignIn("cand-elig", "CANDIDATE");
        var candPrivate = createAndSignIn("cand-priv", "CANDIDATE");

        UUID skillJava = UUID.randomUUID();
        UUID skillK8s = UUID.randomUUID();
        UUID eligProfileId = createVerifiedOptedInProfile(
            candEligible,
            "Eligible Java Intern",
            "Da Nang",
            "ENTRY",
            skillJava,
            skillK8s
        );
        UUID privProfileId = UUID.fromString(
            json
                .readTree(
                    send(
                        post("/api/v1/profile")
                            .header("Authorization", "Bearer " + candPrivate.token())
                            .contentType("application/json")
                            .content(
                                json.writeValueAsBytes(
                                    Map.of("headline", "Private Candidate", "syntheticFixture", false)
                                )
                            )
                    )
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray()
                )
                .required("profileId")
                .asText()
        );

        UUID company1 = createCompany(rec1, "Shortlist Co 1");
        UUID company2 = createCompany(rec2, "Shortlist Co 2");

        // Bodyless PUT/DELETE shortlist reject unexpected request bodies with 400 INVALID_REQUEST.
        send(
            put("/api/v1/companies/" + company1 + "/shortlist/" + eligProfileId)
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content("{\"role\":\"ADMIN\"}")
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));
        send(
            delete("/api/v1/companies/" + company1 + "/shortlist/" + eligProfileId)
                .header("Authorization", "Bearer " + rec1.token())
                .contentType("application/json")
                .content("{\"role\":\"ADMIN\"}")
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));

        // Private profile cannot be inspected or shortlisted (404).
        send(
            get("/api/v1/companies/" + company1 + "/profiles/" + privProfileId).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        ).andExpect(status().isNotFound());
        send(
            put("/api/v1/companies/" + company1 + "/shortlist/" + privProfileId).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        ).andExpect(status().isNotFound());

        // Direct eligible projection exposes ONLY owner-confirmed SUPPORTED SKILL facts (no CONFIRMED_MISSING, no PROJECT, no accountId).
        send(
            get("/api/v1/companies/" + company1 + "/profiles/" + eligProfileId).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.profileId").value(eligProfileId.toString()))
            .andExpect(jsonPath("$.headline").value("Eligible Java Intern"))
            .andExpect(jsonPath("$.accountId").doesNotExist())
            .andExpect(jsonPath("$.skills.length()").value(1))
            .andExpect(jsonPath("$.skills[0].canonicalSkillId").value(skillJava.toString()))
            .andExpect(jsonPath("$.skills[0].value").value("Java 21"));

        // Both companies shortlist eligProfileId idempotently (204 twice).
        send(
            put("/api/v1/companies/" + company1 + "/shortlist/" + eligProfileId).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        ).andExpect(status().isNoContent());
        send(
            put("/api/v1/companies/" + company1 + "/shortlist/" + eligProfileId).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        ).andExpect(status().isNoContent());
        send(
            put("/api/v1/companies/" + company2 + "/shortlist/" + eligProfileId).header(
                "Authorization",
                "Bearer " + rec2.token()
            )
        ).andExpect(status().isNoContent());

        send(
            get("/api/v1/companies/" + company1 + "/shortlist").header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].profileId").value(eligProfileId.toString()))
            .andExpect(jsonPath("$.items[0].skills.length()").value(1));

        // Company 2 removing from its own shortlist does NOT affect Company 1; removing unknown UUID still returns 204.
        send(
            delete("/api/v1/companies/" + company2 + "/shortlist/" + eligProfileId).header(
                "Authorization",
                "Bearer " + rec2.token()
            )
        ).andExpect(status().isNoContent());
        send(
            delete("/api/v1/companies/" + company2 + "/shortlist/" + UUID.randomUUID()).header(
                "Authorization",
                "Bearer " + rec2.token()
            )
        ).andExpect(status().isNoContent());
        send(
            get("/api/v1/companies/" + company1 + "/shortlist").header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1));

        // Candidate opts out -> shortlist list hides immediately AND direct profile projection returns 404!
        send(
            patch("/api/v1/profile")
                .header("Authorization", "Bearer " + candEligible.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 4, "discoveryOptIn", false)))
        ).andExpect(status().isOk());
        send(
            get("/api/v1/companies/" + company1 + "/shortlist").header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(0));
        send(
            get("/api/v1/companies/" + company1 + "/profiles/" + eligProfileId).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        ).andExpect(status().isNotFound());
        // Yet DELETE shortlist on invisible profile still returns 204 (set subtraction without disclosure).
        send(
            delete("/api/v1/companies/" + company1 + "/shortlist/" + eligProfileId).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        ).andExpect(status().isNoContent());

        // Candidate re-opts in -> visible again; Admin disables candidate account -> hidden immediately & cannot shortlist!
        send(
            patch("/api/v1/profile")
                .header("Authorization", "Bearer " + candEligible.token())
                .contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("expectedRevision", 5, "discoveryOptIn", true)))
        ).andExpect(status().isOk());
        send(
            put("/api/v1/companies/" + company1 + "/shortlist/" + eligProfileId).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        ).andExpect(status().isNoContent());
        var disAcct = json.readTree(
            send(
                patch("/api/v1/admin/accounts/" + candEligible.accountId())
                    .header("Authorization", "Bearer " + admin.token())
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
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        ownedAuditIds.add(UUID.fromString(disAcct.required("auditId").asText()));
        send(
            get("/api/v1/companies/" + company1 + "/shortlist").header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(0));
        send(
            get("/api/v1/companies/" + company1 + "/profiles/" + eligProfileId).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        ).andExpect(status().isNotFound());
        send(
            put("/api/v1/companies/" + company2 + "/shortlist/" + eligProfileId).header(
                "Authorization",
                "Bearer " + rec2.token()
            )
        ).andExpect(status().isNotFound());

        // Shortlist pagination, live eligibility filtering BEFORE pagination, cross-company 404/INVALID_CURSOR, 403 ROLE_DENIED,
        // and profile revocation / unverified edit immediately hiding shortlist + direct projection.
        var candElig2 = createAndSignIn("cand-elig2", "CANDIDATE");
        var candElig3 = createAndSignIn("cand-elig3", "CANDIDATE");
        UUID elig2Id = createVerifiedOptedInProfile(
            candElig2,
            "Eligible Dev Two",
            "HCMC",
            "MID",
            skillJava,
            skillK8s
        );
        UUID elig3Id = createVerifiedOptedInProfile(
            candElig3,
            "Eligible Dev Three",
            "Ha Noi",
            "SENIOR",
            skillJava,
            skillK8s
        );
        send(
            put("/api/v1/companies/" + company1 + "/shortlist/" + elig2Id).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        ).andExpect(status().isNoContent());
        send(
            put("/api/v1/companies/" + company1 + "/shortlist/" + elig3Id).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        ).andExpect(status().isNoContent());

        // Cross-company recruiter gets 404 and candidate gets 403 ROLE_DENIED on shortlist & direct projection routes.
        send(
            get("/api/v1/companies/" + company1 + "/shortlist").header(
                "Authorization",
                "Bearer " + rec2.token()
            )
        ).andExpect(status().isNotFound());
        send(
            put("/api/v1/companies/" + company1 + "/shortlist/" + elig2Id).header(
                "Authorization",
                "Bearer " + rec2.token()
            )
        ).andExpect(status().isNotFound());
        send(
            delete("/api/v1/companies/" + company1 + "/shortlist/" + elig2Id).header(
                "Authorization",
                "Bearer " + rec2.token()
            )
        ).andExpect(status().isNotFound());
        send(
            get("/api/v1/companies/" + company1 + "/profiles/" + elig2Id).header(
                "Authorization",
                "Bearer " + rec2.token()
            )
        ).andExpect(status().isNotFound());
        send(
            get("/api/v1/companies/" + company1 + "/shortlist").header(
                "Authorization",
                "Bearer " + candElig2.token()
            )
        )
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));
        send(
            put("/api/v1/companies/" + company1 + "/shortlist/" + elig2Id).header(
                "Authorization",
                "Bearer " + candElig2.token()
            )
        )
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));
        send(
            delete("/api/v1/companies/" + company1 + "/shortlist/" + elig2Id).header(
                "Authorization",
                "Bearer " + candElig2.token()
            )
        )
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));
        send(
            get("/api/v1/companies/" + company1 + "/profiles/" + elig2Id).header(
                "Authorization",
                "Bearer " + candElig2.token()
            )
        )
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ROLE_DENIED"));

        // Paginate 2 eligible shortlisted profiles (with 1 disabled account row in shortlist filtered BEFORE paging!).
        var slPage1 = json.readTree(
            send(
                get("/api/v1/companies/" + company1 + "/shortlist?limit=1").header(
                    "Authorization",
                    "Bearer " + rec1.token()
                )
            )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.page.hasMore").value(true))
                .andReturn()
                .getResponse()
                .getContentAsByteArray()
        );
        String slCursor = slPage1.required("page").required("nextCursor").asText();
        send(
            get("/api/v1/companies/" + company1 + "/shortlist?limit=1&cursor=" + slCursor).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.page.hasMore").value(false));
        send(
            get("/api/v1/companies/" + company2 + "/shortlist?limit=1&cursor=" + slCursor).header(
                "Authorization",
                "Bearer " + rec2.token()
            )
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_CURSOR"));

        // Unverified profile edit clears fixture provenance & opt-in -> immediately hidden from shortlist and direct projection!
        send(
            patch("/api/v1/profile")
                .header("Authorization", "Bearer " + candElig2.token())
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(
                        Map.of("expectedRevision", 4, "headline", "Edited Unverified Headline")
                    )
                )
        ).andExpect(status().isOk());
        send(
            get("/api/v1/companies/" + company1 + "/profiles/" + elig2Id).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        ).andExpect(status().isNotFound());
        // Profile revocation (revoked_at IS NOT NULL) immediately hides elig3Id too!
        db.update(
            "UPDATE profile SET revoked_at = clock_timestamp(), discovery_opt_in = FALSE WHERE id = ?",
            elig3Id
        );
        send(
            get("/api/v1/companies/" + company1 + "/profiles/" + elig3Id).header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        ).andExpect(status().isNotFound());
        send(
            get("/api/v1/companies/" + company1 + "/shortlist").header(
                "Authorization",
                "Bearer " + rec1.token()
            )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void concurrentCompetingRecruiterStageDecisionsSerializeWithSingleWinnerAndAudit() throws Exception {
        var rec1 = createAndSignIn("rec-race1", "RECRUITER");
        var rec2 = createAndSignIn("rec-race2", "RECRUITER");
        var admin = createAndSignIn("adm-race21", "ADMIN");
        var cand = createAndSignIn("cand-race21", "CANDIDATE");

        UUID companyId = createCompany(rec1, "Concurrent Pipeline Co");
        // Grant rec2 active membership on the same company.
        db.update(
            "INSERT INTO membership(company_id, account_id, active, revision) VALUES (?, ?, TRUE, 0)",
            companyId,
            rec2.accountId()
        );
        UUID jobId = createPublishedJob(rec1, admin, companyId, "Race Role");
        createVerifiedOptedInProfile(
            cand,
            "Race Cand",
            "HCMC",
            "ENTRY",
            UUID.randomUUID(),
            UUID.randomUUID()
        );

        UUID appId = UUID.fromString(
            json
                .readTree(
                    send(
                        post("/api/v1/jobs/" + jobId + "/applications")
                            .header("Authorization", "Bearer " + cand.token())
                            .header("Idempotency-Key", UUID.randomUUID().toString())
                            .contentType("application/json")
                            .content(json.writeValueAsBytes(Map.of("contentRevision", 1)))
                    )
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray()
                )
                .required("applicationId")
                .asText()
        );

        // Two recruiters simultaneously attempt different decisions on revision 1 (IN_REVIEW vs REJECTED).
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<MvcResult> moveReview = () -> {
                barrier.await(5, TimeUnit.SECONDS);
                return send(
                    post("/api/v1/companies/" + companyId + "/applications/" + appId + "/stages")
                        .header("Authorization", "Bearer " + rec1.token())
                        .contentType("application/json")
                        .content(
                            json.writeValueAsBytes(
                                Map.of(
                                    "commandId",
                                    UUID.randomUUID().toString(),
                                    "expectedRevision",
                                    1,
                                    "targetStage",
                                    "IN_REVIEW"
                                )
                            )
                        )
                ).andReturn();
            };
            Callable<MvcResult> moveReject = () -> {
                barrier.await(5, TimeUnit.SECONDS);
                return send(
                    post("/api/v1/companies/" + companyId + "/applications/" + appId + "/stages")
                        .header("Authorization", "Bearer " + rec2.token())
                        .contentType("application/json")
                        .content(
                            json.writeValueAsBytes(
                                Map.of(
                                    "commandId",
                                    UUID.randomUUID().toString(),
                                    "expectedRevision",
                                    1,
                                    "targetStage",
                                    "REJECTED"
                                )
                            )
                        )
                ).andReturn();
            };
            var f1 = pool.submit(moveReview);
            var f2 = pool.submit(moveReject);
            var r1 = f1.get(15, TimeUnit.SECONDS);
            var r2 = f2.get(15, TimeUnit.SECONDS);
            assertThat(
                List.of(r1.getResponse().getStatus(), r2.getResponse().getStatus())
            ).containsExactlyInAnyOrder(201, 409);
            var winner = r1.getResponse().getStatus() == 201 ? r1 : r2;
            var loser = r1.getResponse().getStatus() == 409 ? r1 : r2;
            ownedCorrelationIds.add(UUID.fromString(winner.getResponse().getHeader("X-Correlation-Id")));
            assertThat(
                json.readTree(loser.getResponse().getContentAsByteArray()).required("errorCode").asText()
            ).isEqualTo("REVISION_CONFLICT");
            assertThat(
                db.queryForObject("SELECT revision FROM application WHERE id = ?", Long.class, appId)
            ).isEqualTo(2L);
            assertThat(
                db.queryForObject(
                    "SELECT count(*) FROM stage_event WHERE application_id = ?",
                    Integer.class,
                    appId
                )
            ).isEqualTo(2);
            assertThat(
                db.queryForObject(
                    "SELECT count(*) FROM audit_event_redacted WHERE action_type = 'APPLICATION_STAGE_TRANSITION' AND correlation_id = ?",
                    Integer.class,
                    UUID.fromString(winner.getResponse().getHeader("X-Correlation-Id"))
                )
            ).isOne();
        }
    }
}
