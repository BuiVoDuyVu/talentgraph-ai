package com.talentgraph.ai.resumes.messaging;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods = false)
class OutboxConfiguration {

    @Bean
    ResumeMessageCodec resumeCodec(RabbitMqProperties properties) {
        return new ResumeMessageCodec(properties.maxMessageBytes());
    }

    @Bean
    OutboxRepository outboxRepository(@Lazy JdbcTemplate db, OutboxProperties properties) {
        return new OutboxRepository(db, properties);
    }

    @Bean
    OutboxWriter outboxWriter(
        OutboxRepository repository,
        ResumeMessageCodec codec,
        ApplicationEventPublisher events
    ) {
        return new OutboxWriter(repository, codec, events);
    }
}
