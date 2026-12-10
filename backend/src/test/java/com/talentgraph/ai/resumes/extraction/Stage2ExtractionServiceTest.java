package com.talentgraph.ai.resumes.extraction;

import static com.talentgraph.ai.shared.ports.AiExecutionTier.LEVEL_1_LOCAL_TEXT_ANALYSIS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.talentgraph.ai.resumes.Stage2ExtractionHook.Stage2Input;
import com.talentgraph.ai.resumes.SyntheticFixtureAdmissionVerifier;
import com.talentgraph.ai.resumes.parsing.PiiRedactor;
import com.talentgraph.ai.resumes.parsing.SafeDocumentParser.ParseResult;
import com.talentgraph.ai.shared.ports.AiModelRouterPort;
import com.talentgraph.ai.shared.ports.ExtractionProviderPort;
import com.talentgraph.ai.shared.ports.ExtractionProviderPort.ExtractionRequest;
import com.talentgraph.ai.shared.ports.ExtractionProviderPort.ExtractionResponse;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.env.MockEnvironment;

@ExtendWith(OutputCaptureExtension.class)
class Stage2ExtractionServiceTest {

    private final ExtractionRepository repository = mock(ExtractionRepository.class);
    private final ExtractionProviderPort provider = mock(ExtractionProviderPort.class);
    private final AiModelRouterPort router = mock(AiModelRouterPort.class);
    private final ExtractionOperationKey operationKeys = new ExtractionOperationKey(
        new MockEnvironment().withProperty("app.ai.operation-key-hmac-key", "synthetic-operation-test")
    );
    private final PiiRedactor pii = new PiiRedactor();
    private final Stage2ExtractionService service = new Stage2ExtractionService(
        repository,
        mock(SyntheticFixtureAdmissionVerifier.class),
        new ProviderOutputValidator(
            new VersionedSkillTaxonomyRegistry(new SkillTaxonomyProperties("mvp-1")),
            pii
        ),
        provider,
        router,
        operationKeys
    );
    private final Stage2Input input = new Stage2Input(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        0,
        1,
        7,
        1,
        new ParseResult(
            true,
            "SQL",
            3,
            3,
            1,
            false,
            null,
            null,
            null,
            pii.redactAndWindow("SQL", 512),
            null,
            null,
            null,
            false,
            false,
            0
        )
    );

    @Test
    void missingLiveFixtureMakesNoProviderCall() {
        assertThat(service.execute(input).safeFailureReason()).isEqualTo("ATTEMPTS_EXHAUSTED");
        verifyNoInteractions(provider);
    }

    @Test
    void sendsAnOpaqueOperationKeyForTheDurableAttempt() {
        when(repository.liveFixture(input)).thenReturn(
            Optional.of(new ExtractionRepository.Fixture("application/pdf", 42, "fixture"))
        );
        when(provider.extract(any())).thenReturn(
            ExtractionResponse.gateDenied("DENIED", LEVEL_1_LOCAL_TEXT_ANALYSIS, "mock", "v1")
        );
        service.execute(input);
        var captured = ArgumentCaptor.forClass(ExtractionRequest.class);
        verify(provider).extract(captured.capture());
        assertThat(captured.getValue().operationKey())
            .isEqualTo(operationKeys.forAttempt(input.jobId(), input.attempts()))
            .doesNotContain(input.jobId().toString());
    }

    @Test
    void logsOnlySafeOutcomeFields(CapturedOutput output) {
        when(repository.liveFixture(input)).thenReturn(
            Optional.of(new ExtractionRepository.Fixture("application/pdf", 42, "fixture"))
        );
        when(provider.extract(any())).thenReturn(
            ExtractionResponse.success(
                "synthetic raw output",
                LEVEL_1_LOCAL_TEXT_ANALYSIS,
                "mock",
                "invalid\nmetadata",
                1,
                1,
                null,
                null,
                false,
                null
            )
        );
        assertThat(service.execute(input).safeFailureReason()).isEqualTo("INVALID_EXTRACTION");
        assertThat(output.getOut())
            .contains(
                "stage2_extraction_outcome operationKey=" +
                    operationKeys.forAttempt(input.jobId(), input.attempts()),
                "providerId=mock modelVersion=redacted safeReason=INVALID_EXTRACTION gateDenied=false retryEligible=false"
            )
            .doesNotContain(input.jobId().toString(), "synthetic raw output", "invalid\nmetadata");
    }

    @Test
    void hardDenialAndTransientAndMalformedResponsesHaveDistinctOutcomes() {
        when(repository.liveFixture(input)).thenReturn(
            Optional.of(new ExtractionRepository.Fixture("application/pdf", 42, "fixture"))
        );
        when(provider.extract(any())).thenReturn(
            ExtractionResponse.gateDenied("DENIED", LEVEL_1_LOCAL_TEXT_ANALYSIS, "mock", "v1"),
            ExtractionResponse.transientFailure(
                "TEMPORARY",
                LEVEL_1_LOCAL_TEXT_ANALYSIS,
                "mock",
                "v1",
                null,
                false
            ),
            ExtractionResponse.success(
                "{}",
                LEVEL_1_LOCAL_TEXT_ANALYSIS,
                "mock",
                "v1",
                1,
                1,
                null,
                null,
                false,
                null
            )
        );
        var denied = service.execute(input);
        assertThat(denied.retryEligible()).isFalse();
        assertThat(denied.safeFailureReason()).isEqualTo("ATTEMPTS_EXHAUSTED");
        assertThat(service.execute(input).retryEligible()).isTrue();
        var invalid = service.execute(input);
        assertThat(invalid.retryEligible()).isFalse();
        assertThat(invalid.safeFailureReason()).isEqualTo("INVALID_EXTRACTION");
        assertThat(invalid.extractionPayloadJson()).isNull();
    }
}
