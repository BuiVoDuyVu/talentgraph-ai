package com.talentgraph.ai.aiusage.read;

import com.talentgraph.ai.aiusage.config.AiBudgetProperties;
import com.talentgraph.ai.aiusage.config.AiBudgetProperties.BudgetAlertLevel;
import com.talentgraph.ai.aiusage.config.AiProviderProperties;
import com.talentgraph.ai.aiusage.read.JdbcAiUsageAdminRepository.EntryKey;
import com.talentgraph.ai.aiusage.read.JdbcAiUsageAdminRepository.EntryRow;
import com.talentgraph.ai.aiusage.read.JdbcAiUsageAdminRepository.EnvelopeRow;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.ContractValidation;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.api.PageResponse;
import com.talentgraph.ai.shared.ports.AiUsageAdminPort;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class AiUsageAdminReader implements AiUsageAdminPort {

    private static final String ROUTE = "admin-ai-usage-entries";
    private static final String SORT = "occurredAt:desc,operationKey:asc";
    private static final String CURSOR_VERSION = "v1";
    private static final String FILTERS = KeysetCursor.sha256Hex("all");
    private static final BigDecimal PERCENT_MAX = BigDecimal.valueOf(100);
    private static final int USD_SCALE = 6;
    private static final int PERCENT_SCALE = 2;
    private static final Set<String> PROVIDERS = Set.of("openai", "mock");
    private static final Pattern MODEL_LABEL = Pattern.compile("[A-Za-z0-9][A-Za-z0-9.:_-]{0,199}");
    private static final Pattern PURPOSE_LABEL = Pattern.compile("[A-Za-z0-9][A-Za-z0-9 &()+.,_-]{0,99}");
    private static final Pattern TOKEN_COUNT = Pattern.compile("[0-9]{1,10}");
    private static final Pattern OPAQUE_KEY = Pattern.compile(JdbcAiUsageAdminRepository.OPAQUE_KEY);

    private final JdbcAiUsageAdminRepository repository;
    private final AiBudgetProperties config;
    private final KeysetCursor cursors;
    private final Set<String> modelLabels;

    AiUsageAdminReader(
        JdbcAiUsageAdminRepository repository,
        AiBudgetProperties config,
        AiProviderProperties providerConfig,
        KeysetCursor cursors
    ) {
        this.repository = repository;
        this.config = config;
        this.cursors = cursors;
        String dimensions = Integer.toString(config.embeddingDimensions());
        this.modelLabels = Set.copyOf(
            List.of(
                config.extractionModel(),
                config.embeddingModel(),
                providerConfig.level3Model(),
                "mock:extract-v1",
                "mock:hash-1536:v1:" + dimensions,
                "openai:" + config.embeddingModel() + ":v1:" + dimensions
            )
        );
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BudgetSnapshot readBudget() {
        var budget = repository.budget();
        BigDecimal cap = config.lifetimeCapUsd().min(budget.cap());
        BigDecimal exposure = budget.settled().add(budget.holds());
        BudgetAlertLevel alert = BudgetAlertLevel.forExposure(exposure, cap);
        return new BudgetSnapshot(
            cap,
            budget.settled(),
            budget.holds(),
            remaining(cap, exposure),
            budget.enabled(),
            budget.reconciled(),
            config.providerMode(),
            config.paidDispatchEnabled(),
            utilization(exposure, cap),
            alert.name(),
            !budget.reconciled() || alert == BudgetAlertLevel.HARD_STOP_100,
            repository.envelopes().stream().map(AiUsageAdminReader::envelope).toList()
        );
    }

    @Override
    public PageResponse<CostEntry> listEntries(UUID adminAccountId, String cursor, Integer rawLimit) {
        int limit = PageResponse.parseLimit(rawLimit);
        String scope = "ADMIN:" + adminAccountId;
        var rows = repository.entries(decode(scope, cursor), limit + 1);
        boolean hasMore = rows.size() > limit;
        var page = hasMore ? rows.subList(0, limit) : rows;
        String next = hasMore ? encode(scope, page.getLast().key()) : null;
        return new PageResponse<>(
            page.stream().map(this::view).toList(),
            new PageResponse.PageMeta(limit, hasMore, next)
        );
    }

    private String encode(String scope, EntryKey key) {
        return cursors.encode(
            scope,
            ROUTE,
            FILTERS,
            SORT,
            CURSOR_VERSION,
            key.occurredAt() + "|" + key.operationKey()
        );
    }

    private EntryKey decode(String scope, String cursor) {
        try {
            String key = cursors.decode(cursor, scope, ROUTE, FILTERS, SORT, CURSOR_VERSION);
            if (key == null) return null;
            String[] parts = key.split("\\|", -1);
            if (parts.length != 2 || !OPAQUE_KEY.matcher(parts[1]).matches()) {
                throw ApiException.invalidField("cursor");
            }
            return new EntryKey(ContractValidation.parseBoundedOptionalInstant(parts[0], "cursor"), parts[1]);
        } catch (ApiException invalid) {
            if (invalid.code() != ApiErrorCode.INVALID_CURSOR) throw invalid;
            throw ApiException.invalidField("cursor");
        }
    }

    static String utilization(BigDecimal exposure, BigDecimal cap) {
        return exposure
            .multiply(PERCENT_MAX)
            .min(cap.multiply(PERCENT_MAX))
            .divide(cap, PERCENT_SCALE, RoundingMode.HALF_UP)
            .toPlainString();
    }

    private static BigDecimal remaining(BigDecimal ceiling, BigDecimal exposure) {
        return ceiling.subtract(exposure).max(BigDecimal.ZERO);
    }

    private static Envelope envelope(EnvelopeRow row) {
        String purpose = PURPOSE_LABEL.matcher(row.purpose()).matches()
            ? row.purpose()
            : "Restricted purpose";
        return new Envelope(
            row.id(),
            purpose,
            usd(row.ceiling()),
            usd(row.settled()),
            usd(row.holds()),
            usd(remaining(row.ceiling(), row.settled().add(row.holds())))
        );
    }

    private CostEntry view(EntryRow row) {
        String provider = knownProvider(row.provider());
        String model = allowedModel(provider, row.modelVersion());
        return new CostEntry(
            row.kind(),
            row.envelopeId(),
            row.key().occurredAt(),
            row.key().operationKey(),
            row.state(),
            provider,
            model,
            tokens(row.inputTokens()),
            tokens(row.outputTokens()),
            usd(row.reservedMax()),
            row.actualSettled() == null ? null : usd(row.actualSettled())
        );
    }

    private static String knownProvider(String provider) {
        return provider != null && PROVIDERS.contains(provider) ? provider : null;
    }

    private String allowedModel(String provider, String model) {
        if (provider == null || model == null || !MODEL_LABEL.matcher(model).matches()) return null;
        return modelLabels.contains(model) && provider.equals("mock") == model.startsWith("mock:")
            ? model
            : null;
    }

    private static Integer tokens(String tokenCount) {
        if (tokenCount == null || !TOKEN_COUNT.matcher(tokenCount).matches()) return null;
        long value = Long.parseLong(tokenCount);
        return value <= Integer.MAX_VALUE ? (int) value : null;
    }

    private static String usd(BigDecimal amount) {
        return amount.setScale(USD_SCALE).toPlainString();
    }
}
