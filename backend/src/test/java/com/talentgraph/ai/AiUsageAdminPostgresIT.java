package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

@Tag("postgres-it")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
class AiUsageAdminPostgresIT {

    private static final String SUMMARY = "/api/v1/admin/ai-usage";
    private static final String ENTRIES = SUMMARY + "/entries";
    private static final OffsetDateTime TIE_TIME = OffsetDateTime.parse("2026-12-10T02:04:00.123456Z");
    private static final String KEY_A = "10000000-0000-4000-8000-000000000001:1";
    private static final String KEY_B = "10000000-0000-4000-8000-000000000002:1";
    private static final String KEY_C = "10000000-0000-4000-8000-000000000003:1";
    private static final String SENSITIVE_MARKER = "private-fixture-only";

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TestRestTemplate http;

    @Autowired
    AdminPopulationGuard guard;

    private final List<UUID> accounts = new ArrayList<>();
    private final List<UUID> resumes = new ArrayList<>();
    private UUID screeningProfile;

    @BeforeEach
    void resetBudget() {
        jdbc.update("DELETE FROM cost_entry");
        jdbc.update("DELETE FROM budget_envelope");
        jdbc.update("UPDATE project_budget SET reconciled=FALSE, execution_gate_enabled=FALSE WHERE id=1");
    }

    @AfterEach
    void cleanup() {
        for (UUID resume : resumes) {
            jdbc.update("DELETE FROM cv_screening_result WHERE resume_id = ?", resume);
            jdbc.update("DELETE FROM processing_job WHERE resume_id = ?", resume);
            jdbc.update("DELETE FROM resume WHERE id = ?", resume);
        }
        if (screeningProfile != null) jdbc.update("DELETE FROM profile WHERE id = ?", screeningProfile);
        for (UUID account : accounts) {
            jdbc.update("DELETE FROM session WHERE account_id = ?", account);
            jdbc.update("DELETE FROM account WHERE id = ?", account);
        }
        resetBudget();
    }

    @Test
    void restrictsBothRoutesToAdminAndRejectsInvalidQueryParameters() {
        assertError(get(SUMMARY, null), 401, "UNAUTHENTICATED");
        assertError(get(ENTRIES, null), 401, "UNAUTHENTICATED");
        for (String role : List.of("CANDIDATE", "RECRUITER")) {
            String token = signIn(role);
            assertError(get(SUMMARY, token), 403, "ROLE_DENIED");
            assertError(get(ENTRIES, token), 403, "ROLE_DENIED");
        }
        String admin = signIn("ADMIN");
        assertError(get(SUMMARY + "?limit=5", admin), 422, "INVALID_VALUE");
        for (String query : List.of(
            "extra=x",
            "limit=0",
            "limit=101",
            "limit=a",
            "limit=1&limit=2",
            "cursor=bad"
        )) {
            assertError(get(ENTRIES + "?" + query, admin), 422, "INVALID_VALUE");
        }
    }

    @Test
    void reportsMockDefaultsAndExactBudgetAndScreeningTelemetry() {
        String admin = signIn("ADMIN");
        JsonNode initial = success(get(SUMMARY, admin));
        assertAmounts(initial, "20.000000", "0.000000", "0.000000", "20.000000");
        assertThat(initial.path("averageCostPerScreenedResumeUsd").asText()).isEqualTo("0.000000");
        assertThat(initial.path("utilizationPercent").asText()).isEqualTo("0.00");
        assertThat(initial.path("providerMode").asText()).isEqualTo("mock");
        assertThat(initial.path("hardStopActive").asBoolean()).isTrue();
        assertThat(initial.path("paidDispatchEnabled").asBoolean()).isFalse();
        assertThat(initial.path("envelopes").isEmpty()).isTrue();
        var page = success(get(ENTRIES, admin));
        assertThat(page.path("items").isEmpty()).isTrue();
        assertThat(page.at("/page/limit").asInt()).isEqualTo(20);
        seedBudgetAndScreening();
        JsonNode summary = success(get(SUMMARY, admin));
        assertAmounts(summary, "20.000000", "6.000002", "9.000000", "4.999998");
        assertThat(summary.path("averageCostPerScreenedResumeUsd").asText()).isEqualTo("2.000001");
        assertThat(summary.path("stage1AvoidedAiCalls").asInt()).isEqualTo(1);
        assertThat(summary.path("utilizationPercent").asText()).isEqualTo("75.00");
        assertThat(summary.path("alertLevel").asText()).isEqualTo("ALERT_75");
        assertThat(summary.path("hardStopActive").asBoolean()).isFalse();
        assertEnvelope(
            summary.at("/envelopes/0"),
            "Analysis",
            "12.000000",
            "6.000002",
            "5.000000",
            "0.999998"
        );
        assertEnvelope(summary.at("/envelopes/1"), "Testing", "8.000000", "0.000000", "4.000000", "4.000000");
    }

    @Test
    void paginatesTieOrderAndRejectsForeignCursorsWithoutLeakingEntryMetadata() {
        String admin = signIn("ADMIN");
        seedPages();
        JsonNode first = success(get(ENTRIES + "?limit=1", admin));
        String next = first.at("/page/nextCursor").asText();
        assertThat(next).isNotBlank();
        assertThat(first.at("/items/0/operationKey").asText()).isEqualTo(KEY_A);
        assertThat(first.at("/items/0/modelVersion").asText()).isEqualTo("gpt-4o-mini");
        assertThat(first.at("/items/0/inputTokens").asInt()).isEqualTo(12);
        assertThat(first.at("/items/0/actualSettledUsd").asText()).isEqualTo("0.000001");
        assertSafeEntry(first.at("/items/0"));
        assertError(get(ENTRIES + "?cursor=" + next, signIn("ADMIN")), 422, "INVALID_VALUE");
        JsonNode second = success(get(ENTRIES + "?limit=1&cursor=" + next, admin));
        assertThat(second.at("/items/0/operationKey").asText()).isEqualTo(KEY_B);
        assertThat(second.at("/items/0/modelVersion").isNull()).isTrue();
        assertThat(second.at("/items/0/provider").isNull()).isTrue();
        assertThat(second.at("/items/0/inputTokens").isNull()).isTrue();
        assertSafeEntry(second.at("/items/0"));
        String tailCursor = second.at("/page/nextCursor").asText();
        JsonNode last = success(get(ENTRIES + "?limit=1&cursor=" + tailCursor, admin));
        assertThat(last.at("/items/0/operationKey").asText()).isEqualTo(KEY_C);
        assertThat(last.at("/page/hasMore").asBoolean()).isFalse();
        assertThat(last.at("/page/nextCursor").isNull()).isTrue();
        assertSafeEntry(last.at("/items/0"));
    }

    private void seedBudgetAndScreening() {
        UUID testing = seedEnvelope("Testing", "8.000000");
        UUID analysis = seedEnvelope("Analysis", "12.000000");
        jdbc.update(
            "UPDATE project_budget SET reconciled = TRUE, execution_gate_enabled = TRUE WHERE id = 1"
        );
        seedCost(
            KEY_A,
            analysis,
            "SETTLED",
            "7.000000",
            new BigDecimal("6.000002"),
            TIE_TIME,
            "openai",
            "{}"
        );
        seedCost(KEY_B, analysis, "UNCERTAIN", "5.000000", null, TIE_TIME, "openai", "{}");
        seedCost(KEY_C, testing, "DISPATCHING", "4.000000", null, TIE_TIME, "openai", "{}");
        seedCost(
            "10000000-0000-4000-8000-000000000004:1",
            testing,
            "RELEASED",
            "8.000000",
            null,
            TIE_TIME,
            "openai",
            "{}"
        );
        UUID candidate = provision("CANDIDATE").id();
        screeningProfile = UUID.randomUUID();
        jdbc.update(
            "INSERT INTO profile(id, account_id, headline) VALUES (?, ?, 'Synthetic screening fixture')",
            screeningProfile,
            candidate
        );
        for (String status : List.of("VALID", "VALID", "DUPLICATE", "PENDING_SCREENING"))
            seedScreening(status);
    }

    private void seedScreening(String status) {
        UUID resume = UUID.randomUUID();
        UUID job = UUID.randomUUID();
        resumes.add(resume);
        jdbc.update(
            """
            INSERT INTO resume(id, profile_id, request_key, object_key, content_digest, media_type, byte_size)
            VALUES (?, ?, ?, ?, repeat('0', 64), 'application/pdf', 1)
            """,
            resume,
            screeningProfile,
            UUID.randomUUID(),
            UUID.randomUUID().toString()
        );
        jdbc.update(
            """
            INSERT INTO processing_job(id, resume_id, processing_version, state) VALUES (?, ?, 1, ?)
            """,
            job,
            resume,
            status.equals("PENDING_SCREENING") ? "PENDING" : "COMPLETED"
        );
        jdbc.update(
            """
            INSERT INTO cv_screening_result(processing_job_id, profile_id, resume_id, screening_status)
            VALUES (?, ?, ?, ?)
            """,
            job,
            screeningProfile,
            resume,
            status
        );
    }

    private void seedPages() {
        seedCost(
            KEY_A,
            null,
            "SETTLED",
            "0.000002",
            new BigDecimal("0.000001"),
            TIE_TIME,
            "openai",
            """
            {"modelVersion":"gpt-4o-mini","inputTokens":12,"outputTokens":4,"debug":"private-fixture-only"}
            """
        );
        seedCost(
            KEY_B,
            null,
            "HELD",
            "0.000010",
            null,
            TIE_TIME,
            SENSITIVE_MARKER,
            """
            {"modelVersion":"private-fixture-only","inputTokens":"17","outputTokens":-1}
            """
        );
        seedCost(KEY_C, null, "RELEASED", "1.000000", null, TIE_TIME.minusNanos(1_000), null, "{}");
        seedCost(SENSITIVE_MARKER, null, "HELD", "1.000000", null, TIE_TIME.plusSeconds(1), "openai", "{}");
    }

    private UUID seedEnvelope(String purpose, String ceiling) {
        UUID id = UUID.randomUUID();
        jdbc.update(
            "INSERT INTO budget_envelope(id, purpose, authorized_ceiling) VALUES (?, ?, ?)",
            id,
            purpose,
            new BigDecimal(ceiling)
        );
        return id;
    }

    private void seedCost(
        String key,
        UUID envelope,
        String state,
        String amount,
        BigDecimal actual,
        OffsetDateTime occurredAt,
        String provider,
        String usageJson
    ) {
        String billing = state.equals("SETTLED") ? SENSITIVE_MARKER : null;
        jdbc.update(
            """
            INSERT INTO cost_entry(id, envelope_id, operation_key, kind, state, reserved_max,
                actual_settled, approval_ref, model_usage_json, provider, billing_ref, created_at)
            VALUES (?, ?, ?, 'AI_EXTRACTION', ?, ?, ?, ?, CAST(? AS jsonb), ?, ?, ?)
            """,
            UUID.randomUUID(),
            envelope,
            key,
            state,
            new BigDecimal(amount),
            actual,
            SENSITIVE_MARKER,
            usageJson,
            provider,
            billing,
            occurredAt
        );
    }

    private record FixtureAccount(UUID id, String login, String password) {}

    private FixtureAccount provision(String role) {
        String login = "usage-" + UUID.randomUUID().toString().substring(0, 8);
        String password = UUID.randomUUID().toString();
        UUID id = guard.provision(login, password, role);
        accounts.add(id);
        return new FixtureAccount(id, login, password);
    }

    private String signIn(String role) {
        var account = provision(role);
        HttpHeaders headers = new HttpHeaders();
        headers.set("Origin", "http://localhost:5173");
        var response = http.postForEntity(
            "/api/v1/auth/sessions",
            new HttpEntity<>(Map.of("login", account.login(), "password", account.password()), headers),
            JsonNode.class
        );
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        return response.getBody().path("accessToken").asText();
    }

    private ResponseEntity<JsonNode> get(String route, String token) {
        HttpHeaders headers = new HttpHeaders();
        if (token != null) headers.setBearerAuth(token);
        return http.exchange(route, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    private static JsonNode success(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().get(HttpHeaders.CACHE_CONTROL)).containsExactly("no-store");
        return response.getBody();
    }

    private static void assertError(ResponseEntity<JsonNode> response, int status, String code) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody().path("errorCode").asText()).isEqualTo(code);
    }

    private static void assertAmounts(
        JsonNode value,
        String cap,
        String settled,
        String holds,
        String remainder
    ) {
        assertThat(value.path("projectCapUsd").asText()).isEqualTo(cap);
        assertThat(value.path("settledUsd").asText()).isEqualTo(settled);
        assertThat(value.path("outstandingHoldsUsd").asText()).isEqualTo(holds);
        assertThat(value.path("remainingAllowanceUsd").asText()).isEqualTo(remainder);
    }

    private static void assertEnvelope(
        JsonNode value,
        String purpose,
        String ceiling,
        String settled,
        String holds,
        String remainder
    ) {
        assertThat(value.path("purpose").asText()).isEqualTo(purpose);
        assertThat(value.path("ceilingUsd").asText()).isEqualTo(ceiling);
        assertThat(value.path("settledUsd").asText()).isEqualTo(settled);
        assertThat(value.path("outstandingHoldsUsd").asText()).isEqualTo(holds);
        assertThat(value.path("remainingAllowanceUsd").asText()).isEqualTo(remainder);
    }

    private static void assertSafeEntry(JsonNode entry) {
        var names = new ArrayList<String>();
        entry.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrder(
            "kind",
            "envelopeId",
            "occurredAt",
            "operationKey",
            "state",
            "provider",
            "modelVersion",
            "inputTokens",
            "outputTokens",
            "reservedMaxUsd",
            "actualSettledUsd"
        );
        assertThat(entry.toString()).doesNotContain(SENSITIVE_MARKER);
    }
}
