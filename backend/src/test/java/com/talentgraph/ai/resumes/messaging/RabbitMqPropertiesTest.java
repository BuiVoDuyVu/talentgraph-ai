package com.talentgraph.ai.resumes.messaging;

import static org.assertj.core.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.mock.env.MockEnvironment;

class RabbitMqPropertiesTest {

    static RabbitMqProperties defaults() {
        return bind("enabled", "true");
    }

    private static RabbitMqProperties bind(String name, String value) {
        var source = new MapConfigurationPropertySource(Map.of("broker." + name, value));
        return new Binder(source).bind("broker", RabbitMqProperties.class).get();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
        strings = {
            " ",
            "guest",
            " GUEST ",
            "Guest",
            "CHANGE_ME_LOCAL_PRIVATE",
            "change_me_local_private",
            "ChAnGe_Me_local",
        }
    )
    void rejectsUnsafeCredentials(String value) {
        var env = new MockEnvironment();
        if (value != null) env.setProperty("RABBITMQ_USER", value);
        var config = new RabbitMqConfiguration();
        assertThatIllegalArgumentException().isThrownBy(() -> config.resumeConnection(defaults(), env));
        env.setProperty("RABBITMQ_USER", "fixture");
        if (value != null) env.setProperty("RABBITMQ_PASSWORD", value);
        assertThatIllegalArgumentException().isThrownBy(() -> config.resumeConnection(defaults(), env));
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "first-ttl-ms=49",
            "second-ttl-ms=300001",
            "max-message-bytes=255",
            "max-message-bytes=65537",
            "prefetch=2",
            "concurrency=3",
            "max-concurrent-consumers=0",
            "queue=amq.reserved",
            "dlq=tg.resume.processing.queue",
            "host=bad/host",
            "timeout-ms=0",
        }
    )
    void rejectsInvalidBounds(String input) {
        var pair = input.split("=");
        assertThatThrownBy(() -> bind(pair[0], pair[1])).isInstanceOf(BindException.class);
    }

    @Test
    void rejectsEmbeddedControlFormatAndUnpairedSurrogate() {
        for (int codePoint : new int[] { 0x0001, 0x200B, 0xD800 }) {
            String value = "left" + Character.toString(codePoint) + "right";
            assertThatIllegalArgumentException().isThrownBy(() -> RabbitMqProperties.credential(value));
        }
    }

    @Test
    void rejectsNullTopologyName() {
        assertThatIllegalArgumentException().isThrownBy(() ->
            new RabbitMqProperties(
                true,
                "localhost",
                5672,
                null,
                "queue",
                "retry",
                "first",
                "second",
                "dlx",
                "dlq",
                5000,
                10000,
                4096,
                1,
                1,
                2,
                2000
            )
        );
    }

    @Test
    void topologyDefaults() {
        var props = defaults();
        assertThat(props.firstTtlMs()).isEqualTo(5000);
        assertThat(props.secondTtlMs()).isEqualTo(10000);
        assertThat(props.maxMessageBytes()).isEqualTo(4096);
        var topology = new RabbitMqConfiguration().topology(props);
        assertThat(topology.getDeclarablesByType(org.springframework.amqp.core.Queue.class))
            .hasSize(4)
            .allSatisfy(queue -> {
                assertThat(queue.isDurable()).isTrue();
                assertThat(queue.isAutoDelete()).isFalse();
                assertThat(queue.getArguments())
                    .containsEntry("x-overflow", "reject-publish")
                    .containsKey("x-max-length");
            });
    }
}
