package com.talentgraph.ai.shared.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ApiErrorResponse(
        int status, ApiErrorCode errorCode, String message, UUID correlationId,
        Instant timestamp, String path, boolean retryable,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<FieldErrorDetail> fieldErrors) {}
