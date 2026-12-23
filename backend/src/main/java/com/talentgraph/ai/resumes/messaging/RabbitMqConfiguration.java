package com.talentgraph.ai.resumes.messaging;

import static com.talentgraph.ai.resumes.messaging.RabbitMqProperties.*;

import com.talentgraph.ai.resumes.ProcessingJobProperties;
import com.talentgraph.ai.resumes.ProcessingJobWorker;
import com.talentgraph.ai.resumes.parsing.ParserProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.messaging.rabbitmq.enabled", havingValue = "true")
class RabbitMqConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(RabbitMqConfiguration.class);
    private static final int CAPACITY = 10_000;

    @Bean
    CachingConnectionFactory resumeConnection(RabbitMqProperties p, Environment env) {
        String user = credential(env.getProperty("RABBITMQ_USER"));
        String secret = credential(env.getProperty("RABBITMQ_PASSWORD"));
        var factory = new CachingConnectionFactory(p.host(), p.port());
        factory.setUsername(user);
        factory.setPassword(secret);
        factory.setConnectionTimeout(p.timeoutMs());
        factory.getRabbitConnectionFactory().setHandshakeTimeout(p.timeoutMs());
        factory.getRabbitConnectionFactory().setChannelRpcTimeout(p.timeoutMs());
        factory.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        factory.setPublisherReturns(true);
        return factory;
    }

    @Bean
    RabbitAdmin resumeAdmin(CachingConnectionFactory factory) {
        return new RabbitAdmin(factory);
    }

    @Bean
    RabbitTemplate resumeTemplate(CachingConnectionFactory factory) {
        var template = new RabbitTemplate(factory);
        template.setMandatory(true);
        template.setReturnsCallback(returned ->
            LOG.info("resume_broker_publish status=RETURNED replyCode={}", returned.getReplyCode())
        );
        return template;
    }

    @Bean
    Declarables topology(RabbitMqProperties p) {
        var main = new DirectExchange(p.exchange(), true, false);
        var retry = new DirectExchange(p.retryExchange(), true, false);
        var dead = new DirectExchange(p.dlx(), true, false);
        Queue jobs = bounded(p.queue()).deadLetterExchange(p.dlx()).deadLetterRoutingKey(DEAD).build();
        Queue first = delay(p.firstQueue(), p.firstTtlMs(), p.exchange());
        Queue second = delay(p.secondQueue(), p.secondTtlMs(), p.exchange());
        Queue dlq = bounded(p.dlq()).build();
        return new Declarables(
            main,
            retry,
            dead,
            jobs,
            first,
            second,
            dlq,
            BindingBuilder.bind(jobs).to(main).with(RUN),
            BindingBuilder.bind(first).to(retry).with(FIRST),
            BindingBuilder.bind(second).to(retry).with(SECOND),
            BindingBuilder.bind(dlq).to(dead).with(DEAD)
        );
    }

    private QueueBuilder bounded(String name) {
        return QueueBuilder.durable(name).maxLength(CAPACITY).withArgument("x-overflow", "reject-publish");
    }

    private Queue delay(String name, int ttl, String exchange) {
        return bounded(name).ttl(ttl).deadLetterExchange(exchange).deadLetterRoutingKey(RUN).build();
    }

    @Bean
    ResumeJobPublisher resumePublisher(
        RabbitTemplate template,
        RabbitMqProperties p,
        ResumeMessageCodec codec
    ) {
        return new ResumeJobPublisher(template, p, codec);
    }

    @Bean
    OutboxRelayService outboxRelayService(
        PlatformTransactionManager manager,
        OutboxRepository repository,
        OutboxProperties props,
        ResumeJobPublisher publisher,
        ResumeMessageCodec codec
    ) {
        return new OutboxRelayService(manager, repository, props, publisher, codec);
    }

    @Bean
    OutboxWakeup outboxWakeup(OutboxRelayService relay) {
        return new OutboxWakeup(relay);
    }

    @Bean
    @ConditionalOnProperty(name = "app.messaging.outbox.relay-enabled", havingValue = "true")
    OutboxRelayScheduler outboxRelayScheduler(OutboxRelayService relay) {
        return new OutboxRelayScheduler(relay);
    }

    @Bean
    ResumeDeliveryRouter deliveryRouter(
        ProcessingJobWorker worker,
        ResumeJobPublisher publisher,
        ProcessingJobProperties jobs
    ) {
        return new ResumeDeliveryRouter(worker, publisher, jobs.maxAttempts());
    }

    @Bean
    SimpleMessageListenerContainer resumeListener(
        CachingConnectionFactory factory,
        RabbitMqProperties p,
        ParserProperties parser,
        ResumeMessageCodec codec,
        ResumeDeliveryRouter router
    ) {
        if (p.maxConcurrentConsumers() > parser.maxConcurrentParses()) {
            throw new IllegalArgumentException("Consumers exceed parser slots");
        }
        var container = new SimpleMessageListenerContainer(factory);
        container.setQueueNames(p.queue());
        container.setAcknowledgeMode(AcknowledgeMode.MANUAL);
        container.setDefaultRequeueRejected(false);
        container.setPrefetchCount(p.prefetch());
        container.setConcurrentConsumers(p.concurrency());
        container.setMaxConcurrentConsumers(p.maxConcurrentConsumers());
        container.setMissingQueuesFatal(false);
        container.setMessageListener(new ResumeJobConsumer(codec, router));
        return container;
    }
}
