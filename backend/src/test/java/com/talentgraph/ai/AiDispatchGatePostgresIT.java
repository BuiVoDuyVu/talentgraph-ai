package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.talentgraph.ai.aiusage.config.AiBudgetProperties;
import com.talentgraph.ai.aiusage.config.AiBudgetProperties.BudgetAlertLevel;
import com.talentgraph.ai.aiusage.config.AiProviderProperties;
import com.talentgraph.ai.aiusage.ledger.AiUsageLedger;
import com.talentgraph.ai.aiusage.provider.AiCostEstimator;
import com.talentgraph.ai.aiusage.provider.AiDispatchGate;
import com.talentgraph.ai.aiusage.provider.BudgetGateSnapshotReader;
import com.talentgraph.ai.aiusage.provider.TieredAiProviderGateway;
import com.talentgraph.ai.shared.ports.AiModelRouterPort;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingRequest;
import com.talentgraph.ai.shared.ports.ExtractionProviderPort;
import com.talentgraph.ai.shared.ports.ExtractionProviderPort.ExtractionRequest;
import com.talentgraph.ai.shared.ports.ExtractionProviderPort.ExtractionResponse;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Tag("postgres-it")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
class AiDispatchGatePostgresIT {

    @TempDir
    static Path tempRoot;

    @DynamicPropertySource
    static void isolatedProps(DynamicPropertyRegistry registry) {
        registry.add("app.storage.local-root", () -> tempRoot.resolve("storage").toAbsolutePath().toString());
        registry.add("spring.servlet.multipart.location", () ->
            tempRoot.resolve("storage/multipart-tmp").toAbsolutePath().toString()
        );
        registry.add("app.revocation.journal-path", () ->
            tempRoot.resolve("journal/revocations.log").toAbsolutePath().toString()
        );
        registry.add("app.revocation.checkpoint-path", () ->
            tempRoot.resolve("journal/checkpoint.json").toAbsolutePath().toString()
        );
        registry.add("app.cleanup.auto-execute-async", () -> "false");
        registry.add("app.cleanup.scheduler-enabled", () -> "false");
        registry.add("app.storage.reaper-enabled", () -> "false");
        registry.add("app.processing.scheduler-enabled", () -> "false");
    }

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    AiCostEstimator costEstimator;

    @Autowired
    BudgetGateSnapshotReader liveBudgetReader;

    @Autowired
    ExtractionProviderPort defaultExtractionPort;

    @Autowired
    EmbeddingProviderPort defaultEmbeddingPort;

    @Autowired
    AiModelRouterPort defaultModelRouter;

    @Autowired
    AiUsageLedger ledger;

    @Autowired
    PlatformTransactionManager transactions;

    @BeforeEach
    void resetBudgetState() {
        jdbc.update("DELETE FROM cost_entry");
        jdbc.update(
            "UPDATE project_budget SET cap_usd = 20.000000, reconciled = FALSE, execution_gate_enabled = FALSE WHERE id = 1"
        );
    }

    @AfterEach
    void restoreBudgetState() {
        jdbc.update("DELETE FROM cost_entry");
        jdbc.update(
            "UPDATE project_budget SET cap_usd = 20.000000, reconciled = FALSE, execution_gate_enabled = FALSE WHERE id = 1"
        );
    }

    @Test
    void defaultSpringContextRunsInZeroSpendMockMode() {
        assertThat(defaultModelRouter.activeProviderId()).isEqualTo("mock");
        assertThat(defaultModelRouter.isPaidDispatchConfigured()).isFalse();
        assertThat(defaultModelRouter.activeEmbeddingModelSpace()).isEqualTo("mock:hash-1536:v1:1536");

        ExtractionResponse ext = defaultExtractionPort.extract(
            new ExtractionRequest(
                "Skills: Java, Spring Boot, PostgreSQL",
                0,
                "extract-1",
                "extract-prompt-v1",
                512,
                true,
                true,
                false,
                null
            )
        );
        assertThat(ext.success()).isTrue();
        assertThat(ext.estimatedCostUsd().toPlainString()).isEqualTo("0.000000");

        var emb = defaultEmbeddingPort.embed(
            new EmbeddingRequest(
                "Java Spring Boot PostgreSQL",
                "mock:hash-1536:v1:1536",
                1536,
                true,
                true,
                null
            )
        );
        assertThat(emb.success()).isTrue();
        assertThat(emb.vector()).hasSize(1536);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cost_entry", Integer.class)).isZero();
    }

    @Test
    void paidLedgerCommitsBeforeHttpAndRecordsSettledReleasedAndUncertainWithoutDuplicateCalls()
        throws Exception {
        enableGate();
        try (LedgerStub stub = new LedgerStub(); var gateway = ledgerGateway(stub.address())) {
            var settled = stub.extract(gateway, 200, 101, 13);
            assertThat(settled.success()).isTrue();
            String key = stub.request.get().operationKey();
            assertThat(state(key)).isEqualTo("SETTLED");
            assertThat(
                jdbc.queryForMap(
                    """
                    SELECT billing_ref, model_usage_json->>'inputTokens' AS tokens, actual_settled
                    FROM cost_entry WHERE operation_key = ?
                    """,
                    key
                )
            )
                .containsEntry("billing_ref", "loopback-1")
                .containsEntry("tokens", "101")
                .containsEntry("actual_settled", new BigDecimal("0.000266"));
            assertThat(gateway.extract(stub.request.get()).safeErrorCode()).isEqualTo(
                "DUPLICATE_OPERATION_KEY"
            );
            assertThat(stub.hits.get()).isEqualTo(1);

            assertThat(stub.extract(gateway, 429, 0, 0).safeErrorCode()).isEqualTo("PROVIDER_RATE_LIMITED");
            assertThat(state(stub.request.get().operationKey())).isEqualTo("RELEASED");
            assertThat(stub.extract(gateway, 503, 0, 0).costUncertain()).isTrue();
            assertThat(state(stub.request.get().operationKey())).isEqualTo("UNCERTAIN");
            assertThat(stub.extract(gateway, 200, 0, 0).costUncertain()).isTrue();
            assertThat(state(stub.request.get().operationKey())).isEqualTo("UNCERTAIN");
            assertThat(stub.hits.get()).isEqualTo(4);
            assertThat(stub.committedHits.get()).isEqualTo(4);
        }
    }

    @Test
    void paidLedgerRecordsProviderOverageAndRefusesDispatchFromAnotherTransaction() throws Exception {
        enableGate();
        try (LedgerStub stub = new LedgerStub(); var gateway = ledgerGateway(stub.address())) {
            var denied = new TransactionTemplate(transactions).execute(tx ->
                stub.extract(gateway, 200, 1, 1)
            );
            assertThat(denied).isNotNull();
            assertThat(denied.safeErrorCode()).isEqualTo("BUDGET_GATE_UNAVAILABLE");
            assertThat(stub.hits.get()).isZero();
            var overage = stub.extract(gateway, 200, 100_000, 13);
            assertThat(overage.success()).isTrue();
            assertThat(overage.actualCostUsd()).isGreaterThan(overage.estimatedCostUsd());
            assertThat(state(stub.request.get().operationKey())).isEqualTo("SETTLED");
            assertThat(
                jdbc.queryForObject(
                    "SELECT execution_gate_enabled FROM project_budget WHERE id=1",
                    Boolean.class
                )
            ).isFalse();
            assertThat(gateway.extract(stub.request.get()).safeErrorCode()).isEqualTo(
                "DUPLICATE_OPERATION_KEY"
            );
            assertThat(stub.extract(gateway, 200, 1, 1).gateDenied()).isTrue();
            assertThat(stub.hits.get()).isEqualTo(1);
            assertThat(stub.committedHits.get()).isEqualTo(1);
        }
    }

    @Test
    void nonAiImportAtTheCapBlocksTheNextLoopbackCall() throws Exception {
        enableGate();
        try (LedgerStub stub = new LedgerStub(); var gateway = ledgerGateway(stub.address())) {
            ledger.recordNonAiImport(
                UUID.randomUUID() + ":1",
                null,
                new BigDecimal("20.000000"),
                "test-import",
                "import-1"
            );
            assertThat(stub.extract(gateway, 200, 1, 1).safeErrorCode()).isEqualTo(
                "BUDGET_EXECUTION_GATE_DISABLED"
            );
            assertThat(stub.hits.get()).isZero();
        }
    }

    private String state(String key) {
        return jdbc.queryForObject("SELECT state FROM cost_entry WHERE operation_key = ?", String.class, key);
    }

    @ParameterizedTest
    @ValueSource(strings = { "existing-bill", "invalid bill reference" })
    void billedOverageWithUnusableReferenceFreezesDispatchAndIsNotRetryable(String billingRef)
        throws Exception {
        enableGate();
        String imported = UUID.randomUUID() + ":1";
        ledger.recordNonAiImport(imported, null, new BigDecimal("0.010000"), "openai", "existing-bill");
        try (LedgerStub stub = new LedgerStub(); var gateway = ledgerGateway(stub.address())) {
            var failure = stub.extract(gateway, new StubReply(200, 100_000, 13, billingRef, 0));
            assertThat(failure.success()).isFalse();
            assertThat(failure.retryEligible()).isFalse();
            assertThat(failure.costUncertain()).isTrue();
            assertThat(failure.actualCostUsd()).isNull();
            assertThat(failure.billingRef()).isNull();
            assertThat(failure.safeErrorCode()).isEqualTo("BUDGET_GATE_UNAVAILABLE");
            assertUncertainHold(stub.request.get().operationKey(), failure.estimatedCostUsd());
            assertThat(state(imported)).isEqualTo("SETTLED");
            assertThat(
                jdbc.queryForObject(
                    "SELECT execution_gate_enabled FROM project_budget WHERE id=1",
                    Boolean.class
                )
            ).isFalse();
            assertThat(stub.extract(gateway, 200, 101, 13).safeErrorCode()).isEqualTo(
                "BUDGET_EXECUTION_GATE_DISABLED"
            );
            assertThat(stub.hits.get()).isEqualTo(1);
            assertThat(stub.committedHits.get()).isEqualTo(1);
        }
    }

    @Test
    void emptyProviderBillingReferenceSettlesAsNull() throws Exception {
        enableGate();
        try (LedgerStub stub = new LedgerStub(); var gateway = ledgerGateway(stub.address())) {
            var result = stub.extract(gateway, new StubReply(200, 101, 13, "", 0));
            assertThat(result.success()).isTrue();
            assertThat(result.costUncertain()).isFalse();
            assertThat(result.billingRef()).isNull();
            assertThat(
                jdbc.queryForMap(
                    "SELECT state, actual_settled, billing_ref FROM cost_entry WHERE operation_key = ?",
                    stub.request.get().operationKey()
                )
            )
                .containsEntry("state", "SETTLED")
                .containsEntry("actual_settled", new BigDecimal("0.000266"))
                .containsEntry("billing_ref", null);
            assertThat(stub.committedHits.get()).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 408, 409, 422, 499 })
    void oversizedAmbiguousClientResponsesRetainTheFullHold(int status) throws Exception {
        enableGate();
        try (LedgerStub stub = new LedgerStub(); var gateway = ledgerGateway(stub.address())) {
            var result = stub.extract(gateway, new StubReply(status, 0, 0, null, 40_000));
            assertThat(result.safeErrorCode()).isEqualTo("RESPONSE_TOO_LARGE");
            assertThat(result.costUncertain()).isTrue();
            assertThat(result.actualCostUsd()).isNull();
            assertThat(result.estimatedCostUsd()).isPositive();
            assertUncertainHold(stub.request.get().operationKey(), result.estimatedCostUsd());
            assertThat(stub.committedHits.get()).isEqualTo(1);
        }
    }

    private void assertUncertainHold(String key, BigDecimal reserve) {
        assertThat(
            jdbc.queryForMap(
                """
                SELECT state, reserved_max, actual_settled, billing_ref FROM cost_entry WHERE operation_key = ?
                """,
                key
            )
        )
            .containsEntry("state", "UNCERTAIN")
            .containsEntry("reserved_max", reserve)
            .containsEntry("actual_settled", null)
            .containsEntry("billing_ref", null);
    }

    private void enableGate() {
        jdbc.update(
            "UPDATE project_budget SET reconciled = TRUE, execution_gate_enabled = TRUE WHERE id = 1"
        );
    }

    private TieredAiProviderGateway ledgerGateway(String endpoint) {
        var budget = new AiBudgetProperties(
            "openai",
            true,
            new BigDecimal("20.000000"),
            "gpt-4o-mini",
            "text-embedding-3-small",
            1536
        );
        var provider = new AiProviderProperties(
            endpoint,
            5_000,
            32_768,
            2_048,
            false,
            "gpt-4o",
            new BigDecimal("0.10"),
            new BigDecimal("0.000002"),
            new BigDecimal("0.000003"),
            new BigDecimal("0.000010"),
            new BigDecimal("0.000030"),
            new BigDecimal("0.00000002"),
            BigDecimal.ZERO
        );
        var environment = new MockEnvironment().withProperty("OPENAI_API_KEY", "sk-pg-it-loopback-only");
        environment.setActiveProfiles("postgres-it");
        return TieredAiProviderGateway.createIsolated(
            budget,
            provider,
            costEstimator,
            liveBudgetReader,
            environment,
            objectMapper,
            ledger
        );
    }

    private final class LedgerStub implements AutoCloseable {

        private final HttpServer server;
        private final AtomicInteger hits = new AtomicInteger();
        private final AtomicInteger committedHits = new AtomicInteger();
        private final AtomicReference<ExtractionRequest> request = new AtomicReference<>();
        private final AtomicReference<StubReply> reply = new AtomicReference<>();

        LedgerStub() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/v1/chat/completions", this::respond);
            server.start();
        }

        String address() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        ExtractionResponse extract(TieredAiProviderGateway gateway, int status, int input, int output) {
            return extract(gateway, new StubReply(status, input, output, null, 0));
        }

        ExtractionResponse extract(TieredAiProviderGateway gateway, StubReply response) {
            request.set(
                new ExtractionRequest(
                    "Skills: Java",
                    0,
                    "extract-1",
                    "extract-prompt-v1",
                    512,
                    true,
                    true,
                    false,
                    UUID.randomUUID() + ":1"
                )
            );
            reply.set(response);
            return gateway.extract(request.get());
        }

        private void respond(HttpExchange exchange) throws IOException {
            int hit = hits.incrementAndGet();
            String key = request.get().operationKey();
            var visible = new TransactionTemplate(transactions).execute(tx -> {
                jdbc.queryForObject(
                    "SELECT id FROM project_budget WHERE id=1 FOR UPDATE NOWAIT",
                    Integer.class
                );
                return state(key);
            });
            if ("DISPATCHING".equals(visible)) committedHits.incrementAndGet();
            var response = reply.get();
            byte[] bytes = payload(response, hit);
            try (exchange) {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(response.status(), bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        }

        private byte[] payload(StubReply response, int hit) throws IOException {
            if (response.padding() > 0) {
                return new byte[response.padding()];
            }
            return objectMapper.writeValueAsBytes(
                Map.of(
                    "id",
                    response.billingRef() == null ? "loopback-" + hit : response.billingRef(),
                    "choices",
                    List.of(Map.of("finish_reason", "stop", "message", Map.of("content", "{}"))),
                    "usage",
                    Map.of("prompt_tokens", response.input(), "completion_tokens", response.output())
                )
            );
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }

    private record StubReply(int status, int input, int output, String billingRef, int padding) {}

    @Test
    void livePostgresBudgetAndCostEntryHeadroomEnforcesFailClosedGateAndLoopbackDispatch() throws Exception {
        AtomicInteger stubHits = new AtomicInteger();
        ExecutorService serverPool = Executors.newCachedThreadPool();
        HttpServer stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.setExecutor(serverPool);
        stub.createContext("/v1/chat/completions", exchange -> {
            stubHits.incrementAndGet();
            String content =
                "{\"suggestions\":[{\"factType\":\"SKILL\",\"value\":\"Java\"," +
                "\"originalTerm\":\"Java\",\"quote\":\"Java\",\"lineIndex\":0}]," +
                "\"unknownFields\":[\"EXPERIENCE\",\"EDUCATION\",\"PROJECT\",\"CERTIFICATE\",\"LANGUAGE\"]}";
            String payload = objectMapper.writeValueAsString(
                Map.of(
                    "id",
                    "chatcmpl-pg-it-1",
                    "choices",
                    List.of(Map.of("finish_reason", "stop", "message", Map.of("content", content))),
                    "usage",
                    Map.of("prompt_tokens", 1001, "completion_tokens", 13)
                )
            );
            byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        stub.start();

        try {
            String baseUrl = "http://127.0.0.1:" + stub.getAddress().getPort();
            AiBudgetProperties paidBudget = new AiBudgetProperties(
                "openai",
                true,
                new BigDecimal("20.000000"),
                "gpt-4o-mini",
                "text-embedding-3-small",
                1536
            );
            AiProviderProperties paidProps = new AiProviderProperties(
                baseUrl,
                5_000,
                32_768,
                2_048,
                false,
                "gpt-4o",
                new BigDecimal("0.10"),
                new BigDecimal("0.000002"),
                new BigDecimal("0.000003"),
                new BigDecimal("0.000010"),
                new BigDecimal("0.000030"),
                new BigDecimal("0.00000002"),
                BigDecimal.ZERO
            );
            MockEnvironment pgEnv = new MockEnvironment().withProperty(
                "OPENAI_API_KEY",
                "sk-pg-it-loopback-only"
            );
            pgEnv.setActiveProfiles("postgres-it");

            try (
                TieredAiProviderGateway paidGateway = TieredAiProviderGateway.createIsolated(
                    paidBudget,
                    paidProps,
                    costEstimator,
                    liveBudgetReader,
                    pgEnv,
                    objectMapper
                )
            ) {
                ExtractionRequest req = new ExtractionRequest(
                    "Skills: Java, Spring Boot",
                    0,
                    "extract-1",
                    "extract-prompt-v1",
                    512,
                    true,
                    true,
                    false,
                    "pg-it-op-1"
                );

                // 1. The migrated budget keeps both gates disabled until reconciliation.
                ExtractionResponse r1 = paidGateway.extract(req);
                assertThat(r1.gateDenied()).isTrue();
                assertThat(r1.retryEligible()).isFalse();
                assertThat(r1.safeErrorCode()).isEqualTo("BUDGET_NOT_RECONCILED");
                assertThat(stubHits.get()).isZero();

                // 2. Reconciled=TRUE, execution_gate_enabled=FALSE -> BUDGET_EXECUTION_GATE_DISABLED
                jdbc.update(
                    "UPDATE project_budget SET reconciled = TRUE, execution_gate_enabled = FALSE WHERE id = 1"
                );
                ExtractionResponse r2 = paidGateway.extract(req);
                assertThat(r2.gateDenied()).isTrue();
                assertThat(r2.safeErrorCode()).isEqualTo("BUDGET_EXECUTION_GATE_DISABLED");
                assertThat(stubHits.get()).isZero();

                // 3. Settled, uncertain and held exposure reaches the exact USD 20 cap.
                jdbc.update(
                    "UPDATE project_budget SET reconciled = TRUE, execution_gate_enabled = TRUE WHERE id = 1"
                );
                insertCostEntry("SETTLED", new BigDecimal("13.000000"), new BigDecimal("12.000000"));
                insertCostEntry("UNCERTAIN", new BigDecimal("5.000000"), null);
                insertCostEntry("HELD", new BigDecimal("3.000000"), null);
                insertCostEntry("RELEASED", new BigDecimal("10.000000"), null);

                ExtractionResponse r3 = paidGateway.extract(req);
                assertThat(r3.gateDenied()).isTrue();
                assertThat(r3.safeErrorCode()).isEqualTo("BUDGET_HARD_STOP_100");
                assertThat(stubHits.get()).isZero();

                // 4. USD 0.000100 in headroom cannot cover the worst-case call cost.
                jdbc.update("DELETE FROM cost_entry");
                insertCostEntry("SETTLED", new BigDecimal("19.999900"), new BigDecimal("19.999900"));
                ExtractionResponse r4 = paidGateway.extract(req);
                assertThat(r4.gateDenied()).isTrue();
                assertThat(r4.safeErrorCode()).isEqualTo("INSUFFICIENT_BUDGET_HEADROOM");
                assertThat(stubHits.get()).isZero();

                // 5. USD 5 of exposure reaches ALERT_25 and leaves sufficient headroom.
                jdbc.update("DELETE FROM cost_entry");
                insertCostEntry("SETTLED", new BigDecimal("6.000000"), new BigDecimal("5.000000"));
                insertCostEntry("RELEASED", new BigDecimal("8.000000"), null);

                AiDispatchGate.GateDecision decision = paidGateway.previewExtractionGate(req);
                assertThat(decision.allowed()).isTrue();
                assertThat(decision.alertLevel()).isEqualTo(BudgetAlertLevel.ALERT_25);

                ExtractionResponse r5 = paidGateway.extract(req);
                assertThat(r5.success()).isTrue();
                assertThat(r5.billingRef()).isEqualTo("chatcmpl-pg-it-1");
                assertThat(r5.actualCostUsd().toPlainString()).isEqualTo("0.002246");
                assertThat(stubHits.get()).isEqualTo(1);
            }
        } finally {
            stub.stop(0);
            serverPool.shutdownNow();
        }
    }

    private void insertCostEntry(String state, BigDecimal reservedMax, BigDecimal actualSettled) {
        jdbc.update(
            """
            INSERT INTO cost_entry (id, project_id, operation_key, kind, state, reserved_max, actual_settled)
            VALUES (?, 1, ?, 'EXTRACTION', ?, ?, ?)
            """,
            UUID.randomUUID(),
            UUID.randomUUID() + ":1",
            state,
            reservedMax,
            actualSettled
        );
    }
}
