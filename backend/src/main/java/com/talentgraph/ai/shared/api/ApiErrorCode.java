package com.talentgraph.ai.shared.api;

public enum ApiErrorCode {
    INVALID_REQUEST(400),
    INVALID_CURSOR(400),
    UNAUTHENTICATED(401),
    ROLE_DENIED(403),
    NOT_FOUND(404),
    REVISION_CONFLICT(409),
    INTENT_CONFLICT(409),
    INVALID_STATE(409),
    APPLICATION_HISTORY_FROZEN(409),
    EXTRACTION_PENDING(409),
    OVERSIZED(413),
    UNSUPPORTED_MEDIA(415),
    INVALID_VALUE(422),
    INVALID_EDGE(422),
    INVALID_EVIDENCE(422),
    RATE_LIMITED(429),
    SEARCH_UNAVAILABLE(503),
    TEMPORARILY_UNAVAILABLE(503);

    private final int status;

    ApiErrorCode(int status) {
        this.status = status;
    }

    public int status() {
        return status;
    }
}
