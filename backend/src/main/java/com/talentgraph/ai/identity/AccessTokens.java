package com.talentgraph.ai.identity;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import com.talentgraph.ai.shared.api.*;
import java.security.*;
import java.security.spec.*;
import java.time.*;
import java.util.*;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;
import static java.nio.charset.StandardCharsets.US_ASCII;

@Component
class AccessTokens {
    enum Role { CANDIDATE, RECRUITER, ADMIN }
    record Actor(UUID accountId, Role role) {}
    record Principal(Actor actor, UUID sid, long epoch) {}
    record Grant(Actor actor, String accessToken, Instant expiresAt) {}
    private final ObjectMapper json;
    private final Clock clock;
    private final String kid, issuer, audience;
    private final PrivateKey signing;
    private final Map<String,PublicKey> keys = new HashMap<>();
    private static final Base64.Encoder URL = Base64.getUrlEncoder().withoutPadding();

    AccessTokens(ObjectMapper mapper, Clock clock, Environment env) throws GeneralSecurityException {
        this.json = mapper.copy().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        this.clock = clock;
        kid = env.getProperty("app.auth.jwt.kid", "local");
        issuer = env.getProperty("app.auth.jwt.issuer", "talentgraph");
        audience = env.getProperty("app.auth.jwt.audience", "talentgraph-api");
        if (kid.isBlank() || issuer.isBlank() || audience.isBlank()) throw new IllegalArgumentException("Empty signing configuration");
        var configured = Binder.get(env).bind("app.auth.jwt.verification-keys",
                Bindable.mapOf(String.class,String.class)).orElse(Map.of());
        var encoded = env.getProperty("app.auth.jwt.private-key");
        var factory = KeyFactory.getInstance("Ed25519");
        if (encoded == null && configured.isEmpty() && env.acceptsProfiles(Profiles.of("local","test","postgres-it"))) {
            var pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            signing = pair.getPrivate();
            keys.put(kid, pair.getPublic());
        } else {
            if (encoded == null || !configured.containsKey(kid)) throw new IllegalStateException("Missing signing key configuration");
            signing = factory.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(encoded)));
            for (var entry : configured.entrySet()) keys.put(entry.getKey(), factory.generatePublic(
                    new X509EncodedKeySpec(Base64.getDecoder().decode(entry.getValue()))));
            if (!verify(keys.get(kid), new byte[0], sign(new byte[0]))) throw new InvalidKeyException("Key pair mismatch");
        }
    }

    private byte[] sign(byte[] input) throws GeneralSecurityException {
        var signature = Signature.getInstance("Ed25519");
        signature.initSign(signing);
        signature.update(input);
        return signature.sign();
    }

    private boolean verify(PublicKey key, byte[] input, byte[] bytes) throws GeneralSecurityException {
        var signature = Signature.getInstance("Ed25519");
        signature.initVerify(key);
        signature.update(input);
        return signature.verify(bytes);
    }

    Grant issue(Principal principal, Instant deadline) {
        var actor = principal.actor();
        long exp = Math.min(clock.instant().plusSeconds(900).getEpochSecond(), deadline.getEpochSecond());
        try {
            String header = URL.encodeToString(json.writeValueAsBytes(Map.of("alg","EdDSA","kid",kid)));
            String payload = URL.encodeToString(json.writeValueAsBytes(Map.of("iss",issuer,"aud",audience,"exp",exp,
                    "sub",actor.accountId(),"sid",principal.sid(),"epoch",principal.epoch(),"role",actor.role())));
            String input = header + "." + payload;
            return new Grant(actor, input + "." + URL.encodeToString(sign(input.getBytes(US_ASCII))), Instant.ofEpochSecond(exp));
        } catch (Exception failure) { throw new IllegalStateException("Signing unavailable"); }
    }

    Principal decode(String token) {
        try {
            if (token.length() > 4096 || !token.matches("[A-Za-z0-9_-]+[.][A-Za-z0-9_-]+[.][A-Za-z0-9_-]+")) throw denied();
            var parts = token.split("[.]");
            var h = json.readTree(segment(parts[0]));
            if (h.size()!=2 || !"EdDSA".equals(h.path("alg").textValue())) throw denied();
            var key = keys.get(h.path("kid").textValue());
            if (key == null || !verify(key, (parts[0]+"."+parts[1]).getBytes(US_ASCII), segment(parts[2]))) throw denied();
            var c = json.readTree(segment(parts[1]));
            if (!issuer.equals(c.path("iss").textValue()) || !audience.equals(c.path("aud").textValue()) ||
                    number(c,"exp") <= clock.instant().getEpochSecond()-30) throw denied();
            return new Principal(new Actor(uuid(c,"sub"), Role.valueOf(c.path("role").textValue())),
                    uuid(c,"sid"), number(c,"epoch"));
        } catch (Exception invalid) { throw denied(); }
    }

    private static byte[] segment(String value) {
        byte[] decoded = Base64.getUrlDecoder().decode(value);
        if (!URL.encodeToString(decoded).equals(value)) throw denied();
        return decoded;
    }

    private static UUID uuid(JsonNode c, String field) {
        String value = c.path(field).textValue();
        UUID id = UUID.fromString(value);
        if (!id.toString().equals(value)) throw denied();
        return id;
    }

    private static long number(JsonNode c, String field) {
        var n = c.path(field);
        if (!n.isIntegralNumber() || !n.canConvertToLong() || n.longValue()<0) throw denied();
        return n.longValue();
    }

    static ApiException denied() { return new ApiException(ApiErrorCode.UNAUTHENTICATED,null); }
}
