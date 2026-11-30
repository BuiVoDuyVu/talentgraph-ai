package com.talentgraph.ai.shared.api;

public class ApiException extends RuntimeException {
    private final ApiErrorCode code;
    private final Integer retryAfterSeconds;

    public ApiException(ApiErrorCode code, Integer retryAfterSeconds) {
        this.code = code;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public ApiErrorCode code() {
        return code;
    }

    public Integer retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
