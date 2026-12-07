package com.talentgraph.ai.resumes.extraction;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.talentgraph.ai.resumes.Stage2ExtractionHook;
import com.talentgraph.ai.resumes.SyntheticFixtureAdmissionVerifier;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.ports.AiModelRouterPort;
import com.talentgraph.ai.shared.ports.ExtractionProviderPort;
import com.talentgraph.ai.shared.ports.ExtractionProviderPort.ExtractionRequest;
import com.talentgraph.ai.shared.ports.ExtractionProviderPort.ExtractionResponse;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
final class Stage2ExtractionService implements Stage2ExtractionHook {

    private static final Logger LOG = LoggerFactory.getLogger(Stage2ExtractionService.class);
    private static final Pattern LOG_IDENTIFIER = Pattern.compile("[A-Za-z0-9._:-]{1,200}");
    private final ExtractionRepository repository;
    private final SyntheticFixtureAdmissionVerifier fixtures;
    private final ProviderOutputValidator validator;
    private final ExtractionProviderPort provider;
    private final AiModelRouterPort router;
    private final ExtractionOperationKey operationKeys;

    Stage2ExtractionService(
        ExtractionRepository repository,
        SyntheticFixtureAdmissionVerifier fixtures,
        ProviderOutputValidator validator,
        ExtractionProviderPort provider,
        AiModelRouterPort router,
        ExtractionOperationKey operationKeys
    ) {
        this.repository = repository;
        this.fixtures = fixtures;
        this.validator = validator;
        this.provider = provider;
        this.router = router;
        this.operationKeys = operationKeys;
    }

    @Override
    public Stage2Result execute(Stage2Input input) {
        String operationKey = operationKeys.forAttempt(input.jobId(), input.attempts());
        if (router.isPaidDispatchConfigured() || !verified(input)) {
            var result = failure(false, "ATTEMPTS_EXHAUSTED");
            logOutcome(operationKey, null, result, true);
            return result;
        }
        var response = provider.extract(request(input, operationKey));
        var result = finish(input, response);
        logOutcome(operationKey, response, result, response.gateDenied());
        return result;
    }

    private static ExtractionRequest request(Stage2Input input, String operationKey) {
        var window = input.parseResult().redactedWindow();
        return new ExtractionRequest(
            window.windowText(),
            window.baseOffsetCp(),
            ProviderOutputValidator.SCHEMA,
            ProviderOutputValidator.PROMPT,
            ExtractionRequest.MAX_ALLOWED_OUTPUT_TOKENS,
            true,
            true,
            false,
            operationKey
        );
    }

    private Stage2Result finish(Stage2Input input, ExtractionResponse response) {
        if (response.gateDenied()) return failure(false, "ATTEMPTS_EXHAUSTED");
        if (!response.success()) return failure(response.retryEligible(), "INVALID_EXTRACTION");
        try {
            String payload = validator.validate(response.rawModelJson(), input, response.modelVersion());
            return new Stage2Result(
                true,
                false,
                null,
                payload,
                ProviderOutputValidator.SCHEMA,
                ProviderOutputValidator.PROMPT,
                response.modelVersion(),
                validator.taxonomyVersion()
            );
        } catch (JsonProcessingException | ProviderOutputValidator.InvalidExtraction ex) {
            return failure(false, "INVALID_EXTRACTION");
        }
    }

    private static void logOutcome(
        String key,
        ExtractionResponse response,
        Stage2Result result,
        boolean gateDenied
    ) {
        LOG.info(
            "stage2_extraction_outcome operationKey={} providerId={} modelVersion={} safeReason={} gateDenied={} retryEligible={}",
            key,
            response == null ? "none" : logIdentifier(response.providerId()),
            response == null ? "none" : logIdentifier(response.modelVersion()),
            result.success() ? "VALIDATED" : result.safeFailureReason(),
            gateDenied,
            result.retryEligible()
        );
    }

    private static String logIdentifier(String value) {
        return value != null && LOG_IDENTIFIER.matcher(value).matches() ? value : "redacted";
    }

    private boolean verified(Stage2Input input) {
        var fixture = repository.liveFixture(input);
        if (fixture.isEmpty()) return false;
        var record = fixture.get();
        try {
            fixtures.requireVerifiedFixture(record.mediaType(), record.size(), record.digest());
            return true;
        } catch (ApiException denied) {
            return false;
        }
    }

    private static Stage2Result failure(boolean retry, String reason) {
        return new Stage2Result(false, retry, reason, null, null, null, null, null);
    }
}
