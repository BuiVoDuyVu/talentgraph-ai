package com.talentgraph.ai.discovery.cache;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class RedisCacheKeyCodec {

    private final SecretKeySpec signing;
    private final SecretKeySpec sealing;

    RedisCacheKeyCodec(byte[] secret) {
        var root = new SecretKeySpec(secret, "HmacSHA256");
        signing = new SecretKeySpec(mac(root, "tg:v1:cache:hmac"), "HmacSHA256");
        sealing = new SecretKeySpec(mac(root, "tg:v1:cache:aes-gcm"), "AES");
    }

    SecretKeySpec sealing() {
        return sealing;
    }

    String tag(String domain, String data) {
        return HexFormat.of().formatHex(mac(signing, domain + ":" + data));
    }

    boolean valid(String expected, String received) {
        return MessageDigest.isEqual(expected.getBytes(UTF_8), received.getBytes(UTF_8));
    }

    private static byte[] mac(SecretKeySpec key, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return mac.doFinal(value.getBytes(UTF_8));
        } catch (GeneralSecurityException unavailable) {
            throw new IllegalStateException("Cache MAC unavailable", unavailable);
        }
    }
}
