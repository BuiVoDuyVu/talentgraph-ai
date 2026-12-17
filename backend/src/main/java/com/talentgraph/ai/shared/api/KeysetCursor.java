package com.talentgraph.ai.shared.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class KeysetCursor {

    private static final int MAX_CURSOR_LENGTH = 2048;
    private static final Set<String> EPHEMERAL_KEY_PROFILES = Set.of("local", "test", "postgres-it");
    private static final Base64.Encoder URL_ENC = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DEC = Base64.getUrlDecoder();

    private final ObjectMapper json;
    private final byte[] hmacKey;

    public KeysetCursor(ObjectMapper json, Environment env) {
        this.json = json;
        this.hmacKey = resolveKey(env);
    }

    private static byte[] resolveKey(Environment env) {
        String configured = env.getProperty("app.cursor.hmac-key", "");
        if (!configured.isBlank() && !configured.strip().startsWith("CHANGE_ME_LOCAL_")) {
            return configured.getBytes(StandardCharsets.UTF_8);
        }
        String[] active = env.getActiveProfiles();
        String[] effective = active.length > 0 ? active : env.getDefaultProfiles();
        if (effective.length == 0 || !Arrays.stream(effective).allMatch(EPHEMERAL_KEY_PROFILES::contains)) {
            throw new IllegalStateException("Missing app.cursor.hmac-key in non-local environment");
        }
        byte[] ephemeral = new byte[32];
        new SecureRandom().nextBytes(ephemeral);
        return ephemeral;
    }

    public String encode(
        String scope,
        String route,
        String filtersHash,
        String sort,
        String rankingVersion,
        String lastKey
    ) {
        try {
            byte[] payload = json.writeValueAsBytes(
                Map.of("s", scope, "r", route, "f", filtersHash, "o", sort, "v", rankingVersion, "k", lastKey)
            );
            String body = URL_ENC.encodeToString(payload);
            String mac = URL_ENC.encodeToString(sign(body.getBytes(StandardCharsets.US_ASCII)));
            String cursor = body + "." + mac;
            if (cursor.length() > MAX_CURSOR_LENGTH) {
                throw new IllegalStateException("Cursor exceeds maximum wire length");
            }
            return cursor;
        } catch (Exception failure) {
            throw new IllegalStateException("Cursor encoding failed", failure);
        }
    }

    public String decode(
        String cursor,
        String scope,
        String route,
        String filtersHash,
        String sort,
        String rankingVersion
    ) {
        if (cursor == null) {
            return null;
        }
        if (cursor.length() > MAX_CURSOR_LENGTH || !cursor.matches("[A-Za-z0-9_-]+[.][A-Za-z0-9_-]+")) {
            throw invalidCursor();
        }
        try {
            String[] parts = cursor.split("[.]");
            byte[] expectedMac = sign(parts[0].getBytes(StandardCharsets.US_ASCII));
            byte[] suppliedMac = URL_DEC.decode(parts[1]);
            if (
                !URL_ENC.encodeToString(suppliedMac).equals(parts[1]) ||
                !MessageDigest.isEqual(expectedMac, suppliedMac)
            ) {
                throw invalidCursor();
            }
            byte[] decoded = URL_DEC.decode(parts[0]);
            if (!URL_ENC.encodeToString(decoded).equals(parts[0])) {
                throw invalidCursor();
            }
            var node = json.readTree(decoded);
            if (
                !node.isObject() ||
                node.size() != 6 ||
                !scope.equals(node.path("s").textValue()) ||
                !route.equals(node.path("r").textValue()) ||
                !filtersHash.equals(node.path("f").textValue()) ||
                !sort.equals(node.path("o").textValue()) ||
                !rankingVersion.equals(node.path("v").textValue()) ||
                !node.path("k").isTextual()
            ) {
                throw invalidCursor();
            }
            return node.get("k").textValue();
        } catch (ApiException e) {
            throw e;
        } catch (Exception invalid) {
            throw invalidCursor();
        }
    }

    public static String sha256Hex(String canonicalInput) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                canonicalInput.getBytes(StandardCharsets.UTF_8)
            );
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private byte[] sign(byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(hmacKey, "HmacSHA256"));
        mac.update("tg-cursor-v1:".getBytes(StandardCharsets.US_ASCII));
        return mac.doFinal(data);
    }

    private static ApiException invalidCursor() {
        return new ApiException(ApiErrorCode.INVALID_CURSOR, null);
    }
}
