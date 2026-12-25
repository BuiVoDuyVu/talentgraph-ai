package com.talentgraph.ai.discovery.cache;

import com.talentgraph.ai.shared.ports.RateLimitStore;
import io.lettuce.core.RedisException;
import java.util.OptionalInt;
import org.springframework.stereotype.Component;

@Component
final class RedisRateLimitStore implements RateLimitStore {

    // One token is 60,000 units. Redis TIME keeps all app instances on the same clock.
    private static final String TAKE = """
        local now = redis.call('TIME')
        local ms = now[1] * 1000 + math.floor(now[2] / 1000)
        local capacity = tonumber(ARGV[1])
        local balance = capacity * 60000
        local state = redis.pcall('GETRANGE', KEYS[1], 0, 64)
        if type(state) ~= 'string' then return 60 end
        if state == '' and redis.call('EXISTS', KEYS[1]) == 1 then return 60 end
        if state ~= '' then
            local amount, at = string.match(state, '^(%d+):(%d+)$')
            if not at or #state > 64 then return 60 end
            local elapsed = math.max(0, ms - tonumber(at))
            balance = math.min(balance, tonumber(amount) + elapsed * capacity)
        end
        local wait = 0
        if balance >= 60000 then
            balance = balance - 60000
        else
            wait = math.ceil((60000 - balance) / (1000 * capacity))
        end
        redis.call('SET', KEYS[1], string.format('%.0f:%.0f', balance, ms), 'EX', 600)
        return wait
        """;

    private final RedisCacheStore redis;
    private final RedisCacheKeyCodec keys;
    private final boolean enabled;

    RedisRateLimitStore(RedisCacheStore redis, RedisCacheKeyCodec keys, RedisCacheProperties settings) {
        this.redis = redis;
        this.keys = keys;
        enabled = settings.enabled();
    }

    @Override
    public String opaqueKey(String subject) {
        return "tg:v1:rl:" + keys.tag("tg:v1:rl", subject);
    }

    @Override
    public OptionalInt retryAfter(String key, int capacity) {
        if (!enabled) return OptionalInt.empty();
        try {
            long wait = redis.take(TAKE, key, capacity);
            return OptionalInt.of(wait >= 0 && wait <= 60 ? (int) wait : 60);
        } catch (RedisException | IllegalStateException unavailable) {
            return OptionalInt.empty();
        }
    }
}
