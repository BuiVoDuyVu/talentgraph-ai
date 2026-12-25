package com.talentgraph.ai.discovery.cache;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.ScriptOutputType;
import io.lettuce.core.SetArgs;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;

class RedisCacheStore implements AutoCloseable {

    private static final long EPOCH_TTL = 900;
    private final RedisClient client;
    private final ReentrantLock reconnect = new ReentrantLock();
    private final LongSupplier nanoTime;
    private final long cooldown;
    private volatile StatefulRedisConnection<String, String> connection;
    private long nextReconnectNanos;
    private boolean closed;

    RedisCacheStore(RedisCacheProperties p, String password) {
        this(p.enabled() ? createClient(p, password) : null, p.timeoutMs(), System::nanoTime);
    }

    RedisCacheStore(RedisClient client, int timeoutMs, LongSupplier nanoTime) {
        this.client = client;
        this.nanoTime = nanoTime;
        cooldown = TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        nextReconnectNanos = nanoTime.getAsLong();
    }

    private static RedisClient createClient(RedisCacheProperties p, String password) {
        Duration timeout = Duration.ofMillis(p.timeoutMs());
        var uri = RedisURI.Builder.redis(p.host(), p.port())
            .withPassword(password.toCharArray())
            .withTimeout(timeout)
            .build();
        var client = RedisClient.create(uri);
        client.setOptions(
            ClientOptions.builder()
                .autoReconnect(false)
                .socketOptions(SocketOptions.builder().connectTimeout(timeout).build())
                .build()
        );
        return client;
    }

    private RedisCommands<String, String> commands() {
        var current = connection;
        if (current != null && current.isOpen()) return current.sync();
        if (!reconnect.tryLock()) throw new IllegalStateException("Redis reconnect in progress");
        try {
            if (
                closed || client == null || nanoTime.getAsLong() - nextReconnectNanos < 0
            ) throw new IllegalStateException("Redis unavailable");
            if (connection == null || !connection.isOpen()) connect();
            return connection.sync();
        } finally {
            reconnect.unlock();
        }
    }

    private void connect() {
        try {
            var stale = connection;
            connection = null;
            if (stale != null) stale.close();
            connection = client.connect();
        } catch (RuntimeException failure) {
            nextReconnectNanos = nanoTime.getAsLong() + cooldown;
            throw failure;
        }
    }

    long take(String script, String key, int capacity) {
        return limiterCommands().eval(
            script,
            ScriptOutputType.INTEGER,
            new String[] { key },
            Integer.toString(capacity)
        );
    }

    private RedisCommands<String, String> limiterCommands() {
        var current = connection;
        if (current != null && current.isOpen()) return current.sync();
        // Coalesce cold starts so concurrent first requests do not get independent local quotas.
        synchronized (this) {
            return commands();
        }
    }

    String get(String key, int maxBytes) {
        String value = commands().getrange(key, 0, maxBytes);
        return value.isEmpty() ? null : value;
    }

    void put(String key, String value, int ttl) {
        commands().setex(key, ttl, value);
    }

    String epoch(String key) {
        String value = get(key, 32);
        if (value == null) {
            commands().set(key, token(), SetArgs.Builder.nx().ex(EPOCH_TTL));
            value = get(key, 32);
        }
        if (value == null || !value.matches("[a-f0-9]{32}")) throw new IllegalStateException("Invalid epoch");
        return value;
    }

    void bump(String key) {
        commands().setex(key, EPOCH_TTL, token());
    }

    private static String token() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    @Override
    public void close() {
        reconnect.lock();
        try {
            if (closed) return;
            closed = true;
            var stale = connection;
            connection = null;
            if (stale != null) stale.close();
        } finally {
            reconnect.unlock();
        }
        if (client != null) client.shutdown();
    }
}
