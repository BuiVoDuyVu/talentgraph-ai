package com.talentgraph.ai.discovery.cache;

import com.talentgraph.ai.shared.ports.DiscoveryCacheInvalidationPort;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
final class CacheEpochs implements DiscoveryCacheInvalidationPort {

    private static final Logger LOG = LoggerFactory.getLogger(CacheEpochs.class);
    private static final String GLOBAL = "generation";
    private final RedisCacheKeyCodec keys;
    private final RedisCacheStore store;
    private final boolean enabled;
    private final AtomicLong failedBumps = new AtomicLong();
    private final AtomicBoolean recovering = new AtomicBoolean();

    CacheEpochs(RedisCacheKeyCodec keys, RedisCacheStore store, RedisCacheProperties settings) {
        this.keys = keys;
        this.store = store;
        enabled = settings.enabled();
    }

    String authority(String scope) {
        String[] parts = scope.split(":");
        String account = read("account:" + parts[parts.length - 1]);
        String company = parts.length == 3 ? read("company:" + parts[1]) : "";
        return keys.tag("generation", global() + account + company + read(scope));
    }

    String owner(String scope) {
        if (!scope.startsWith("PROFILE:")) return keys.tag("generation", global() + read(scope));
        String[] parts = scope.split(":");
        if (parts.length != 3) throw new IllegalArgumentException("Missing profile authority");
        return keys.tag("generation", global() + read("PROFILE:" + parts[1]) + read("account:" + parts[2]));
    }

    String corpusEpoch(boolean jobs) {
        return read(jobs ? "jobs" : "profiles");
    }

    private String global() {
        // A failed post-commit write fences all local lookups until a fresh generation is confirmed.
        long failures = failedBumps.get();
        if (failures != 0) recover(failures);
        return read(GLOBAL);
    }

    private void recover(long failures) {
        if (!recovering.compareAndSet(false, true)) throw new IllegalStateException("Recovery in progress");
        try {
            store.bump(key(GLOBAL));
            // Do not clear a new failure that raced the recovery write.
            if (!failedBumps.compareAndSet(failures, 0)) throw new IllegalStateException(
                "Invalidation pending"
            );
        } finally {
            recovering.set(false);
        }
    }

    private String read(String scope) {
        return store.epoch(key(scope));
    }

    private String key(String scope) {
        return "tg:v1:epoch:" + keys.tag("epoch", scope);
    }

    @Override
    public void profile(UUID id) {
        schedule("PROFILE:" + id, "profiles");
    }

    @Override
    public void company(UUID id) {
        schedule("COMPANY:" + id, "company:" + id, "jobs");
    }

    @Override
    public void account(UUID id) {
        schedule("account:" + id, "CANDIDATE:" + id, "profiles");
    }

    @Override
    public void membership(UUID company, UUID account) {
        schedule("COMPANY:" + company + ":" + account);
    }

    @Override
    public void corpus(boolean jobs) {
        schedule(jobs ? "jobs" : "profiles");
    }

    @Override
    public void replay() {
        if (!enabled) return;
        if (TransactionSynchronizationManager.isSynchronizationActive()) schedule(GLOBAL);
        else bump(List.of(GLOBAL));
    }

    private final class Pending implements TransactionSynchronization {

        private final Set<String> scopes = new LinkedHashSet<>();

        @Override
        public void afterCommit() {
            bump(scopes);
        }
    }

    private void schedule(String... scopes) {
        if (!enabled) return;
        // Spring suspends this list for REQUIRES_NEW and discards it on rollback.
        for (var synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            if (synchronization instanceof Pending pending) {
                pending.scopes.addAll(List.of(scopes));
                return;
            }
        }
        var pending = new Pending();
        pending.scopes.addAll(List.of(scopes));
        TransactionSynchronizationManager.registerSynchronization(pending);
    }

    private void bump(Iterable<String> scopes) {
        try {
            for (String scope : scopes) store.bump(key(scope));
        } catch (RuntimeException unavailable) {
            failedBumps.incrementAndGet();
            LOG.info("discovery_cache op=invalidate status=bypass");
        }
    }
}
