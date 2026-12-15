package com.talentgraph.ai.shared.api;

import java.util.List;

public class ApiException extends RuntimeException {

    private final ApiErrorCode code;
    private final Integer retryAfterSeconds;
    private final List<FieldErrorDetail> fieldErrors;
    private final String publicMessage;

    public ApiException(ApiErrorCode code, Integer retryAfterSeconds) {
        this(code, retryAfterSeconds, List.of());
    }

    public ApiException(ApiErrorCode code, Integer retryAfterSeconds, List<FieldErrorDetail> fieldErrors) {
        this(code, retryAfterSeconds, fieldErrors, null);
    }

    private ApiException(
        ApiErrorCode code,
        Integer retryAfterSeconds,
        List<FieldErrorDetail> fieldErrors,
        String publicMessage
    ) {
        this.code = code;
        this.retryAfterSeconds = retryAfterSeconds;
        this.fieldErrors = fieldErrors == null ? List.of() : List.copyOf(fieldErrors);
        this.publicMessage = publicMessage;
    }

    public static ApiException keywordSearchUnavailable() {
        return new ApiException(
            ApiErrorCode.SEARCH_UNAVAILABLE,
            5,
            List.of(),
            "Search temporarily unavailable."
        );
    }

    public static ApiException invalidField(String field) {
        return new ApiException(
            ApiErrorCode.INVALID_VALUE,
            null,
            List.of(new FieldErrorDetail(field, "INVALID_VALUE"))
        );
    }

    public ApiErrorCode code() {
        return code;
    }

    public Integer retryAfterSeconds() {
        return retryAfterSeconds;
    }

    public List<FieldErrorDetail> fieldErrors() {
        return fieldErrors;
    }

    String publicMessage() {
        return publicMessage;
    }
}
