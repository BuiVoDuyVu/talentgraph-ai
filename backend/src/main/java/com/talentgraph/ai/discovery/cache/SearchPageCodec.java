package com.talentgraph.ai.discovery.cache;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class SearchPageCodec {

    public record Ref(UUID id, long revision) {
        public Ref {
            if (id == null || revision < 0) throw new IllegalArgumentException("Invalid reference");
        }
    }

    public record Page(List<Ref> refs, String nextCursor, String mode) {
        public Page {
            refs = List.copyOf(refs);
            if (
                refs.size() > 100 ||
                refs.stream().map(Ref::id).distinct().count() != refs.size() ||
                !List.of("KEYWORD_ONLY", "SEMANTIC_ONLY", "HYBRID").contains(mode)
            ) throw new IllegalArgumentException("Invalid cached page");
        }
    }

    private static final int IV_BYTES = 12;
    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec key;
    private final JsonMapper json = JsonMapper.builder()
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
        .enable(
            DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
            DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
            DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
            DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES
        )
        .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
        .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
        .build();

    SearchPageCodec(RedisCacheKeyCodec keys) {
        key = keys.sealing();
    }

    String seal(String aad, Page page) {
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        try {
            byte[] body = cipher(Cipher.ENCRYPT_MODE, aad, iv).doFinal(json.writeValueAsBytes(page));
            return Base64.getEncoder().encodeToString(
                ByteBuffer.allocate(IV_BYTES + body.length).put(iv).put(body).array()
            );
        } catch (IOException | GeneralSecurityException failure) {
            throw new IllegalStateException("Cache encoding failed", failure);
        }
    }

    Page open(String aad, String value) {
        ByteBuffer body = ByteBuffer.wrap(Base64.getDecoder().decode(value));
        byte[] iv = new byte[IV_BYTES];
        body.get(iv);
        try {
            byte[] plain = cipher(Cipher.DECRYPT_MODE, aad, iv).doFinal(
                body.array(),
                IV_BYTES,
                body.remaining()
            );
            return decode(plain);
        } catch (GeneralSecurityException | IOException failure) {
            throw new IllegalArgumentException("Invalid cache entry", failure);
        }
    }

    Page decode(byte[] data) throws IOException {
        return json.readValue(data, Page.class);
    }

    private Cipher cipher(int op, String aad, byte[] iv) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(op, key, new GCMParameterSpec(128, iv));
        cipher.updateAAD(aad.getBytes(UTF_8));
        return cipher;
    }
}
