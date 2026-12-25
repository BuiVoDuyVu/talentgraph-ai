package com.talentgraph.ai.shared.ports;

import java.util.OptionalInt;

/** A zero wait admits the request. An absent decision means the shared store is unavailable. */
public interface RateLimitStore {
    String opaqueKey(String subject);
    OptionalInt retryAfter(String key, int capacity);
}
