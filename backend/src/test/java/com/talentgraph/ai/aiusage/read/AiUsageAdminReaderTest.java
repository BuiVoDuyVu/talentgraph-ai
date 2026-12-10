package com.talentgraph.ai.aiusage.read;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.talentgraph.ai.aiusage.config.AiBudgetProperties;
import com.talentgraph.ai.aiusage.config.AiProviderProperties;
import com.talentgraph.ai.aiusage.read.JdbcAiUsageAdminRepository.BudgetRow;
import com.talentgraph.ai.aiusage.read.JdbcAiUsageAdminRepository.EntryKey;
import com.talentgraph.ai.aiusage.read.JdbcAiUsageAdminRepository.EntryRow;
import com.talentgraph.ai.aiusage.read.JdbcAiUsageAdminRepository.EnvelopeRow;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.ports.AiUsageAdminPort.CostEntry;
import com.talentgraph.ai.shared.ports.AiUsageAdminPort.Envelope;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AiUsageAdminReaderTest {

    private static final BigDecimal CAP = new BigDecimal("20.000000");
    private static final String EXTRACTION_MODEL = "gpt-4o-mini";
    private static final String OPERATION = "10000000-0000-4000-8000-000000000001:1";
    private static final UUID ADMIN = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final EntryKey ENTRY_KEY = new EntryKey(Instant.parse("2026-12-10T00:00:00Z"), OPERATION);

    private final JdbcAiUsageAdminRepository repository = mock(JdbcAiUsageAdminRepository.class);

    @ParameterizedTest
    @CsvSource(
        { "0.000000, 0.00", "4.690999, 23.45", "4.691000, 23.46", "19.999999, 100.00", "21.000000, 100.00" }
    )
    void roundsHalfUpAndClampsDisplayAtTheCap(String exposure, String expected) {
        assertThat(AiUsageAdminReader.utilization(new BigDecimal(exposure), CAP)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(
        {
            "private-provider-fixture, gpt-4o-mini,",
            "openai, private-model-fixture, openai",
            "openai, mock:extract-v1, openai",
            "mock, gpt-4o-mini, mock",
            "mock, mock:extract-v1?, mock",
        }
    )
    void redactsUnknownMalformedOrCrossProviderModelData(
        String provider,
        String model,
        String visibleProvider
    ) {
        var entry = visibleEntry(row(provider, model, "2147483648", "-1"));
        assertThat(entry.provider()).isEqualTo(visibleProvider);
        assertThat(entry.modelVersion()).isNull();
        assertThat(entry.inputTokens()).isNull();
        assertThat(entry.outputTokens()).isNull();
    }

    @Test
    void keepsAllowlistedModelAndBoundedTokenCounts() {
        var entry = visibleEntry(row("openai", EXTRACTION_MODEL, "2147483647", "0"));
        assertThat(entry.operationKey()).isEqualTo(OPERATION);
        assertThat(entry.provider()).isEqualTo("openai");
        assertThat(entry.modelVersion()).isEqualTo(EXTRACTION_MODEL);
        assertThat(entry.inputTokens()).isEqualTo(Integer.MAX_VALUE);
        assertThat(entry.outputTokens()).isZero();
    }

    @Test
    void restrictsUnsafeEnvelopePurposeAndKeepsExactAmounts() {
        var zero = BigDecimal.ZERO;
        when(repository.budget()).thenReturn(new BudgetRow(CAP, true, true, zero, zero));
        when(repository.envelopes()).thenReturn(
            List.of(
                new EnvelopeRow(ADMIN, "Training (stage 1)", new BigDecimal("2"), zero, zero),
                new EnvelopeRow(
                    ADMIN,
                    "Restricted/fixture",
                    new BigDecimal("1"),
                    new BigDecimal("0.123456"),
                    zero
                )
            )
        );

        var envelopes = reader().readBudget().envelopes();
        assertThat(envelopes)
            .extracting(Envelope::purpose)
            .containsExactly("Training (stage 1)", "Restricted purpose");
        assertThat(envelopes)
            .extracting(Envelope::remainingAllowanceUsd)
            .containsExactly("2.000000", "0.876544");
    }

    private CostEntry visibleEntry(EntryRow entry) {
        when(repository.entries(null, 2)).thenReturn(List.of(entry));
        return reader().listEntries(ADMIN, null, 1).items().getFirst();
    }

    private static EntryRow row(String provider, String model, String input, String output) {
        return new EntryRow(
            "AI_EXTRACTION",
            null,
            ENTRY_KEY,
            "HELD",
            provider,
            model,
            input,
            output,
            CAP,
            null
        );
    }

    private AiUsageAdminReader reader() {
        var budget = new AiBudgetProperties(
            "mock",
            false,
            CAP,
            EXTRACTION_MODEL,
            "text-embedding-3-small",
            1536
        );
        var provider = new AiProviderProperties(
            "https://example.invalid",
            1_000,
            1_024,
            64,
            false,
            "gpt-4o",
            BigDecimal.ZERO,
            null,
            null,
            null,
            null,
            null,
            null
        );
        return new AiUsageAdminReader(repository, budget, provider, mock(KeysetCursor.class));
    }
}
