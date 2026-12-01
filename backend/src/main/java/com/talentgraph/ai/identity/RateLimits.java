package com.talentgraph.ai.identity;

import java.security.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import com.talentgraph.ai.shared.api.*;
import org.springframework.stereotype.Component;

@Component
class RateLimits {
    private record Bucket(double tokens, long at) {}
    // Access order lets idle expiry stop at the first active bucket.
    private final LinkedHashMap<String,Bucket> buckets = new LinkedHashMap<>(128,0.75f,true);
    private final byte[] salt = new byte[32];
    RateLimits() { new SecureRandom().nextBytes(salt); }

    void login(String name) {
        try {
            var md = MessageDigest.getInstance("SHA-256");
            md.update(salt);
            take("login/"+HexFormat.of().formatHex(md.digest(name.getBytes(StandardCharsets.UTF_8))),5);
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    synchronized void take(String key, int capacity) {
        long now = System.nanoTime();
        while (!buckets.isEmpty() && now-buckets.firstEntry().getValue().at()>=600_000_000_000L) buckets.pollFirstEntry();
        var old = buckets.get(key);
        if (old==null && buckets.size()>=16384) throw new ApiException(ApiErrorCode.RATE_LIMITED,60);
        double tokens = old==null ? capacity : Math.min(capacity,old.tokens()+(now-old.at())*capacity/60_000_000_000d);
        if (tokens<1) {
            buckets.put(key,new Bucket(tokens,now));
            throw new ApiException(ApiErrorCode.RATE_LIMITED,(int)Math.ceil((1-tokens)*60/capacity));
        }
        buckets.put(key,new Bucket(tokens-1,now));
    }
}
