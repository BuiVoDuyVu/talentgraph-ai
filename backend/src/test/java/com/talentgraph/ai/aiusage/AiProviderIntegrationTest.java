package com.talentgraph.ai.aiusage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.talentgraph.ai.aiusage.config.AiBudgetProperties;
import com.talentgraph.ai.aiusage.config.AiProviderProperties;
import com.talentgraph.ai.aiusage.provider.AiCostEstimator;
import com.talentgraph.ai.aiusage.provider.AiDispatchGate;
import com.talentgraph.ai.aiusage.provider.BudgetGateSnapshotReader;
import com.talentgraph.ai.aiusage.provider.BudgetGateSnapshotReader.BudgetSnapshot;
import com.talentgraph.ai.aiusage.provider.TieredAiProviderGateway;
import com.talentgraph.ai.resumes.parsing.ParserProperties;
import com.talentgraph.ai.resumes.parsing.PiiRedactor;
import com.talentgraph.ai.resumes.parsing.SafeDocumentParser;
import com.talentgraph.ai.shared.ports.AiExecutionTier;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingRequest;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingResponse;
import com.talentgraph.ai.shared.ports.ExtractionProviderPort.ExtractionRequest;
import com.talentgraph.ai.shared.ports.ExtractionProviderPort.ExtractionResponse;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.env.MockEnvironment;

class AiProviderIntegrationTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AiCostEstimator costEstimator = new AiCostEstimator();

    @EnableConfigurationProperties(AiProviderProperties.class)
    static class ProviderPropsConfig {}

    private final ApplicationContextRunner propsRunner = new ApplicationContextRunner().withUserConfiguration(
        ProviderPropsConfig.class
    );

    @Test
    void providerPropertiesUseSafeDefaultsWithNullTariffsAndAcceptVerifiedZeroEmbeddingOutputRate() {
        propsRunner
            .withPropertyValues("app.ai.provider.embedding-output-rate-usd=0")
            .run(ctx -> {
                assertThat(ctx).hasNotFailed();
                AiProviderProperties props = ctx.getBean(AiProviderProperties.class);
                assertThat(props.apiBaseUrl()).isEqualTo("https://api.openai.com");
                assertThat(props.requestTimeoutMs()).isEqualTo(25_000);
                assertThat(props.maxResponseBytes()).isEqualTo(32_768);
                assertThat(props.maxOutputTokens()).isEqualTo(2_048);
                assertThat(props.level3FallbackEnabled()).isFalse();
                assertThat(props.level3Model()).isEqualTo("gpt-4o");
                assertThat(props.taxFeeBufferRatio().toPlainString()).isEqualTo("0.10");
                assertThat(props.extractionInputRateUsd()).isNull();
                assertThat(props.extractionOutputRateUsd()).isNull();
                assertThat(props.embeddingInputRateUsd()).isNull();
                assertThat(props.embeddingOutputRateUsd()).isEqualByComparingTo(BigDecimal.ZERO);
            });
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "app.ai.provider.request-timeout-ms=25001",
            "app.ai.provider.request-timeout-ms=500",
            "app.ai.provider.max-response-bytes=32769",
            "app.ai.provider.max-output-tokens=2049",
            "app.ai.provider.tax-fee-buffer-ratio=0.51",
            "app.ai.provider.tax-fee-buffer-ratio=-0.01",
            "app.ai.provider.extraction-input-rate-usd=0",
            "app.ai.provider.extraction-output-rate-usd=0",
            "app.ai.provider.level3-input-rate-usd=0",
            "app.ai.provider.level3-output-rate-usd=0",
            "app.ai.provider.embedding-input-rate-usd=0",
            "app.ai.provider.extraction-input-rate-usd=-0.000001",
            "app.ai.provider.embedding-output-rate-usd=-0.000001",
            "app.ai.provider.api-base-url=https://demo@example.invalid",
            "app.ai.provider.api-base-url=https://api.openai.com/v1",
            "app.ai.provider.api-base-url=https://api.openai.com?foo=bar",
            "app.ai.provider.api-base-url=https://api.openai.com:99999",
            "app.ai.provider.api-base-url=https://api.openai.com:0",
            "app.ai.provider.api-base-url=https://api.openai.com:",
            "app.ai.provider.api-base-url=ftp://api.openai.com",
        }
    )
    void rejectsUnsafeProviderPropertiesDuringBinding(String property) {
        String[] setting = property.split("=", 2);
        Binder binder = new Binder(new MapConfigurationPropertySource(Map.of(setting[0], setting[1])));
        assertThatThrownBy(() -> binder.bind("app.ai.provider", AiProviderProperties.class)).isInstanceOf(
            BindException.class
        );
    }

    @Test
    void costEstimatorMatchesExactTg007WorkedExampleAndCeilingRounding() {
        BigDecimal reserved = costEstimator.estimateWorstCaseUsd(
            1001,
            new BigDecimal("0.000002"),
            13,
            new BigDecimal("0.000003"),
            new BigDecimal("0.10")
        );
        assertThat(reserved.toPlainString()).isEqualTo("0.002246");

        BigDecimal exact = costEstimator.estimateWorstCaseUsd(
            1000,
            new BigDecimal("0.000002"),
            0,
            BigDecimal.ZERO,
            BigDecimal.ZERO
        );
        assertThat(exact.toPlainString()).isEqualTo("0.002000");

        assertThatThrownBy(() ->
            costEstimator.estimateWorstCaseUsd(100, null, 10, BigDecimal.ZERO, new BigDecimal("0.10"))
        ).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() ->
            costEstimator.estimateWorstCaseUsd(
                -1,
                new BigDecimal("0.000002"),
                10,
                BigDecimal.ZERO,
                new BigDecimal("0.10")
            )
        ).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() ->
            costEstimator.estimateWorstCaseUsd(
                100,
                new BigDecimal("-0.000001"),
                10,
                BigDecimal.ZERO,
                new BigDecimal("0.10")
            )
        ).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() ->
            new ExtractionRequest("Skills: Java", 0, "x".repeat(201), "p1", 512, true, true, false, null)
        ).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() ->
            new ExtractionRequest(
                "Skills: Java",
                0,
                "extract-1",
                "p".repeat(201),
                512,
                true,
                true,
                false,
                null
            )
        ).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void mockExtractionExtractsBothCuratedSyntheticFixturesWithUniqueVerbatimQuotes() throws Exception {
        SafeDocumentParser parser = new SafeDocumentParser(defaultParserProperties(), new PiiRedactor());
        try (TieredAiProviderGateway gateway = buildMockGateway()) {
            byte[] backendPdf = new ClassPathResource(
                "fixtures/synthetic/synthetic-candidate-backend-intern.pdf"
            ).getContentAsByteArray();
            SafeDocumentParser.ParseResult pdfParsed = parser.parseBytes(backendPdf, "application/pdf");
            assertThat(pdfParsed.success()).isTrue();

            ExtractionResponse pdfResp = gateway.extract(
                new ExtractionRequest(
                    pdfParsed.redactedWindow().windowText(),
                    pdfParsed.redactedWindow().baseOffsetCp(),
                    "extract-1",
                    "extract-prompt-v1",
                    1024,
                    true,
                    true,
                    false,
                    null
                )
            );

            assertThat(pdfResp.success()).isTrue();
            assertThat(pdfResp.gateDenied()).isFalse();
            assertThat(pdfResp.providerId()).isEqualTo("mock");
            assertThat(pdfResp.modelVersion()).isEqualTo("mock:extract-v1");
            assertThat(pdfResp.executionTier()).isEqualTo(AiExecutionTier.LEVEL_2_COST_EFFICIENT_AI);
            assertThat(pdfResp.estimatedCostUsd().toPlainString()).isEqualTo("0.000000");
            assertThat(pdfResp.actualCostUsd().toPlainString()).isEqualTo("0.000000");
            assertThat(pdfResp.costUncertain()).isFalse();
            assertThat(pdfResp.rawModelJson().getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(
                32_768
            );

            JsonNode pdfJson = objectMapper.readTree(pdfResp.rawModelJson());
            assertClosedProviderSchemaAndUniqueQuotes(pdfJson, pdfParsed.redactedWindow().windowText());

            Set<String> pdfSkills = collectValuesOfType(pdfJson, "SKILL");
            assertThat(pdfSkills).contains("Java", "Spring Boot", "PostgreSQL", "SQL", "Docker", "Git");
            assertThat(pdfSkills).doesNotContain("Spring Framework", "JavaScript");
            assertThat(collectValuesOfType(pdfJson, "EXPERIENCE")).isNotEmpty();
            assertThat(collectValuesOfType(pdfJson, "EDUCATION")).isNotEmpty();
            assertThat(collectUnknownFields(pdfJson)).contains("PROJECT", "CERTIFICATE", "LANGUAGE");

            byte[] fullstackDocx = new ClassPathResource(
                "fixtures/synthetic/synthetic-candidate-fullstack-intern.docx"
            ).getContentAsByteArray();
            SafeDocumentParser.ParseResult docxParsed = parser.parseBytes(
                fullstackDocx,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            );
            assertThat(docxParsed.success()).isTrue();

            ExtractionResponse docxResp = gateway.extract(
                new ExtractionRequest(
                    docxParsed.redactedWindow().windowText(),
                    docxParsed.redactedWindow().baseOffsetCp(),
                    "extract-1",
                    "extract-prompt-v1",
                    1024,
                    true,
                    true,
                    true,
                    null
                )
            );

            assertThat(docxResp.success()).isTrue();
            assertThat(docxResp.executionTier()).isEqualTo(AiExecutionTier.LEVEL_2_COST_EFFICIENT_AI);
            JsonNode docxJson = objectMapper.readTree(docxResp.rawModelJson());
            assertClosedProviderSchemaAndUniqueQuotes(docxJson, docxParsed.redactedWindow().windowText());

            Set<String> docxSkills = collectValuesOfType(docxJson, "SKILL");
            assertThat(docxSkills).contains(
                "TypeScript",
                "React",
                "Tailwind CSS",
                "Java",
                "PostgreSQL",
                "REST APIs"
            );
            assertThat(docxSkills).doesNotContain("JavaScript", "SQL");
            assertThat(collectValuesOfType(docxJson, "PROJECT")).isNotEmpty();
            assertThat(collectValuesOfType(docxJson, "EDUCATION")).isNotEmpty();
            assertThat(collectUnknownFields(docxJson)).contains("EXPERIENCE", "CERTIFICATE", "LANGUAGE");
        } finally {
            parser.shutdown();
        }
    }

    @Test
    void mockExtractionAvoidsFilenameAndLowercaseGoFalsePositivesHandlesRepeatsAndRespectsMaxOutputTokens()
        throws Exception {
        try (TieredAiProviderGateway gateway = buildMockGateway()) {
            String window = """
                🧪 ████████████████████ uses SQL
                Skills: Spring Framework, JavaScript, C++, C#, Node.js, Go, İstanbul-tested PostgreSQL
                Notes: Edited server.js, schema.sql, Main.java, styles.css, index.html, React.js to go-to-market and go live
                Experience: Built ████████████ internal tooling
                Education: B.Sc. Computer Science
                Repeated: Rust, Rust, Rust
                MaskedRepeat: Docker ████ Docker
                """;

            ExtractionResponse resp = gateway.extract(
                new ExtractionRequest(
                    window,
                    0,
                    "extract-1",
                    "extract-prompt-v1",
                    1024,
                    true,
                    true,
                    false,
                    null
                )
            );
            assertThat(resp.success()).isTrue();

            JsonNode json = objectMapper.readTree(resp.rawModelJson());
            assertClosedProviderSchemaAndUniqueQuotes(json, window);

            Set<String> skills = collectValuesOfType(json, "SKILL");
            assertThat(skills).contains(
                "SQL",
                "Spring Framework",
                "JavaScript",
                "C++",
                "C#",
                "Node.js",
                "Go",
                "PostgreSQL"
            );
            assertThat(skills).doesNotContain(
                "Spring Boot",
                "Java",
                "js",
                "java",
                "css",
                "html",
                "React",
                "go"
            );
            assertThat(collectValuesOfType(json, "EXPERIENCE")).isEmpty();
            assertThat(collectValuesOfType(json, "EDUCATION")).containsExactly("B.Sc. Computer Science");

            // Strict maxOutputTokens=64 cap (<= 256 UTF-8 bytes)
            ExtractionResponse tightlyBounded = gateway.extract(
                new ExtractionRequest(
                    window,
                    0,
                    "extract-1",
                    "extract-prompt-v1",
                    64,
                    true,
                    true,
                    false,
                    null
                )
            );
            assertThat(tightlyBounded.success()).isTrue();
            assertThat(
                tightlyBounded.rawModelJson().getBytes(StandardCharsets.UTF_8).length
            ).isLessThanOrEqualTo(256);
            assertThat(tightlyBounded.outputTokens()).isLessThanOrEqualTo(64);
        }
    }

    @Test
    void mockEmbeddingImplementsExactTg007Sha256BucketFormulaAndEnforcesAllEmbeddingGates() throws Exception {
        try (TieredAiProviderGateway gateway = buildMockGateway()) {
            String activeSpace = gateway.activeEmbeddingModelSpace();
            assertThat(activeSpace).isEqualTo("mock:hash-1536:v1:1536");
            assertThat(gateway.activeEmbeddingDimensions()).isEqualTo(1536);

            EmbeddingResponse singleResp = gateway.embed(
                new EmbeddingRequest("Java", activeSpace, 1536, true, true, null)
            );
            assertThat(singleResp.success()).isTrue();
            assertThat(singleResp.providerId()).isEqualTo("mock");
            assertThat(singleResp.modelSpace()).isEqualTo(activeSpace);
            assertThat(singleResp.estimatedCostUsd().toPlainString()).isEqualTo("0.000000");

            byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                "Java".getBytes(StandardCharsets.UTF_8)
            );
            long unsigned32 =
                ((long) (digest[0] & 0xFF) << 24) |
                ((long) (digest[1] & 0xFF) << 16) |
                ((long) (digest[2] & 0xFF) << 8) |
                ((long) (digest[3] & 0xFF));
            int expectedBucket = (int) (unsigned32 % 1536);

            float[] singleVec = singleResp.vector();
            assertThat(singleVec).hasSize(1536);
            assertThat(singleVec[expectedBucket]).isCloseTo(1.0f, within(1e-6f));

            EmbeddingResponse r1 = gateway.embed(
                new EmbeddingRequest(
                    "Java Spring Boot PostgreSQL Docker",
                    activeSpace,
                    1536,
                    true,
                    true,
                    null
                )
            );
            EmbeddingResponse r2 = gateway.embed(
                new EmbeddingRequest(
                    "Java   Spring\tBoot\nPostgreSQL Docker",
                    activeSpace,
                    1536,
                    true,
                    true,
                    null
                )
            );
            assertThat(r1.success()).isTrue();
            assertThat(r1.vector()).containsExactly(r2.vector());
            double normSq = 0.0;
            for (float f : r1.vector()) {
                assertThat(Float.isFinite(f)).isTrue();
                normSq += (double) f * (double) f;
            }
            assertThat(Math.sqrt(normSq)).isCloseTo(1.0, within(1e-5));

            assertThat(
                gateway
                    .embed(new EmbeddingRequest("   \t\n  ", activeSpace, 1536, true, true, null))
                    .safeErrorCode()
            ).isEqualTo("EMPTY_EMBEDDING_INPUT");
            assertThat(
                gateway
                    .embed(new EmbeddingRequest("Java", activeSpace, 1536, false, true, null))
                    .safeErrorCode()
            ).isEqualTo("STAGE1_NOT_ELIGIBLE");
            assertThat(
                gateway
                    .embed(new EmbeddingRequest("Java", activeSpace, 1536, true, false, null))
                    .safeErrorCode()
            ).isEqualTo("SYNTHETIC_PROVENANCE_UNVERIFIED");
            assertThat(
                gateway
                    .embed(new EmbeddingRequest("Java", activeSpace, 768, true, true, null))
                    .safeErrorCode()
            ).isEqualTo("EMBEDDING_DIMENSION_MISMATCH");
            assertThat(
                gateway
                    .embed(new EmbeddingRequest("a".repeat(32_769), activeSpace, 1536, true, true, null))
                    .safeErrorCode()
            ).isEqualTo("INVALID_INPUT_BOUNDS");

            EmbeddingResponse wrongSpace = gateway.embed(
                new EmbeddingRequest("Java", "openai:text-embedding-3-small:v1:1536", 1536, true, true, null)
            );
            assertThat(wrongSpace.gateDenied()).isTrue();
            assertThat(wrongSpace.retryEligible()).isFalse();
            assertThat(wrongSpace.safeErrorCode()).isEqualTo("MODEL_SPACE_MISMATCH");
        }
    }

    @Test
    void dispatchGateFailsClosedForStage1ProvenanceKeyFormatProfilesTariffsBudgetAndWireTokenBound() {
        try (TieredAiProviderGateway mockGateway = buildMockGateway()) {
            ExtractionResponse stage1Denied = mockGateway.extract(
                new ExtractionRequest("Skills: Java", 0, "extract-1", "p1", 512, false, true, false, null)
            );
            assertThat(stage1Denied.gateDenied()).isTrue();
            assertThat(stage1Denied.retryEligible()).isFalse();
            assertThat(stage1Denied.safeErrorCode()).isEqualTo("STAGE1_NOT_ELIGIBLE");
            assertThat(stage1Denied.executionTier()).isEqualTo(AiExecutionTier.LEVEL_0_DETERMINISTIC_RULES);

            assertThat(
                mockGateway
                    .extract(
                        new ExtractionRequest(
                            "Skills: Java",
                            0,
                            "extract-1",
                            "p1",
                            512,
                            true,
                            false,
                            false,
                            null
                        )
                    )
                    .safeErrorCode()
            ).isEqualTo("SYNTHETIC_PROVENANCE_UNVERIFIED");
            assertThat(
                mockGateway
                    .extract(
                        new ExtractionRequest(
                            "Skills: Java",
                            0,
                            "extract-2",
                            "p1",
                            512,
                            true,
                            true,
                            false,
                            null
                        )
                    )
                    .safeErrorCode()
            ).isEqualTo("UNSUPPORTED_SCHEMA_VERSION");
            assertThat(
                mockGateway
                    .extract(
                        new ExtractionRequest(
                            "Skills: Java\r\nExperience: Test",
                            0,
                            "extract-1",
                            "p1",
                            512,
                            true,
                            true,
                            false,
                            null
                        )
                    )
                    .safeErrorCode()
            ).isEqualTo("UNNORMALIZED_LINE_ENDINGS");
        }

        // Paid dispatch disabled
        try (
            var gw = buildOpenAiGateway(
                "https://api.openai.com",
                false,
                false,
                true,
                true,
                BigDecimal.ZERO,
                new String[] { "test" },
                "sk-dummy-not-sent",
                25_000
            )
        ) {
            assertThat(gw.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                "PAID_DISPATCH_DISABLED"
            );
        }

        // Missing API key
        try (
            var gw = buildOpenAiGateway(
                "https://api.openai.com",
                true,
                false,
                true,
                true,
                BigDecimal.ZERO,
                new String[] { "test" },
                null,
                25_000
            )
        ) {
            assertThat(gw.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                "OPENAI_API_KEY_MISSING"
            );
        }

        // Malformed API key (\r\n, space, UTF-8 BOM) -> OPENAI_API_KEY_INVALID without leaking secret!
        for (String badKey : List.of(
            "sk-secret\r\nInjected: true",
            "sk-secret with space",
            "\uFEFFsk-secret-bom",
            " dummy",
            "dummy\n"
        )) {
            try (
                var gw = buildOpenAiGateway(
                    "https://api.openai.com",
                    true,
                    false,
                    true,
                    true,
                    BigDecimal.ZERO,
                    new String[] { "test" },
                    badKey,
                    25_000
                )
            ) {
                ExtractionResponse resp = gw.extract(validExtractionRequest());
                assertThat(resp.gateDenied()).isTrue();
                assertThat(resp.safeErrorCode()).isEqualTo("OPENAI_API_KEY_INVALID");
                assertThat(resp.safeErrorCode()).doesNotContain("sk-");
            }
        }

        // Non-HTTPS remote URL & mixed prod,test profiles rejected; null/malformed URIs return false cleanly
        try (
            var gw = buildOpenAiGateway(
                "http://api.openai.com",
                true,
                false,
                true,
                true,
                BigDecimal.ZERO,
                new String[] { "test" },
                "sk-dummy-not-sent",
                25_000
            )
        ) {
            assertThat(gw.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                "INSECURE_PROVIDER_ENDPOINT"
            );
        }
        try (
            var gw = buildOpenAiGateway(
                "http://127.0.0.1:18080",
                true,
                false,
                true,
                true,
                BigDecimal.ZERO,
                new String[] { "prod", "test" },
                "sk-dummy-not-sent",
                25_000
            )
        ) {
            assertThat(gw.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                "INSECURE_PROVIDER_ENDPOINT"
            );
        }

        MockEnvironment testEnv = new MockEnvironment().withProperty("OPENAI_API_KEY", "sk-dummy-not-sent");
        testEnv.setActiveProfiles("test");
        AiBudgetProperties paidBudget = new AiBudgetProperties(
            "openai",
            true,
            new BigDecimal("20.000000"),
            "gpt-4o-mini",
            "text-embedding-3-small",
            1536
        );
        AiProviderProperties ratedProps = ratedProviderProps("https://api.openai.com", 25_000, false);

        AiDispatchGate directGate = new AiDispatchGate(
            paidBudget,
            ratedProps,
            costEstimator,
            () -> Optional.of(new BudgetSnapshot(new BigDecimal("20.000000"), true, true, BigDecimal.ZERO)),
            testEnv
        );
        assertThat(directGate.isEndpointTransportAllowed(null)).isFalse();
        assertThat(directGate.isEndpointTransportAllowed("   ")).isFalse();
        assertThat(directGate.isEndpointTransportAllowed("not a valid uri :::")).isFalse();
        assertThat(directGate.isEndpointTransportAllowed("api.openai.com")).isFalse();
        assertThat(
            directGate
                .admitExtraction(validExtractionRequest(), AiExecutionTier.LEVEL_3_STRONGER_FALLBACK_AI, () ->
                    "{}"
                )
                .safeErrorCode()
        ).isEqualTo("LEVEL3_FALLBACK_DISABLED");

        // Missing tariff rates
        AiProviderProperties noTariffProps = new AiProviderProperties(
            "https://api.openai.com",
            25_000,
            32_768,
            2_048,
            false,
            "gpt-4o",
            new BigDecimal("0.10"),
            null,
            null,
            null,
            null,
            null,
            null
        );
        try (
            var gw = TieredAiProviderGateway.createIsolated(
                paidBudget,
                noTariffProps,
                costEstimator,
                () ->
                    Optional.of(new BudgetSnapshot(new BigDecimal("20.000000"), true, true, BigDecimal.ZERO)),
                testEnv,
                objectMapper
            )
        ) {
            assertThat(gw.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                "UNVERIFIED_TARIFF_RATES"
            );
        }

        // Unreconciled, gate disabled, HARD_STOP_100, low headroom, scale>6 cap, DB unavailable
        try (
            var gw = buildOpenAiGateway(
                "https://api.openai.com",
                true,
                false,
                false,
                true,
                BigDecimal.ZERO,
                new String[] { "test" },
                "sk-dummy-not-sent",
                25_000
            )
        ) {
            assertThat(gw.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                "BUDGET_NOT_RECONCILED"
            );
        }
        try (
            var gw = buildOpenAiGateway(
                "https://api.openai.com",
                true,
                false,
                true,
                false,
                BigDecimal.ZERO,
                new String[] { "test" },
                "sk-dummy-not-sent",
                25_000
            )
        ) {
            assertThat(gw.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                "BUDGET_EXECUTION_GATE_DISABLED"
            );
        }
        try (
            var gw = buildOpenAiGateway(
                "https://api.openai.com",
                true,
                false,
                true,
                true,
                new BigDecimal("20.000000"),
                new String[] { "test" },
                "sk-dummy-not-sent",
                25_000
            )
        ) {
            assertThat(gw.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                "BUDGET_HARD_STOP_100"
            );
        }
        try (
            var gw = buildOpenAiGateway(
                "https://api.openai.com",
                true,
                false,
                true,
                true,
                new BigDecimal("19.999999"),
                new String[] { "test" },
                "sk-dummy-not-sent",
                25_000
            )
        ) {
            assertThat(gw.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                "INSUFFICIENT_BUDGET_HEADROOM"
            );
        }
        try (
            var gw = TieredAiProviderGateway.createIsolated(
                paidBudget,
                ratedProps,
                costEstimator,
                () ->
                    Optional.of(
                        new BudgetSnapshot(new BigDecimal("19.0000001"), true, true, BigDecimal.ZERO)
                    ),
                testEnv,
                objectMapper
            )
        ) {
            assertThat(gw.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                "BUDGET_STATE_INVALID"
            );
        }
        try (
            var gw = TieredAiProviderGateway.createIsolated(
                paidBudget,
                ratedProps,
                costEstimator,
                () -> {
                    throw new DataAccessResourceFailureException("db unreachable");
                },
                testEnv,
                objectMapper
            )
        ) {
            assertThat(gw.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                "BUDGET_GATE_UNAVAILABLE"
            );
        }

        // HIGH-2 regression: 4,000 short lines (8,000 raw cp -> > 34,000 formatted wire bytes) MUST be reflected in worst-case bound!
        String fourThousandLines = "a\n".repeat(3999) + "a"; // 7999 code points
        try (
            var gw = buildOpenAiGateway(
                "https://api.openai.com",
                true,
                false,
                true,
                true,
                BigDecimal.ZERO,
                new String[] { "test" },
                "sk-dummy-not-sent",
                25_000
            )
        ) {
            AiDispatchGate.GateDecision multiLineDecision = gw.previewExtractionGate(
                new ExtractionRequest(
                    fourThousandLines,
                    0,
                    "extract-1",
                    "extract-prompt-v1",
                    64,
                    true,
                    true,
                    false,
                    "op-ml"
                )
            );
            assertThat(multiLineDecision.allowed()).isTrue();
            // Raw 7999 bytes + 128 overhead at 0.000002 * 1.10 would be ~0.018 USD;
            // Full wire payload with 4,000 "[i] " prefixes + schema + prompt is > 34,000 bytes -> >= 0.075 USD!
            assertThat(multiLineDecision.worstCaseCostUsd()).isGreaterThan(new BigDecimal("0.070000"));
        }
    }

    @Test
    void openAiHttpProviderHandlesStrictSchemaNonceStreamingTimeoutOversizeErrorsAndEmbeddingValidationOffline()
        throws Exception {
        AtomicInteger callCount = new AtomicInteger();
        AtomicReference<String> lastAuthHeader = new AtomicReference<>();
        AtomicReference<String> lastRequestBody = new AtomicReference<>();
        AtomicReference<String> chatMode = new AtomicReference<>("OK_EXTRACT");
        AtomicReference<String> embedMode = new AtomicReference<>("OK_EMBED");

        ExecutorService serverPool = Executors.newCachedThreadPool();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(serverPool);

        server.createContext("/v1/chat/completions", exchange -> {
            callCount.incrementAndGet();
            lastAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastRequestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            switch (chatMode.get()) {
                case "OK_EXTRACT" -> sendResponse(exchange, 200, validChatJson("stop", 1001, 13));
                case "OK_WITHOUT_BILLING_REFERENCE" -> sendResponse(
                    exchange,
                    200,
                    validChatJson("stop", 1001, 13).replace("chatcmpl-test-001", "")
                );
                case "ZERO_PROMPT_TOKENS" -> sendResponse(exchange, 200, validChatJson("stop", 0, 13));
                case "FINISH_LENGTH" -> sendResponse(exchange, 200, validChatJson("length", 100, 2048));
                case "CONTENT_FILTER" -> sendResponse(
                    exchange,
                    200,
                    validChatJson("content_filter", 100, 10)
                );
                case "TOOL_CALLS" -> {
                    String body = objectMapper.writeValueAsString(
                        Map.of(
                            "id",
                            "chatcmpl-tools",
                            "choices",
                            List.of(
                                Map.of(
                                    "finish_reason",
                                    "stop",
                                    "message",
                                    Map.of(
                                        "content",
                                        "{\"suggestions\":[],\"unknownFields\":[]}",
                                        "tool_calls",
                                        List.of(Map.of("id", "tc1"))
                                    )
                                )
                            ),
                            "usage",
                            Map.of("prompt_tokens", 50, "completion_tokens", 10)
                        )
                    );
                    sendResponse(exchange, 200, body);
                }
                case "EMPTY_BODY" -> sendResponse(exchange, 200, "");
                case "HTTP_429" -> sendResponse(exchange, 429, "{\"error\":{\"message\":\"rate limited\"}}");
                case "HTTP_503" -> sendResponse(
                    exchange,
                    503,
                    "{\"error\":{\"message\":\"backend overloaded\"}}"
                );
                case "HTTP_400_SECRET_ECHO" -> sendResponse(
                    exchange,
                    400,
                    "{\"error\":{\"message\":\"rejected loopback-error-marker\"}}"
                );
                case "HTTP_302_REDIRECT" -> {
                    exchange
                        .getResponseHeaders()
                        .add("Location", "http://127.0.0.1:" + server.getAddress().getPort() + "/evil");
                    exchange.sendResponseHeaders(302, -1);
                    exchange.close();
                }
                case "OVERSIZED_200_CHUNKED" -> {
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, 0); // chunked (no Content-Length)
                    try (OutputStream os = exchange.getResponseBody()) {
                        byte[] chunk = ("{\"pad\":\"" + "A".repeat(40_000) + "\"}").getBytes(
                            StandardCharsets.UTF_8
                        );
                        os.write(chunk);
                    } catch (IOException ignored) {
                        // Client cancelled stream mid-transfer upon exceeding 32 KiB
                    }
                }
                case "OVERSIZED_503" -> {
                    String oversized503 = "{\"error\":\"" + "E".repeat(40_000) + "\"}";
                    sendResponse(exchange, 503, oversized503);
                }
                case "OVERSIZED_408" -> sendResponse(
                    exchange,
                    408,
                    "{\"error\":\"" + "E".repeat(40_000) + "\"}"
                );
                case "REFUSAL" -> {
                    String responseJson = objectMapper.writeValueAsString(
                        Map.of(
                            "id",
                            "chatcmpl-refusal",
                            "choices",
                            List.of(
                                Map.of("finish_reason", "stop", "message", Map.of("refusal", "cannot comply"))
                            )
                        )
                    );
                    sendResponse(exchange, 200, responseJson);
                }
                case "STALL_MID_BODY" -> {
                    // HIGH-1 regression: send 200 OK headers immediately, write partial bytes, then stall past timeout!
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, 0);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write("{\"partial\":".getBytes(StandardCharsets.UTF_8));
                        os.flush();
                        Thread.sleep(2_200);
                    } catch (IOException | InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                }
                default -> sendResponse(exchange, 500, "{}");
            }
        });

        server.createContext("/v1/embeddings", exchange -> {
            callCount.incrementAndGet();
            switch (embedMode.get()) {
                case "OK_EMBED" -> sendResponse(exchange, 200, embeddingJson(1536, "1.0", "0.0", 25));
                case "OK_WITHOUT_BILLING_REFERENCE" -> sendResponse(
                    exchange,
                    200,
                    embeddingJson(1536, "1.0", "0.0", 25).replace("emb-test-001", "")
                );
                case "ZERO_VECTOR" -> sendResponse(exchange, 200, embeddingJson(1536, "0.0", "0.0", 25));
                case "NON_NUMBER" -> sendResponse(exchange, 200, embeddingJson(1536, "\"NaN\"", "0.0", 25));
                case "WRONG_DIM" -> sendResponse(exchange, 200, embeddingJson(16, "1.0", "0.0", 25));
                case "HTTP_429" -> sendResponse(exchange, 429, "{}");
                case "HTTP_503" -> sendResponse(exchange, 503, "{}");
                case "HTTP_400" -> sendResponse(exchange, 400, "{}");
                default -> sendResponse(exchange, 500, "{}");
            }
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            String fakeKey = "loopback-auth-marker";
            try (
                TieredAiProviderGateway gateway = buildOpenAiGateway(
                    baseUrl,
                    true,
                    false,
                    true,
                    true,
                    BigDecimal.ZERO,
                    new String[] { "test" },
                    fakeKey,
                    25_000
                )
            ) {
                // 1. Valid strict-schema extraction + per-request random nonce + exact TG-007 cost reconciliation
                ExtractionResponse ok1 = gateway.extract(validExtractionRequest());
                String body1 = lastRequestBody.get();
                ExtractionResponse ok2 = gateway.extract(validExtractionRequest());
                String body2 = lastRequestBody.get();

                assertThat(ok1.success()).isTrue();
                assertThat(ok2.success()).isTrue();
                assertThat(ok1.billingRef()).isEqualTo("chatcmpl-test-001");
                assertThat(ok1.actualCostUsd().toPlainString()).isEqualTo("0.002246");
                assertThat(ok1.costUncertain()).isFalse();
                assertThat(lastAuthHeader.get()).isEqualTo("Bearer " + fakeKey);

                JsonNode sent1 = objectMapper.readTree(body1);
                JsonNode sent2 = objectMapper.readTree(body2);
                assertThat(sent1.path("response_format").path("type").asText()).isEqualTo("json_schema");
                assertThat(
                    sent1.path("response_format").path("json_schema").path("strict").asBoolean()
                ).isTrue();
                assertThat(sent1.has("tools")).isFalse();
                assertThat(sent1.has("functions")).isFalse();

                Pattern noncePattern = Pattern.compile("<<<BEGIN_UNTRUSTED_RESUME_WINDOW_([0-9a-f]{16})>>>");
                Matcher m1 = noncePattern.matcher(sent1.path("messages").get(1).path("content").asText());
                Matcher m2 = noncePattern.matcher(sent2.path("messages").get(1).path("content").asText());
                assertThat(m1.find()).isTrue();
                assertThat(m2.find()).isTrue();
                assertThat(m1.group(1)).isNotEqualTo(m2.group(1));

                // 2. prompt_tokens=0 -> costUncertain=true, actualCostUsd=null (never settle at $0!)
                chatMode.set("ZERO_PROMPT_TOKENS");
                ExtractionResponse zeroTok = gateway.extract(validExtractionRequest());
                assertThat(zeroTok.success()).isTrue();
                assertThat(zeroTok.costUncertain()).isTrue();
                assertThat(zeroTok.actualCostUsd()).isNull();

                // 3. finish_reason=length, content_filter, tool_calls, empty body, refusal
                chatMode.set("FINISH_LENGTH");
                assertThat(gateway.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                    "OUTPUT_TRUNCATED"
                );
                chatMode.set("CONTENT_FILTER");
                assertThat(gateway.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                    "MODEL_CONTENT_FILTERED"
                );
                chatMode.set("TOOL_CALLS");
                assertThat(gateway.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                    "UNEXPECTED_TOOL_CALL"
                );
                chatMode.set("EMPTY_BODY");
                assertThat(gateway.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                    "INVALID_PROVIDER_RESPONSE"
                );
                chatMode.set("REFUSAL");
                assertThat(gateway.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                    "MODEL_REFUSAL"
                );

                // 4. HTTP 429 -> transient, costUncertain=false, actualCostUsd=0.000000, zero retries
                callCount.set(0);
                chatMode.set("HTTP_429");
                ExtractionResponse r429 = gateway.extract(validExtractionRequest());
                assertThat(r429.retryEligible()).isTrue();
                assertThat(r429.costUncertain()).isFalse();
                assertThat(r429.actualCostUsd().toPlainString()).isEqualTo("0.000000");
                assertThat(callCount.get()).isEqualTo(1);

                // 5. HTTP 503 -> transient, costUncertain=true, actualCostUsd=null, zero retries
                callCount.set(0);
                chatMode.set("HTTP_503");
                ExtractionResponse r503 = gateway.extract(validExtractionRequest());
                assertThat(r503.retryEligible()).isTrue();
                assertThat(r503.costUncertain()).isTrue();
                assertThat(r503.actualCostUsd()).isNull();
                assertThat(callCount.get()).isEqualTo(1);

                // 6. HTTP 400 -> permanent, zero secret echo; HTTP 302 -> blocked
                chatMode.set("HTTP_400_SECRET_ECHO");
                ExtractionResponse r400 = gateway.extract(validExtractionRequest());
                assertThat(r400.safeErrorCode()).isEqualTo("PROVIDER_REJECTED");
                assertThat(r400.safeErrorCode()).doesNotContain("loopback-error-marker", fakeKey);

                callCount.set(0);
                chatMode.set("HTTP_302_REDIRECT");
                assertThat(gateway.extract(validExtractionRequest()).safeErrorCode()).isEqualTo(
                    "PROVIDER_REDIRECT_BLOCKED"
                );
                assertThat(callCount.get()).isEqualTo(1);

                // 7. Oversized chunked 200 AND oversized 503 BOTH retain costUncertain=true (HIGH-5!)
                chatMode.set("OVERSIZED_200_CHUNKED");
                ExtractionResponse over200 = gateway.extract(validExtractionRequest());
                assertThat(over200.safeErrorCode()).isEqualTo("RESPONSE_TOO_LARGE");
                assertThat(over200.costUncertain()).isTrue();
                assertThat(over200.actualCostUsd()).isNull();

                chatMode.set("OVERSIZED_503");
                ExtractionResponse over503 = gateway.extract(validExtractionRequest());
                assertThat(over503.safeErrorCode()).isEqualTo("RESPONSE_TOO_LARGE");
                assertThat(over503.costUncertain()).isTrue();
                assertThat(over503.actualCostUsd()).isNull();

                chatMode.set("OVERSIZED_408");
                ExtractionResponse over408 = gateway.extract(validExtractionRequest());
                assertThat(over408.safeErrorCode()).isEqualTo("RESPONSE_TOO_LARGE");
                assertThat(over408.costUncertain()).isTrue();
                assertThat(over408.actualCostUsd()).isNull();

                chatMode.set("OK_WITHOUT_BILLING_REFERENCE");
                ExtractionResponse emptyRef = gateway.extract(validExtractionRequest());
                assertThat(emptyRef.success()).isTrue();
                assertThat(emptyRef.costUncertain()).isFalse();
                assertThat(emptyRef.billingRef()).isNull();

                // 8. HIGH-1 regression: stalled response body AFTER 200 OK headers times out cleanly!
                callCount.set(0);
                chatMode.set("STALL_MID_BODY");
                long elapsedMs;
                ExtractionResponse stalled;
                try (
                    var timeoutGateway = buildOpenAiGateway(
                        baseUrl,
                        true,
                        false,
                        true,
                        true,
                        BigDecimal.ZERO,
                        new String[] { "test" },
                        fakeKey,
                        1_000
                    )
                ) {
                    long startedAt = System.nanoTime();
                    stalled = timeoutGateway.extract(validExtractionRequest());
                    elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L;
                }
                assertThat(stalled.success()).isFalse();
                assertThat(stalled.retryEligible()).isTrue();
                assertThat(stalled.costUncertain()).isTrue();
                assertThat(stalled.safeErrorCode()).isEqualTo("PROVIDER_TIMEOUT");
                assertThat(callCount.get()).isEqualTo(1);
                assertThat(elapsedMs).isLessThan(2_000L);

                // 9. Embedding success + error validation paths
                EmbeddingRequest embReq = new EmbeddingRequest(
                    "Java Spring Boot",
                    "openai:text-embedding-3-small:v1:1536",
                    1536,
                    true,
                    true,
                    "op-emb-1"
                );
                embedMode.set("OK_EMBED");
                EmbeddingResponse embOk = gateway.embed(embReq);
                assertThat(embOk.success()).isTrue();
                assertThat(embOk.vector()).hasSize(1536);
                assertThat(embOk.vector()[0]).isCloseTo(1.0f, within(1e-6f));

                embedMode.set("OK_WITHOUT_BILLING_REFERENCE");
                EmbeddingResponse embEmptyRef = gateway.embed(embReq);
                assertThat(embEmptyRef.success()).isTrue();
                assertThat(embEmptyRef.costUncertain()).isFalse();
                assertThat(embEmptyRef.billingRef()).isNull();

                embedMode.set("ZERO_VECTOR");
                assertThat(gateway.embed(embReq).safeErrorCode()).isEqualTo("DEGENERATE_EMBEDDING_VECTOR");
                embedMode.set("NON_NUMBER");
                assertThat(gateway.embed(embReq).safeErrorCode()).isEqualTo("NON_FINITE_EMBEDDING_VALUE");
                embedMode.set("WRONG_DIM");
                assertThat(gateway.embed(embReq).safeErrorCode()).isEqualTo("EMBEDDING_DIMENSION_MISMATCH");
                embedMode.set("HTTP_429");
                EmbeddingResponse emb429 = gateway.embed(embReq);
                assertThat(emb429.safeErrorCode()).isEqualTo("PROVIDER_RATE_LIMITED");
                assertThat(emb429.actualCostUsd().toPlainString()).isEqualTo("0.000000");
                embedMode.set("HTTP_503");
                EmbeddingResponse emb503 = gateway.embed(embReq);
                assertThat(emb503.safeErrorCode()).isEqualTo("PROVIDER_TRANSIENT_ERROR");
                assertThat(emb503.costUncertain()).isTrue();
                embedMode.set("HTTP_400");
                assertThat(gateway.embed(embReq).safeErrorCode()).isEqualTo("PROVIDER_REJECTED");
            }
        } finally {
            server.stop(0);
            serverPool.shutdownNow();
        }
    }

    private String validChatJson(String finishReason, int promptTokens, int completionTokens)
        throws IOException {
        String modelContent =
            "{\"suggestions\":[{\"factType\":\"SKILL\",\"value\":\"Java\"," +
            "\"originalTerm\":\"Java\",\"quote\":\"Java\",\"lineIndex\":0}]," +
            "\"unknownFields\":[\"EXPERIENCE\",\"EDUCATION\",\"PROJECT\",\"CERTIFICATE\",\"LANGUAGE\"]}";
        return objectMapper.writeValueAsString(
            Map.of(
                "id",
                "chatcmpl-test-001",
                "choices",
                List.of(Map.of("finish_reason", finishReason, "message", Map.of("content", modelContent))),
                "usage",
                Map.of("prompt_tokens", promptTokens, "completion_tokens", completionTokens)
            )
        );
    }

    private String embeddingJson(int dims, String firstElem, String restElem, int promptTokens) {
        StringBuilder vec = new StringBuilder("[");
        for (int i = 0; i < dims; i++) {
            if (i > 0) {
                vec.append(',');
            }
            vec.append(i == 0 ? firstElem : restElem);
        }
        vec.append(']');
        return (
            "{\"id\":\"emb-test-001\",\"data\":[{\"embedding\":" +
            vec +
            "}],\"usage\":{\"prompt_tokens\":" +
            promptTokens +
            "}}"
        );
    }

    private void sendResponse(com.sun.net.httpserver.HttpExchange exchange, int status, String body)
        throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        } catch (IOException ignored) {
            // Peer may cancel early when rejecting oversized payloads
        }
    }

    private ExtractionRequest validExtractionRequest() {
        return new ExtractionRequest(
            "Skills: Java, Spring Boot",
            0,
            "extract-1",
            "extract-prompt-v1",
            512,
            true,
            true,
            false,
            "op-ext-1"
        );
    }

    @Test
    void exposesTheConfiguredModelSpaceAndEmbeddingDimensions() {
        int dimensions = 32;
        try (TieredAiProviderGateway gateway = buildMockGateway(dimensions)) {
            String modelSpace = gateway.activeEmbeddingModelSpace();
            assertThat(modelSpace).isEqualTo("mock:hash-1536:v1:32");
            assertThat(gateway.activeEmbeddingDimensions()).isEqualTo(dimensions);
            var response = gateway.embed(
                new EmbeddingRequest("Java", modelSpace, dimensions, true, true, null)
            );
            assertThat(response.success()).isTrue();
            assertThat(response.vector()).hasSize(dimensions);
        }
    }

    private TieredAiProviderGateway buildMockGateway() {
        return buildMockGateway(1536);
    }

    private TieredAiProviderGateway buildMockGateway(int dimensions) {
        AiBudgetProperties budget = new AiBudgetProperties(
            "mock",
            false,
            new BigDecimal("20.000000"),
            "gpt-4o-mini",
            "text-embedding-3-small",
            dimensions
        );
        AiProviderProperties props = new AiProviderProperties(
            "https://api.openai.com",
            25_000,
            32_768,
            2_048,
            false,
            "gpt-4o",
            new BigDecimal("0.10"),
            null,
            null,
            null,
            null,
            null,
            null
        );
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("test");
        return TieredAiProviderGateway.createIsolated(
            budget,
            props,
            costEstimator,
            Optional::empty,
            env,
            objectMapper
        );
    }

    private TieredAiProviderGateway buildOpenAiGateway(
        String baseUrl,
        boolean paidDispatchEnabled,
        boolean level3Enabled,
        boolean reconciled,
        boolean gateEnabled,
        BigDecimal currentExposure,
        String[] activeProfiles,
        String apiKey,
        int timeoutMs
    ) {
        AiBudgetProperties budget = new AiBudgetProperties(
            "openai",
            paidDispatchEnabled,
            new BigDecimal("20.000000"),
            "gpt-4o-mini",
            "text-embedding-3-small",
            1536
        );
        AiProviderProperties props = ratedProviderProps(baseUrl, timeoutMs, level3Enabled);
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(activeProfiles);
        if (apiKey != null) {
            env.setProperty("OPENAI_API_KEY", apiKey);
        }
        BudgetGateSnapshotReader reader = () ->
            Optional.of(
                new BudgetSnapshot(new BigDecimal("20.000000"), reconciled, gateEnabled, currentExposure)
            );
        return TieredAiProviderGateway.createIsolated(
            budget,
            props,
            costEstimator,
            reader,
            env,
            objectMapper
        );
    }

    private AiProviderProperties ratedProviderProps(String baseUrl, int timeoutMs, boolean level3Enabled) {
        return new AiProviderProperties(
            baseUrl,
            timeoutMs,
            32_768,
            2_048,
            level3Enabled,
            "gpt-4o",
            new BigDecimal("0.10"),
            new BigDecimal("0.000002"),
            new BigDecimal("0.000003"),
            new BigDecimal("0.000010"),
            new BigDecimal("0.000030"),
            new BigDecimal("0.00000002"),
            BigDecimal.ZERO
        );
    }

    private ParserProperties defaultParserProperties() {
        return new ParserProperties(
            100,
            20_000,
            100_000,
            30_000,
            67_108_864,
            2,
            256,
            8_388_608,
            33_554_432,
            100,
            50,
            20,
            8_000,
            6,
            "stage1-v2.0.0"
        );
    }

    private void assertClosedProviderSchemaAndUniqueQuotes(JsonNode root, String windowText) {
        Set<String> rootKeys = new HashSet<>();
        root.fieldNames().forEachRemaining(rootKeys::add);
        assertThat(rootKeys).containsExactlyInAnyOrder("suggestions", "unknownFields");

        String[] lines = windowText.split("\n", -1);
        for (JsonNode s : root.path("suggestions")) {
            Set<String> itemKeys = new HashSet<>();
            s.fieldNames().forEachRemaining(itemKeys::add);
            assertThat(itemKeys).containsExactlyInAnyOrder(
                "factType",
                "value",
                "originalTerm",
                "quote",
                "lineIndex"
            );

            String value = s.path("value").asText();
            String originalTerm = s.path("originalTerm").asText();
            String quote = s.path("quote").asText();
            int lineIndex = s.path("lineIndex").asInt();

            assertThat(lineIndex).isBetween(0, lines.length - 1);
            assertThat(quote).doesNotContain("\u2588");
            assertThat(quote).contains(value).contains(originalTerm);

            String line = lines[lineIndex];
            int count = 0;
            int idx = 0;
            while ((idx = line.indexOf(quote, idx)) >= 0) {
                count++;
                idx = line.offsetByCodePoints(idx, 1);
            }
            assertThat(count)
                .as("Quote '%s' must occur uniquely on line %d ('%s')", quote, lineIndex, line)
                .isEqualTo(1);
        }
    }

    private Set<String> collectValuesOfType(JsonNode root, String factType) {
        Set<String> out = new HashSet<>();
        for (JsonNode s : root.path("suggestions")) {
            if (factType.equals(s.path("factType").asText())) {
                out.add(s.path("value").asText());
            }
        }
        return out;
    }

    private Set<String> collectUnknownFields(JsonNode root) {
        Set<String> out = new HashSet<>();
        for (JsonNode u : root.path("unknownFields")) {
            out.add(u.asText());
        }
        return out;
    }
}
