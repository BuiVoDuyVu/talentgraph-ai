package com.talentgraph.ai.identity;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.ports.RateLimitStore;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@Tag("security-redis-it")
@ActiveProfiles("test")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@SpringBootTest(properties = { "app.cache.redis.enabled=true", "app.security.trusted-proxies=10.7.0.0/16" })
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class SecurityRedisIT {

    @Autowired
    RateLimitStore store;

    @Autowired
    MockMvc mvc;

    private static RedisClient client;
    private static StatefulRedisConnection<String, String> connection;
    private static RedisCommands<String, String> redis;

    @BeforeAll
    static void openProbe() {
        client = RedisClient.create(
            RedisURI.Builder.redis("redis")
                .withPassword(System.getenv("REDIS_PASSWORD").toCharArray())
                .withTimeout(Duration.ofSeconds(3))
                .build()
        );
        connection = client.connect();
        redis = connection.sync();
    }

    @AfterAll
    static void closeProbe() {
        if (connection != null) connection.close();
        if (client != null) client.shutdown();
    }

    @Test
    @Order(1)
    void sharesAllFiveOpaqueStringBucketsWithBoundedTtl() {
        var node = new RateLimits(store);
        node.login("Tg48PrivateMarker");
        node.take("upload/Tg48PrivateMarker", 3);
        node.take("auth/192.0.2.45", 10);
        node.take("anonymous/192.0.2.45", 120);
        node.take("account/Tg48PrivateMarker", 120);
        var keys = redis.keys("tg:v1:rl:*");
        assertThat(keys).hasSize(5);
        for (String key : keys) {
            assertThat(key).matches("tg:v1:rl:[a-f0-9]{64}");
            assertThat(redis.type(key)).isEqualTo("string");
            assertThat(redis.ttl(key)).isBetween(1L, 600L);
            assertThat(redis.get(key)).matches("[0-9]+:[0-9]+");
        }
    }

    @Test
    @Order(2)
    void concurrentIndependentLimitersShareOneAtomicBudget() throws Exception {
        var nodes = List.of(new RateLimits(store), new RateLimits(store));
        try (var pool = Executors.newFixedThreadPool(8)) {
            var futures = IntStream.range(0, 24)
                .mapToObj(i -> pool.submit(() -> admitted(nodes.get(i % 2), "upload/burst", 3)))
                .toList();
            int total = 0;
            for (var result : futures) if (result.get(10, TimeUnit.SECONDS)) total++;
            assertThat(total).isEqualTo(3);
        }
    }

    private boolean admitted(RateLimits limiter, String subject, int capacity) {
        try {
            limiter.take(subject, capacity);
            return true;
        } catch (ApiException denied) {
            assertThat(denied.code()).isEqualTo(ApiErrorCode.RATE_LIMITED);
            assertThat(denied.retryAfterSeconds()).isBetween(1, 60);
            return false;
        }
    }

    @Test
    @Order(3)
    void enforcesTheSharedDecisionAtTheWebBoundary() throws Exception {
        var independent = new RateLimits(store);
        for (int i = 0; i < 10; i++) independent.take("auth/198.51.100.53", 10);
        mvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(req -> {
                        req.setRemoteAddr("10.7.1.3");
                        return req;
                    })
                    .header("X-Forwarded-For", "192.0.2.8", "198.51.100.53,10.7.2.6")
            )
            .andExpect(status().isTooManyRequests())
            .andExpect(header().exists("Retry-After"))
            .andExpect(jsonPath("$.errorCode").value("RATE_LIMITED"));
    }

    @Test
    @Order(4)
    void rejectsCorruptBucketInsteadOfGrantingMoreTokens() {
        String key = store.opaqueKey("login/corrupt");
        for (String invalid : List.of("bad", "", "9".repeat(65))) {
            redis.setex(key, 600, invalid);
            assertThat(store.retryAfter(key, 5)).hasValue(60);
        }
        redis.del(key);
        redis.lpush(key, "wrong-type");
        redis.expire(key, 600);
        assertThat(store.retryAfter(key, 5)).hasValue(60);
        redis.del(key);
    }

    @Test
    @Order(5)
    void redisOutageRetainsLocalQuotaAndAdmitsUnrelatedSubjects() {
        var node = new RateLimits(store);
        for (int i = 0; i < 3; i++) node.take("upload/outage", 3);
        redis.shutdown(false);
        assertThat(store.retryAfter(store.opaqueKey("upload/outage"), 3)).isEmpty();
        assertThat(admitted(node, "upload/outage", 3)).isFalse();
        for (int i = 0; i < 3; i++) node.take("upload/fresh", 3);
        assertThat(admitted(node, "upload/fresh", 3)).isFalse();
    }
}
