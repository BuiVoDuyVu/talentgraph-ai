package com.talentgraph.ai.shared.api;

import java.util.List;

public class ApiException extends RuntimeException {
    private final ApiErrorCode code;
    private final Integer retryAfterSeconds;
    private final List<FieldErrorDetail> fieldErrors;

    public ApiException(ApiErrorCode code, Integer retryAfterSeconds) {
        this(code, retryAfterSeconds, List.of());
    }

    public ApiException(ApiErrorCode code, Integer retryAfterSeconds, List<FieldErrorDetail> fieldErrors) {
        this.code = code;
        this.retryAfterSeconds = retryAfterSeconds;
        this.fieldErrors = fieldErrors == null ? List.of() : List.copyOf(fieldErrors);
    }

    public static ApiException invalidField(String field) {
        return new ApiException(ApiErrorCode.INVALID_VALUE, null,
                List.of(new FieldErrorDetail(field, "INVALID_VALUE")));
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
}
