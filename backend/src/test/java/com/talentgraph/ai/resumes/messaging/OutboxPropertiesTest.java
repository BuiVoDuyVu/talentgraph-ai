package com.talentgraph.ai.resumes.messaging;

import static org.assertj.core.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class OutboxPropertiesTest {

    private OutboxProperties bind(String setting) {
        String[] parts = setting.split("=");
        var source = new MapConfigurationPropertySource(Map.of("outbox." + parts[0], parts[1]));
        return new Binder(source).bind("outbox", OutboxProperties.class).get();
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "poll-interval-ms=49",
            "poll-interval-ms=60001",
            "lease-seconds=4",
            "lease-seconds=601",
            "batch-size=0",
            "batch-size=101",
            "max-attempts=0",
            "max-attempts=21",
            "base-backoff-ms=49",
            "base-backoff-ms=60001",
            "max-backoff-ms=999",
            "max-backoff-ms=300001",
        }
    )
    void invalidLimits(String setting) {
        assertThatThrownBy(() -> bind(setting)).isInstanceOf(BindException.class);
    }

    @Test
    void defaultsAndBoundedBackoff() {
        assertThat(bind("relay-enabled=true")).isEqualTo(
            new OutboxProperties(true, 1000, 30, 20, 5, 1000, 30000)
        );
        var largest = new OutboxProperties(true, 60000, 600, 100, 20, 60000, 300000);
        assertThat(largest.backoffMs(20)).isEqualTo(300000);
        assertThat(new OutboxProperties(false, 50, 5, 1, 1, 50, 50).backoffMs(1)).isEqualTo(50);
    }
}
