package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.talentgraph.ai.aiusage.config.AiBudgetProperties;
import com.talentgraph.ai.aiusage.config.AiBudgetProperties.BudgetAlertLevel;
import com.talentgraph.ai.aiusage.config.AiProviderProperties;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@Tag("postgres-it")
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

    @BeforeEach
    void resetBudgetState() {
        jdbc.update("DELETE FROM cost_entry");
        jdbc.update(
            "UPDATE project_budget SET cap_usd = 100.000000, reconciled = FALSE, execution_gate_enabled = FALSE WHERE id = 1"
        );
    }

    @AfterEach
    void restoreBudgetState() {
        jdbc.update("DELETE FROM cost_entry");
        jdbc.update(
            "UPDATE project_budget SET cap_usd = 100.000000, reconciled = FALSE, execution_gate_enabled = FALSE WHERE id = 1"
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
    }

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
                new BigDecimal("100.000000"),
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

                // 1. Default V7 row has reconciled=FALSE, execution_gate_enabled=FALSE -> BUDGET_NOT_RECONCILED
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

                // 3. Reconciled=TRUE, execution_gate_enabled=TRUE + 100.000000 exposure -> HARD_STOP_100
                jdbc.update(
                    "UPDATE project_budget SET reconciled = TRUE, execution_gate_enabled = TRUE WHERE id = 1"
                );
                insertCostEntry("SETTLED", new BigDecimal("65.000000"), new BigDecimal("60.000000"));
                insertCostEntry("UNCERTAIN", new BigDecimal("25.000000"), null);
                insertCostEntry("HELD", new BigDecimal("15.000000"), null);
                insertCostEntry("RELEASED", new BigDecimal("50.000000"), null);

                ExtractionResponse r3 = paidGateway.extract(req);
                assertThat(r3.gateDenied()).isTrue();
                assertThat(r3.safeErrorCode()).isEqualTo("BUDGET_HARD_STOP_100");
                assertThat(stubHits.get()).isZero();

                // 4. Exposure = 99.999900 (headroom 0.000100 < worst-case cost) -> INSUFFICIENT_BUDGET_HEADROOM
                jdbc.update("DELETE FROM cost_entry");
                insertCostEntry("SETTLED", new BigDecimal("99.999900"), new BigDecimal("99.999900"));
                ExtractionResponse r4 = paidGateway.extract(req);
                assertThat(r4.gateDenied()).isTrue();
                assertThat(r4.safeErrorCode()).isEqualTo("INSUFFICIENT_BUDGET_HEADROOM");
                assertThat(stubHits.get()).isZero();

                // 5. Exposure = 25.000000 (ALERT_25, 75.000000 headroom) -> allowed & succeeds against loopback stub!
                jdbc.update("DELETE FROM cost_entry");
                insertCostEntry("SETTLED", new BigDecimal("30.000000"), new BigDecimal("25.000000"));
                insertCostEntry("RELEASED", new BigDecimal("40.000000"), null);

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
