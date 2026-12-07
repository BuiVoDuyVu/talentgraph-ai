package com.talentgraph.ai.resumes.extraction;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
final class ExtractionOperationKey {

    private static final String ALGORITHM = "HmacSHA256";
    private static final String DOMAIN = "tg-operation-key-v1:";
    private static final String PROPERTY = "app.ai.operation-key-hmac-key";
    private static final Set<String> EPHEMERAL_KEY_PROFILES = Set.of("local", "test", "postgres-it");
    private static final int KEY_BYTES = 32;
    private static final long UUID_VERSION_MASK = 0xffffffffffff0fffL;
    private static final long UUID_VERSION_4 = 0x0000000000004000L;
    private static final long UUID_VARIANT_MASK = 0x3fffffffffffffffL;
    private static final long UUID_RFC_VARIANT = 0x8000000000000000L;

    private final SecretKeySpec key;

    ExtractionOperationKey(Environment environment) {
        key = new SecretKeySpec(resolveKey(environment), ALGORITHM);
    }

    String forAttempt(UUID jobId, int attempts) {
        if (jobId == null || attempts < 1) {
            throw new IllegalArgumentException("Job ID and a positive attempt ordinal are required");
        }
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            var digest = ByteBuffer.wrap(mac.doFinal((DOMAIN + jobId).getBytes(StandardCharsets.UTF_8)));
            long most = (digest.getLong() & UUID_VERSION_MASK) | UUID_VERSION_4;
            long least = (digest.getLong() & UUID_VARIANT_MASK) | UUID_RFC_VARIANT;
            return new UUID(most, least) + ":" + attempts;
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Cannot derive extraction operation key", failure);
        }
    }

    private static byte[] resolveKey(Environment environment) {
        String configured = environment.getProperty(PROPERTY, "");
        if (!configured.isBlank() && !configured.strip().startsWith("CHANGE_ME_LOCAL_")) {
            return configured.getBytes(StandardCharsets.UTF_8);
        }
        String[] active = environment.getActiveProfiles();
        String[] effective = active.length > 0 ? active : environment.getDefaultProfiles();
        if (effective.length == 0 || !Arrays.stream(effective).allMatch(EPHEMERAL_KEY_PROFILES::contains)) {
            throw new IllegalStateException("Missing " + PROPERTY + " in non-local environment");
        }
        byte[] ephemeral = new byte[KEY_BYTES];
        new SecureRandom().nextBytes(ephemeral);
        return ephemeral;
    }
}
