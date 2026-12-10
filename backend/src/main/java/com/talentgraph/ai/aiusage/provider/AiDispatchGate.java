package com.talentgraph.ai.aiusage.provider;

import com.talentgraph.ai.aiusage.config.AiBudgetProperties;
import com.talentgraph.ai.aiusage.config.AiBudgetProperties.BudgetAlertLevel;
import com.talentgraph.ai.aiusage.config.AiProviderProperties;
import com.talentgraph.ai.shared.ports.AiExecutionTier;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingRequest;
import com.talentgraph.ai.shared.ports.ExtractionProviderPort.ExtractionRequest;
import java.math.BigDecimal;
import java.net.URI;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * Fail-closed admission gate evaluated before every AI extraction or embedding dispatch
 * (FR-30, FR-31, TG-007, ADR-013, ADR-015).
 *
 * <p>All gate denials set {@code allowed = false} so callers terminate cleanly with
 * {@code gateDenied = true, retryEligible = false} and zero outbound network calls.
 */
@Component
public class AiDispatchGate {

    public static final int MAX_EXTRACTION_WINDOW_CODE_POINTS = 8_000;
    public static final int MAX_EMBEDDING_INPUT_CODE_POINTS = 32_768;
    public static final String SUPPORTED_EXTRACTION_SCHEMA_VERSION = "extract-1";

    private static final Set<String> LOOPBACK_HOSTS = Set.of("localhost", "127.0.0.1", "::1", "[::1]");
    private static final Set<String> TEST_PROFILES = Set.of("test", "postgres-it");

    public enum DispatchRoute {
        MOCK,
        OPENAI,
    }

    public record GateDecision(
        boolean allowed,
        DispatchRoute route,
        String safeErrorCode,
        BigDecimal worstCaseCostUsd,
        BigDecimal inputRateUsd,
        BigDecimal outputRateUsd,
        BudgetAlertLevel alertLevel,
        BigDecimal remainingHeadroomUsd
    ) {
        public static GateDecision allowMock() {
            return new GateDecision(
                true,
                DispatchRoute.MOCK,
                null,
                AiCostEstimator.ZERO_USD,
                AiCostEstimator.ZERO_USD,
                AiCostEstimator.ZERO_USD,
                BudgetAlertLevel.NONE,
                null
            );
        }

        public static GateDecision allowOpenAi(
            BigDecimal worstCaseCostUsd,
            BigDecimal inputRateUsd,
            BigDecimal outputRateUsd,
            BudgetAlertLevel alertLevel,
            BigDecimal remainingHeadroomUsd
        ) {
            return new GateDecision(
                true,
                DispatchRoute.OPENAI,
                null,
                worstCaseCostUsd,
                inputRateUsd,
                outputRateUsd,
                alertLevel,
                remainingHeadroomUsd
            );
        }

        public static GateDecision deny(String safeErrorCode) {
            return new GateDecision(
                false,
                null,
                safeErrorCode,
                AiCostEstimator.ZERO_USD,
                null,
                null,
                null,
                null
            );
        }
    }

    private final AiBudgetProperties budgetProps;
    private final AiProviderProperties providerProps;
    private final AiCostEstimator costEstimator;
    private final BudgetGateSnapshotReader budgetSnapshotReader;
    private final Environment environment;

    public AiDispatchGate(
        AiBudgetProperties budgetProps,
        AiProviderProperties providerProps,
        AiCostEstimator costEstimator,
        BudgetGateSnapshotReader budgetSnapshotReader,
        Environment environment
    ) {
        this.budgetProps = budgetProps;
        this.providerProps = providerProps;
        this.costEstimator = costEstimator;
        this.budgetSnapshotReader = budgetSnapshotReader;
        this.environment = environment;
    }

    public GateDecision admitExtraction(
        ExtractionRequest request,
        AiExecutionTier resolvedTier,
        Supplier<String> exactWireRequestJsonSupplier
    ) {
        return admitExtraction(request, resolvedTier, exactWireRequestJsonSupplier, false);
    }

    GateDecision admitExtraction(
        ExtractionRequest request,
        AiExecutionTier resolvedTier,
        Supplier<String> exactWireRequestJsonSupplier,
        boolean ledgerAuthorizesBudget
    ) {
        if (request == null) {
            return GateDecision.deny("INVALID_INPUT_BOUNDS");
        }
        if (!request.stage1Eligible()) {
            return GateDecision.deny("STAGE1_NOT_ELIGIBLE");
        }
        if (!request.syntheticProvenanceVerified()) {
            return GateDecision.deny("SYNTHETIC_PROVENANCE_UNVERIFIED");
        }
        if (!SUPPORTED_EXTRACTION_SCHEMA_VERSION.equals(request.schemaVersion())) {
            return GateDecision.deny("UNSUPPORTED_SCHEMA_VERSION");
        }
        if (request.redactedWindowText() == null || request.redactedWindowText().isBlank()) {
            return GateDecision.deny("INVALID_INPUT_BOUNDS");
        }
        if (request.redactedWindowText().indexOf('\r') >= 0) {
            return GateDecision.deny("UNNORMALIZED_LINE_ENDINGS");
        }
        int cpLen = request.redactedWindowText().codePointCount(0, request.redactedWindowText().length());
        if (cpLen > MAX_EXTRACTION_WINDOW_CODE_POINTS) {
            return GateDecision.deny("INVALID_INPUT_BOUNDS");
        }
        if (resolvedTier == null || !resolvedTier.paidCapable()) {
            return GateDecision.deny("STAGE1_NOT_ELIGIBLE");
        }
        if (
            resolvedTier == AiExecutionTier.LEVEL_3_STRONGER_FALLBACK_AI &&
            !providerProps.level3FallbackEnabled()
        ) {
            return GateDecision.deny("LEVEL3_FALLBACK_DISABLED");
        }

        if ("mock".equals(budgetProps.providerMode())) {
            if (budgetProps.paidDispatchEnabled()) {
                return GateDecision.deny("PAID_DISPATCH_MISCONFIGURED");
            }
            return GateDecision.allowMock();
        }

        String wireJson = exactWireRequestJsonSupplier == null ? null : exactWireRequestJsonSupplier.get();
        if (wireJson == null || wireJson.isBlank()) {
            return GateDecision.deny("INVALID_INPUT_BOUNDS");
        }
        BigDecimal inputRate = resolvedTier == AiExecutionTier.LEVEL_3_STRONGER_FALLBACK_AI
            ? providerProps.level3InputRateUsd()
            : providerProps.extractionInputRateUsd();
        BigDecimal outputRate = resolvedTier == AiExecutionTier.LEVEL_3_STRONGER_FALLBACK_AI
            ? providerProps.level3OutputRateUsd()
            : providerProps.extractionOutputRateUsd();
        int maxInputTokens = costEstimator.conservativeInputTokenBound(wireJson);
        int effectiveMaxOutputTokens = Math.min(request.maxOutputTokens(), providerProps.maxOutputTokens());

        return admitPaidDispatch(
            maxInputTokens,
            inputRate,
            effectiveMaxOutputTokens,
            outputRate,
            false,
            ledgerAuthorizesBudget
        );
    }

    public GateDecision admitEmbedding(
        EmbeddingRequest request,
        String activeEmbeddingModelSpace,
        Supplier<String> exactWireRequestJsonSupplier
    ) {
        return admitEmbedding(request, activeEmbeddingModelSpace, exactWireRequestJsonSupplier, false);
    }

    GateDecision admitEmbedding(
        EmbeddingRequest request,
        String activeEmbeddingModelSpace,
        Supplier<String> exactWireRequestJsonSupplier,
        boolean ledgerAuthorizesBudget
    ) {
        if (request == null) {
            return GateDecision.deny("INVALID_INPUT_BOUNDS");
        }
        if (!request.stage1Eligible()) {
            return GateDecision.deny("STAGE1_NOT_ELIGIBLE");
        }
        if (!request.syntheticProvenanceVerified()) {
            return GateDecision.deny("SYNTHETIC_PROVENANCE_UNVERIFIED");
        }
        if (request.redactedCanonicalText() == null || request.redactedCanonicalText().isBlank()) {
            return GateDecision.deny("EMPTY_EMBEDDING_INPUT");
        }
        int cpLen = request
            .redactedCanonicalText()
            .codePointCount(0, request.redactedCanonicalText().length());
        if (cpLen > MAX_EMBEDDING_INPUT_CODE_POINTS) {
            return GateDecision.deny("INVALID_INPUT_BOUNDS");
        }
        if (request.expectedDimensions() != budgetProps.embeddingDimensions()) {
            return GateDecision.deny("EMBEDDING_DIMENSION_MISMATCH");
        }
        if (
            request.requestedModelSpace() == null ||
            !request.requestedModelSpace().equals(activeEmbeddingModelSpace)
        ) {
            return GateDecision.deny("MODEL_SPACE_MISMATCH");
        }

        if ("mock".equals(budgetProps.providerMode())) {
            if (budgetProps.paidDispatchEnabled()) {
                return GateDecision.deny("PAID_DISPATCH_MISCONFIGURED");
            }
            return GateDecision.allowMock();
        }

        String wireJson = exactWireRequestJsonSupplier == null ? null : exactWireRequestJsonSupplier.get();
        if (wireJson == null || wireJson.isBlank()) {
            return GateDecision.deny("INVALID_INPUT_BOUNDS");
        }
        int maxInputTokens = costEstimator.conservativeInputTokenBound(wireJson);
        return admitPaidDispatch(
            maxInputTokens,
            providerProps.embeddingInputRateUsd(),
            0,
            providerProps.embeddingOutputRateUsd(),
            true,
            ledgerAuthorizesBudget
        );
    }

    public boolean isEndpointTransportAllowed(String apiBaseUrl) {
        if (apiBaseUrl == null || apiBaseUrl.isBlank()) {
            return false;
        }
        URI uri;
        try {
            uri = URI.create(apiBaseUrl.trim());
        } catch (IllegalArgumentException ex) {
            return false;
        }
        String rawScheme = uri.getScheme();
        String rawHost = uri.getHost();
        if (rawScheme == null || rawHost == null || rawHost.isBlank()) {
            return false;
        }
        if (uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            return false;
        }
        String scheme = rawScheme.toLowerCase(Locale.ROOT);
        if ("https".equals(scheme)) {
            return true;
        }
        if (!"http".equals(scheme)) {
            return false;
        }
        String host = rawHost.toLowerCase(Locale.ROOT);
        if (!LOOPBACK_HOSTS.contains(host)) {
            return false;
        }
        String[] activeProfiles = environment.getActiveProfiles();
        return activeProfiles.length > 0 && Arrays.stream(activeProfiles).allMatch(TEST_PROFILES::contains);
    }

    /**
     * Resolves and strictly validates {@code OPENAI_API_KEY} as printable non-whitespace ASCII
     * ({@code 0x21..0x7E}) so malformed secrets containing newlines, BOMs, or control characters
     * fail closed before reaching {@link java.net.http.HttpRequest.Builder}.
     */
    public String resolveApiKeyOrNull() {
        String key = environment.getProperty("OPENAI_API_KEY");
        if (key == null) {
            return null;
        }
        if (!isValidApiKeyFormat(key)) {
            return null;
        }
        return key;
    }

    static boolean isValidApiKeyFormat(String candidate) {
        if (candidate == null || candidate.isEmpty()) {
            return false;
        }
        for (int i = 0; i < candidate.length(); i++) {
            char c = candidate.charAt(i);
            if (c < 0x21 || c > 0x7E) {
                return false;
            }
        }
        return true;
    }

    private GateDecision admitPaidDispatch(
        int maxInputTokens,
        BigDecimal inputRateUsd,
        int maxOutputTokens,
        BigDecimal outputRateUsd,
        boolean allowZeroOutputRate,
        boolean ledgerAuthorizesBudget
    ) {
        if (!budgetProps.paidDispatchEnabled()) {
            return GateDecision.deny("PAID_DISPATCH_DISABLED");
        }
        String rawKey = environment.getProperty("OPENAI_API_KEY");
        if (rawKey == null || rawKey.isBlank()) {
            return GateDecision.deny("OPENAI_API_KEY_MISSING");
        }
        if (!isValidApiKeyFormat(rawKey)) {
            return GateDecision.deny("OPENAI_API_KEY_INVALID");
        }
        if (!isEndpointTransportAllowed(providerProps.apiBaseUrl())) {
            return GateDecision.deny("INSECURE_PROVIDER_ENDPOINT");
        }
        if (inputRateUsd == null || inputRateUsd.signum() <= 0) {
            return GateDecision.deny("UNVERIFIED_TARIFF_RATES");
        }
        if (
            outputRateUsd == null ||
            (allowZeroOutputRate ? outputRateUsd.signum() < 0 : outputRateUsd.signum() <= 0)
        ) {
            return GateDecision.deny("UNVERIFIED_TARIFF_RATES");
        }

        BigDecimal worstCaseUsd = costEstimator.estimateWorstCaseUsd(
            maxInputTokens,
            inputRateUsd,
            maxOutputTokens,
            outputRateUsd,
            providerProps.taxFeeBufferRatio()
        );
        if (worstCaseUsd.signum() <= 0) {
            return GateDecision.deny("UNVERIFIED_TARIFF_RATES");
        }
        // A wired gateway checks the duplicate key and all financial gates atomically in reserveHeld.
        if (ledgerAuthorizesBudget) {
            return GateDecision.allowOpenAi(
                worstCaseUsd,
                inputRateUsd,
                outputRateUsd,
                BudgetAlertLevel.NONE,
                null
            );
        }
        return previewBudget(worstCaseUsd, inputRateUsd, outputRateUsd);
    }

    private GateDecision previewBudget(
        BigDecimal worstCaseUsd,
        BigDecimal inputRateUsd,
        BigDecimal outputRateUsd
    ) {
        Optional<BudgetGateSnapshotReader.BudgetSnapshot> snapshotOpt;
        try {
            snapshotOpt = budgetSnapshotReader.readSnapshot();
        } catch (DataAccessException ex) {
            return GateDecision.deny("BUDGET_GATE_UNAVAILABLE");
        }
        if (snapshotOpt.isEmpty()) {
            return GateDecision.deny("BUDGET_ROW_MISSING");
        }
        BudgetGateSnapshotReader.BudgetSnapshot snapshot = snapshotOpt.get();
        if (!snapshot.reconciled()) {
            return GateDecision.deny("BUDGET_NOT_RECONCILED");
        }
        if (!snapshot.executionGateEnabled()) {
            return GateDecision.deny("BUDGET_EXECUTION_GATE_DISABLED");
        }
        if (
            snapshot.capUsd() == null ||
            snapshot.capUsd().signum() <= 0 ||
            snapshot.capUsd().scale() > 6 ||
            snapshot.capUsd().compareTo(AiBudgetProperties.MAX_LIFETIME_CAP_USD) > 0 ||
            snapshot.totalExposureUsd() == null ||
            snapshot.totalExposureUsd().signum() < 0
        ) {
            return GateDecision.deny("BUDGET_STATE_INVALID");
        }

        BigDecimal effectiveCap = budgetProps.lifetimeCapUsd().min(snapshot.capUsd());
        BigDecimal currentExposure = snapshot.totalExposureUsd();
        if (currentExposure.compareTo(effectiveCap) >= 0) {
            return GateDecision.deny("BUDGET_HARD_STOP_100");
        }
        BigDecimal projectedExposure = currentExposure.add(worstCaseUsd);
        if (projectedExposure.compareTo(effectiveCap) > 0) {
            return GateDecision.deny("INSUFFICIENT_BUDGET_HEADROOM");
        }

        BudgetAlertLevel alertLevel = BudgetAlertLevel.forExposure(projectedExposure, effectiveCap);
        BigDecimal remaining = effectiveCap.subtract(projectedExposure);
        return GateDecision.allowOpenAi(worstCaseUsd, inputRateUsd, outputRateUsd, alertLevel, remaining);
    }
}
