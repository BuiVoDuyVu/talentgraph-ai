package com.talentgraph.ai.discovery.cache;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class ScopedDiscoveryCache {

    private static final Logger LOG = LoggerFactory.getLogger(ScopedDiscoveryCache.class);

    public record Ticket(String key, String kind, int ttl) {}

    private final RedisCacheProperties settings;
    private final RedisCacheStore store;
    private final RedisCacheKeyCodec keys;
    private final CacheEpochs epochs;
    private final SearchPageCodec pages;

    ScopedDiscoveryCache(
        RedisCacheProperties settings,
        RedisCacheStore store,
        RedisCacheKeyCodec keys,
        CacheEpochs epochs
    ) {
        this.settings = settings;
        this.store = store;
        this.keys = keys;
        this.epochs = epochs;
        pages = new SearchPageCodec(keys);
    }

    public boolean enabled() {
        return settings.enabled();
    }

    public Ticket vector(boolean doc, String scope, long seq, String model, int dimensions, String input) {
        if (seq < 0 || !enabled()) return null;
        return safe("epoch", () -> {
            String kind = doc ? "demb" : "qemb";
            String owner = keys.tag(doc ? "owner" : "scope", scope);
            String epoch = doc ? epochs.owner(scope) : epochs.authority(scope);
            String item = keys.tag(kind, model + "\0" + dimensions + "\0" + input);
            String key = String.join(":", "tg:v1", kind, owner, epoch, Long.toString(seq), item);
            return new Ticket(
                key,
                kind,
                doc ? settings.documentEmbeddingTtlSeconds() : settings.queryEmbeddingTtlSeconds()
            );
        });
    }

    public Ticket search(String subject, boolean jobs, long seq, String request) {
        if (seq < 0 || !enabled()) return null;
        return safe("epoch", () ->
            new Ticket(
                String.join(
                    ":",
                    "tg:v1:srch",
                    keys.tag("scope", subject),
                    epochs.authority(subject),
                    epochs.corpusEpoch(jobs),
                    Long.toString(seq),
                    keys.tag("srch", request)
                ),
                "srch",
                settings.searchResultTtlSeconds()
            )
        );
    }

    public Optional<SearchPageCodec.Page> page(Ticket ticket) {
        return read(ticket, value -> pages.open(ticket.key(), value));
    }

    public void putPage(Ticket ticket, SearchPageCodec.Page page) {
        write(ticket, () -> pages.seal(ticket.key(), page));
    }

    public Optional<String> vector(Ticket ticket) {
        return read(ticket, value -> {
            if (value.length() < 66 || value.charAt(64) != ':') return null;
            String vector = value.substring(65);
            return keys.valid(keys.tag(ticket.key(), vector), value.substring(0, 64)) ? vector : null;
        });
    }

    public void putVector(Ticket ticket, String vector) {
        write(ticket, () -> keys.tag(ticket.key(), vector) + ":" + vector);
    }

    private <T> Optional<T> read(Ticket ticket, Function<String, T> decode) {
        if (ticket == null) return Optional.empty();
        T result = safe(ticket.kind(), () -> {
            String value = store.get(ticket.key(), settings.maxEntryBytes());
            return fits(value) ? decode.apply(value) : null;
        });
        LOG.info("discovery_cache op={} status={}", ticket.kind(), result == null ? "miss" : "hit");
        return Optional.ofNullable(result);
    }

    private boolean fits(String value) {
        return value != null && value.getBytes(StandardCharsets.UTF_8).length <= settings.maxEntryBytes();
    }

    private void write(Ticket ticket, Supplier<String> encode) {
        if (ticket == null) return;
        safe(ticket.kind(), () -> {
            String value = encode.get();
            if (fits(value)) store.put(ticket.key(), value, ticket.ttl());
            return true;
        });
    }

    private static <T> T safe(String operation, Supplier<T> action) {
        try {
            return action.get();
        } catch (RuntimeException failure) {
            LOG.info("discovery_cache op={} status=bypass", operation);
            return null;
        }
    }
}
