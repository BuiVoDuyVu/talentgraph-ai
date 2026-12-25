package com.talentgraph.ai.discovery.cache;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Set;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RedisCacheProperties.class)
class RedisCacheConfiguration {

    private static final Set<String> LOCAL = Set.of("local", "test", "postgres-it");

    @Bean
    RedisCacheKeyCodec redisCacheKeys(Environment env) {
        String raw = env.getProperty("app.cache.hmac-key", env.getProperty("CACHE_HMAC_KEY", ""));
        if (env.containsProperty("CACHE_HMAC_KEY")) RedisCacheProperties.credential(
            env.getProperty("CACHE_HMAC_KEY")
        );
        if (!raw.isEmpty()) return new RedisCacheKeyCodec(
            RedisCacheProperties.credential(raw).getBytes(StandardCharsets.UTF_8)
        );
        if (env.getProperty("app.cache.redis.enabled", Boolean.class, false)) throw new IllegalStateException(
            "Shared Redis requires a stable cache key"
        );
        String[] active = env.getActiveProfiles();
        String[] profiles = active.length == 0 ? env.getDefaultProfiles() : active;
        if (
            profiles.length == 0 || !Arrays.stream(profiles).allMatch(LOCAL::contains)
        ) throw new IllegalStateException("Missing cache key");
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        return new RedisCacheKeyCodec(secret);
    }

    @Bean(destroyMethod = "close")
    RedisCacheStore redisCacheStore(RedisCacheProperties settings, Environment env) {
        String password = settings.enabled()
            ? RedisCacheProperties.credential(env.getProperty("REDIS_PASSWORD"))
            : null;
        return new RedisCacheStore(settings, password);
    }
}
