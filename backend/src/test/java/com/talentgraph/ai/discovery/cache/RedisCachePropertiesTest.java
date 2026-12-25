package com.talentgraph.ai.discovery.cache;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

class RedisCachePropertiesTest {

    @Test
    void acceptsOnlyBoundedSettings() {
        new RedisCacheProperties(true, "redis", 1, 50, 10, 10, 5, 1024);
        new RedisCacheProperties(true, "localhost", 65535, 5000, 900, 900, 900, 65536);
        assertThatThrownBy(() ->
            new RedisCacheProperties(true, "bad://host", 1, 50, 10, 10, 5, 1024)
        ).isInstanceOf(IllegalArgumentException.class);
        int[] lower = { 1, 50, 10, 10, 5, 1024 };
        int[] upper = { 65535, 5000, 900, 900, 900, 65536 };
        for (int i = 0; i < lower.length; i++) {
            int[] bad = lower.clone();
            bad[i]--;
            reject(bad);
            bad[i] = upper[i] + 1;
            reject(bad);
        }
    }

    private void reject(int[] v) {
        assertThatThrownBy(() ->
            new RedisCacheProperties(true, "redis", v[0], v[1], v[2], v[3], v[4], v[5])
        ).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "", " ", "Guest", "foo bar", "cHanGe_ME_x", "test\n", "a\u200bb", "\ud800" })
    void rejectsUnsafeCredentials(String value) {
        assertThatThrownBy(() -> RedisCacheProperties.credential(value)).isInstanceOf(
            IllegalArgumentException.class
        );
    }

    @Test
    void sharedRedisCannotUsePerInstanceRandomKeysEvenInTest() {
        var env = new MockEnvironment().withProperty("app.cache.redis.enabled", "true");
        env.setActiveProfiles("test");
        var config = new RedisCacheConfiguration();
        assertThatThrownBy(() -> config.redisCacheKeys(env))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("Shared Redis requires a stable cache key");
        env.setProperty("app.cache.hmac-key", java.util.UUID.randomUUID().toString());
        var first = config.redisCacheKeys(env);
        var second = config.redisCacheKeys(env);
        assertThat(first.tag("tg:v1:rl", "login/synthetic")).isEqualTo(
            second.tag("tg:v1:rl", "login/synthetic")
        );
    }

    @Test
    void missingKeyRequiresOnlySafeProfiles() {
        var env = new MockEnvironment();
        var config = new RedisCacheConfiguration();
        env.setDefaultProfiles("local");
        assertThat(config.redisCacheKeys(env)).isNotNull();
        env.setActiveProfiles("test", "postgres-it");
        assertThat(config.redisCacheKeys(env)).isNotNull();
        env.setActiveProfiles("test", "prod");
        assertThatThrownBy(() -> config.redisCacheKeys(env)).isInstanceOf(IllegalStateException.class);
        env.setActiveProfiles("test");
        env.setProperty("CACHE_HMAC_KEY", "");
        assertThatThrownBy(() -> config.redisCacheKeys(env)).isInstanceOf(IllegalArgumentException.class);
    }
}
