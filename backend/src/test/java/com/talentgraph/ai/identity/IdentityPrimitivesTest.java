package com.talentgraph.ai.identity;

import static org.assertj.core.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.shared.api.*;
import java.lang.management.*;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class IdentityPrimitivesTest {
    @Test void argonPolicyAndMeasuredCost() {
        var passwords=new Passwords();
        var pools=ManagementFactory.getMemoryPoolMXBeans().stream().filter(p->p.getType()==MemoryType.HEAP).toList();
        pools.forEach(MemoryPoolMXBean::resetPeakUsage);
        long start=System.nanoTime();
        var secret=" "+UUID.randomUUID()+"🌱 ";
        String digest=passwords.hash(secret);
        long elapsed=System.nanoTime()-start;
        long peak=pools.stream().mapToLong(p->p.getPeakUsage().getUsed()).sum();
        System.out.printf("TG-016 Argon2id %.1f ms, sum of heap pool peaks %.1f MiB%n",elapsed/1e6,peak/1048576d);
        assertThat(passwords.needsUpgrade(digest)).isFalse();
        assertThat(passwords.matches(secret,digest)).isTrue();
        assertThat(passwords.matches(secret.strip(),digest)).isFalse();
        assertThat(passwords.matches(secret,null)).isFalse();
        assertThat(passwords.needsUpgrade(digest.replace("t=3","t=2"))).isTrue();
        Passwords.validate("🌱".repeat(256),12);
        assertThatThrownBy(()->Passwords.validate("🌱".repeat(257),12)).isInstanceOf(ApiException.class);
    }

    @Test void busyPoolRejectsImmediatelyAndReleasesBothSlots() throws Exception {
        var p=new Passwords();
        var occupied=new CountDownLatch(2);
        var release=new CountDownLatch(1);
        try (var workers=Executors.newFixedThreadPool(2)) {
            for (int i=0;i<2;i++) workers.submit(()->p.bounded(()->{
                occupied.countDown();
                try { return release.await(5,TimeUnit.SECONDS); }
                catch (InterruptedException error) { throw new IllegalStateException(error); }
            }));
            try {
                assertThat(occupied.await(3,TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(()->p.hash(UUID.randomUUID().toString())).isInstanceOfSatisfying(ApiException.class,e->{
                    assertThat(e.code()).isEqualTo(ApiErrorCode.TEMPORARILY_UNAVAILABLE);
                    assertThat(e.retryAfterSeconds()).isPositive();
                });
            } finally { release.countDown(); }
        }
        assertThat(p.bounded(()->"available")).isEqualTo("available");
    }

    @Test void acceptsOnlyPinnedLocallySignedClaims() throws Exception {
        var pair=KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        var env=new MockEnvironment().withProperty("app.auth.jwt.kid","current")
                .withProperty("app.auth.jwt.verification-keys.current",Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()))
                .withProperty("app.auth.jwt.private-key",Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()));
        var json=new ObjectMapper();
        var clock=Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"),ZoneOffset.UTC);
        var tokens=new AccessTokens(json,clock,env);
        var actor=new AccessTokens.Actor(UUID.randomUUID(),AccessTokens.Role.CANDIDATE);
        var principal=new AccessTokens.Principal(actor,UUID.randomUUID(),7);
        var grant=tokens.issue(principal,clock.instant().plusSeconds(60));
        assertThat(tokens.decode(grant.accessToken())).isEqualTo(principal);
        assertThat(grant.expiresAt()).isEqualTo(clock.instant().plusSeconds(60));
        for (var mutation:List.of("none","HS256","RS256","kid","jwk","jku","x5u","crit","iss","aud","exp","sid","sub","role","epoch","signature")) {
            String[] parts=grant.accessToken().split("[.]");
            var h=(com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(Base64.getUrlDecoder().decode(parts[0]));
            var c=(com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(Base64.getUrlDecoder().decode(parts[1]));
            switch(mutation) {
                case "none","HS256","RS256" -> h.put("alg",mutation);
                case "kid","jwk","jku","x5u","crit" -> h.put(mutation,"untrusted");
                case "exp" -> c.put("exp",clock.instant().getEpochSecond()-31);
                case "signature" -> {}
                default -> c.put(mutation,"invalid");
            }
            var encoder=Base64.getUrlEncoder().withoutPadding();
            var body=encoder.encodeToString(json.writeValueAsBytes(h))+"."+encoder.encodeToString(json.writeValueAsBytes(c));
            var signer=Signature.getInstance("Ed25519");
            signer.initSign(pair.getPrivate());
            signer.update(body.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            byte[] signature=signer.sign();
            if (mutation.equals("signature")) signature[0]^=1;
            assertThatThrownBy(()->tokens.decode(body+"."+encoder.encodeToString(signature))).as(mutation)
                    .isInstanceOfSatisfying(ApiException.class,e->assertThat(e.code()).isEqualTo(ApiErrorCode.UNAUTHENTICATED));
        }
        assertThatThrownBy(()->new AccessTokens(json,clock,new MockEnvironment())).isInstanceOf(IllegalStateException.class);
    }
}
