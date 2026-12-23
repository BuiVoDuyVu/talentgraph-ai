package com.talentgraph.ai.resumes.messaging;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "app.messaging.rabbitmq")
public record RabbitMqProperties(
    @DefaultValue("false") boolean enabled,
    @DefaultValue("localhost") String host,
    @DefaultValue("5672") int port,
    @DefaultValue("tg.resume.processing.exchange") String exchange,
    @DefaultValue("tg.resume.processing.queue") String queue,
    @DefaultValue("tg.resume.retry.exchange") String retryExchange,
    @DefaultValue("tg.resume.processing.retry.1.queue") String firstQueue,
    @DefaultValue("tg.resume.processing.retry.2.queue") String secondQueue,
    @DefaultValue("tg.resume.dlx") String dlx,
    @DefaultValue("tg.resume.processing.dlq") String dlq,
    @DefaultValue("5000") int firstTtlMs,
    @DefaultValue("10000") int secondTtlMs,
    @DefaultValue("4096") int maxMessageBytes,
    @DefaultValue("1") int prefetch,
    @DefaultValue("1") int concurrency,
    @DefaultValue("2") int maxConcurrentConsumers,
    @DefaultValue("2000") int timeoutMs
) {
    static final String RUN = "resume.processing.run";
    static final String DEAD = "resume.processing.dlq";
    static final String FIRST = "resume.processing.retry.1";
    static final String SECOND = "resume.processing.retry.2";

    public RabbitMqProperties {
        var names = Arrays.asList(exchange, queue, retryExchange, firstQueue, secondQueue, dlx, dlq);
        if (
            !names.stream().allMatch(RabbitMqProperties::validName) ||
            Set.copyOf(names).size() != names.size() ||
            host == null ||
            !host.matches("[A-Za-z0-9][A-Za-z0-9.-]{0,252}")
        ) {
            throw new IllegalArgumentException("Invalid broker address or topology");
        }
        bound(port, 1, 65535);
        bound(firstTtlMs, 50, 300000);
        bound(secondTtlMs, 50, 300000);
        bound(maxMessageBytes, 256, 65536);
        bound(prefetch, 1, 1);
        bound(maxConcurrentConsumers, 1, 16);
        bound(concurrency, 1, maxConcurrentConsumers);
        bound(timeoutMs, 100, 10000);
    }

    static String credential(String value) {
        if (
            value == null ||
            value.isBlank() ||
            !value.equals(value.strip()) ||
            value.equalsIgnoreCase("guest") ||
            value.toLowerCase(Locale.ROOT).startsWith("change_me_") ||
            value.codePoints().anyMatch(RabbitMqProperties::unsafeCharacter)
        ) {
            throw new IllegalArgumentException("Invalid broker credential");
        }
        return value;
    }

    private static boolean unsafeCharacter(int codePoint) {
        return switch (Character.getType(codePoint)) {
            case Character.CONTROL, Character.FORMAT, Character.SURROGATE -> true;
            default -> false;
        };
    }

    private static boolean validName(String name) {
        return name != null && name.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,126}") && !name.startsWith("amq.");
    }

    private static void bound(int value, int min, int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException("Invalid broker limits");
        }
    }
}
