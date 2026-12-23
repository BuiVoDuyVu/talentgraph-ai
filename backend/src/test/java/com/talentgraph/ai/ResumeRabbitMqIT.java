package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import com.talentgraph.ai.resumes.ProcessingJobWorker;
import com.talentgraph.ai.resumes.Stage2ExtractionHook;
import com.talentgraph.ai.resumes.messaging.RabbitMqProperties;
import com.talentgraph.ai.resumes.messaging.ResumeProcessingJobCreatedEvent;
import com.talentgraph.ai.shared.web.CorrelationIdFilter;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;

@Tag("rabbitmq-it")
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "app.messaging.rabbitmq.enabled=true",
        "app.messaging.rabbitmq.first-ttl-ms=500",
        "app.messaging.rabbitmq.second-ttl-ms=750",
        "app.messaging.rabbitmq.concurrency=2",
        "app.messaging.rabbitmq.timeout-ms=7000",
        "app.rate-limits.upload-per-minute=30",
    }
)
class ResumeRabbitMqIT {

    private static final Duration LIMIT = Duration.ofSeconds(40);

    @TempDir
    static Path root;

    @DynamicPropertySource
    static void paths(DynamicPropertyRegistry registry) {
        registry.add("app.storage.local-root", () -> root.resolve("storage").toString());
        registry.add("spring.servlet.multipart.location", () ->
            root.resolve("storage/multipart-tmp").toString()
        );
        registry.add("app.revocation.journal-path", () -> root.resolve("journal/log").toString());
        registry.add("app.revocation.checkpoint-path", () -> root.resolve("journal/checkpoint").toString());
    }

    @TestConfiguration
    static class Hooks {

        @Bean
        @Primary
        Probe probe(@Qualifier("stage2ExtractionService") Stage2ExtractionHook delegate) {
            return new Probe(delegate);
        }
    }

    static class Probe implements Stage2ExtractionHook {

        private final Stage2ExtractionHook delegate;
        final AtomicInteger calls = new AtomicInteger();
        volatile int failures;
        volatile boolean permanent;
        volatile String correlation;

        Probe(Stage2ExtractionHook delegate) {
            this.delegate = delegate;
        }

        public Stage2Result execute(Stage2Input input) {
            correlation = MDC.get(CorrelationIdFilter.ATTRIBUTE);
            if (permanent) {
                return new Stage2Result(false, false, "INVALID_EXTRACTION", null, null, null, null, null);
            }
            if (calls.incrementAndGet() <= failures) {
                return new Stage2Result(false, true, "INVALID_EXTRACTION", null, null, null, null, null);
            }
            return delegate.execute(input);
        }
    }

    @Autowired
    TestRestTemplate http;

    @Autowired
    AdminPopulationGuard accounts;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ProcessingJobWorker worker;

    @Autowired
    Probe probe;

    @Autowired
    RabbitTemplate template;

    @Autowired
    RabbitAdmin admin;

    @Autowired
    RabbitMqProperties broker;

    @Autowired
    SimpleMessageListenerContainer listener;

    @Autowired
    ObjectMapper mapper;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    ApplicationEventPublisher events;

    private final List<Integer> deferrals = new CopyOnWriteArrayList<>();
    private final List<Long> delays = new CopyOnWriteArrayList<>();
    private final List<Long> elapsed = new CopyOnWriteArrayList<>();
    private long lastPublish;
    private volatile Message original;

    @BeforeEach
    void prepare() {
        assertThat(jdbc.queryForObject("SELECT current_database()", String.class)).isEqualTo(
            "talentgraph_test"
        );
        probe.calls.set(0);
        probe.failures = 0;
        probe.permanent = false;
        admin.purgeQueue(broker.dlq(), false);
        template.setBeforePublishPostProcessors(this::observe);
        await()
            .atMost(LIMIT)
            .until(() -> listener.getActiveConsumerCount() == 2);
    }

    private synchronized Message observe(Message message) {
        var headers = message.getMessageProperties();
        Integer attempt = headers.getHeader("x-tg-attempt");
        if (attempt == null) return message;
        if (attempt == 1) {
            original = message;
            return message;
        }
        Integer deferred = headers.getHeader("x-tg-defer-count");
        if (deferred == 0) lastPublish = System.nanoTime();
        if (deferred == 1) {
            elapsed.add(Duration.ofNanos(System.nanoTime() - lastPublish).toMillis());
            UUID id = UUID.fromString(json(message).get("jobId").asText());
            advanceAfterRealDeferral(id, attempt - 1);
        }
        return message;
    }

    private void advanceAfterRealDeferral(UUID id, int attempts) {
        // Only the isolated row observed on a real NOT_DUE_YET reroute may be made due.
        delays.add(
            jdbc.queryForObject(
                """
                SELECT round(extract(epoch FROM (next_attempt_at - updated_at)) * 1000)
                FROM processing_job WHERE id = ? AND attempts = ? AND state = 'PENDING'
                """,
                Long.class,
                id,
                attempts
            )
        );
        int moved = jdbc.update(
            """
            UPDATE processing_job SET next_attempt_at = clock_timestamp()
            WHERE id = ? AND attempts = ? AND state = 'PENDING' AND next_attempt_at > clock_timestamp()
            """,
            id,
            attempts
        );
        if (moved == 1) deferrals.add(attempts);
    }

    private JsonNode json(Message message) {
        try {
            return mapper.readTree(message.getBody());
        } catch (java.io.IOException invalid) {
            throw new IllegalStateException("Invalid test response");
        }
    }

    private HttpHeaders signIn(String role) {
        String login = "tg44-" + UUID.randomUUID().toString().substring(0, 12);
        String pass = UUID.randomUUID().toString();
        accounts.provision(login, pass, role);
        var headers = new HttpHeaders();
        headers.setOrigin("http://localhost:5173");
        var request = new HttpEntity<>(Map.of("login", login, "password", pass), headers);
        var response = http.postForEntity("/api/v1/auth/sessions", request, JsonNode.class);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        headers.setBearerAuth(response.getBody().get("accessToken").asText());
        return headers;
    }

    record Upload(UUID id, String resume, String correlation) {}

    private Upload upload() throws Exception {
        HttpHeaders headers = signIn("CANDIDATE");
        var profile = Map.of("headline", "Synthetic messaging profile", "syntheticFixture", true);
        var created = http.postForEntity(
            "/api/v1/profile",
            new HttpEntity<>(profile, headers),
            JsonNode.class
        );
        assertThat(created.getStatusCode().value()).isEqualTo(201);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.set("Idempotency-Key", UUID.randomUUID().toString());
        var form = fixtureForm();
        var response = http.postForEntity("/api/v1/resumes", new HttpEntity<>(form, headers), JsonNode.class);
        assertThat(response.getStatusCode().value()).isEqualTo(202);
        var body = response.getBody();
        return new Upload(
            UUID.fromString(body.get("processingJobId").asText()),
            body.get("resumeId").asText(),
            response.getHeaders().getFirst("X-Correlation-Id")
        );
    }

    private LinkedMultiValueMap<String, Object> fixtureForm() throws java.io.IOException {
        var form = new LinkedMultiValueMap<String, Object>();
        form.add("syntheticFixture", "true");
        var file = new ClassPathResource("fixtures/synthetic/synthetic-candidate-fullstack-intern.docx");
        var bytes = new ByteArrayResource(file.getContentAsByteArray()) {
            @Override
            public String getFilename() {
                return "fixture.docx";
            }
        };
        var part = new HttpHeaders();
        part.setContentType(
            MediaType.parseMediaType(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            )
        );
        form.add("file", new HttpEntity<>(bytes, part));
        return form;
    }

    private String state(UUID id) {
        return jdbc.queryForObject("SELECT state FROM processing_job WHERE id=?", String.class, id);
    }

    private void completed(UUID id, int attempts) {
        await()
            .atMost(LIMIT)
            .until(() -> "COMPLETED".equals(state(id)));
        assertThat(
            jdbc.queryForObject(
                """
                SELECT count(*) FROM processing_job j JOIN extraction e ON e.processing_job_id=j.id
                WHERE j.id=? AND j.attempts=?
                """,
                Integer.class,
                id,
                attempts
            )
        ).isOne();
        assertThat(
            jdbc.queryForObject("SELECT coalesce(sum(actual_settled),0) FROM cost_entry", BigDecimal.class)
        ).isZero();
        assertThat(template.receive(broker.dlq(), 200)).isNull();
    }

    private JsonNode dead(String reason) {
        Message message = template.receive(broker.dlq(), LIMIT.toMillis());
        assertThat(message).isNotNull();
        assertThat(message.getMessageProperties().getHeaders()).doesNotContainKeys("__TypeId__", "private");
        var body = json(message);
        assertThat(body.path("reason").asText()).isEqualTo(reason);
        assertThat(body.toString()).doesNotContain("tg17-private-", "objectKey", "profileId", "fixture.docx");
        return body;
    }

    @Test
    void uploadAndRollback() throws Exception {
        tx.executeWithoutResult(status -> {
            events.publishEvent(ResumeProcessingJobCreatedEvent.upload(UUID.randomUUID()));
            status.setRollbackOnly();
        });
        assertThat(original).isNull();
        var result = upload();
        completed(result.id(), 1);
        assertThat(probe.correlation).isEqualTo(result.correlation()).isNotBlank();
        assertThat(probe.calls.get()).isOne();
    }

    private void assertDelay(UUID job, int attempt, int ttl) {
        long expected = ProcessingJobWorker.computeBackoffMs(job, attempt);
        assertThat(deferrals).contains(attempt);
        assertThat(delays.get(attempt - 1)).isBetween(expected - 5, expected + 5);
        assertThat(elapsed.get(attempt - 1)).isGreaterThanOrEqualTo(ttl - 10L);
    }

    @Test
    void transientRetry() throws Exception {
        probe.failures = 1;
        UUID id = upload().id();
        completed(id, 2);
        assertDelay(id, 1, broker.firstTtlMs());
        assertThat(probe.calls.get()).isEqualTo(2);
    }

    @Test
    void exhaustion() throws Exception {
        probe.failures = 3;
        UUID id = upload().id();
        var body = dead("ATTEMPTS_EXHAUSTED");
        assertThat(body.get("jobId").asText()).isEqualTo(id.toString());
        assertThat(body.get("attempts").asInt()).isEqualTo(3);
        assertThat(state(id)).isEqualTo("FAILED");
        assertThat(worker.attemptsExhausted(id)).isTrue();
        assertDelay(id, 1, broker.firstTtlMs());
        assertDelay(id, 2, broker.secondTtlMs());
        assertThat(probe.calls.get()).isEqualTo(3);
        assertThat(template.receive(broker.dlq(), 500)).isNull();
    }

    @Test
    void poison() throws Exception {
        for (byte[] bytes : List.of(
            "{".getBytes(),
            new byte[4097],
            "{\"objectKey\":\"tg17-private-\"}".getBytes()
        )) {
            var message = new Message(bytes);
            message.getMessageProperties().setHeader("private", "tg17-private-");
            template.send(broker.queue(), message);
            assertThat(dead("INVALID_ENVELOPE").has("jobId")).isFalse();
        }
        assertThat(probe.calls.get()).isZero();
        completed(upload().id(), 1);
    }

    @Test
    void duplicateDeliveries() throws Exception {
        listener.stop();
        Upload submitted;
        try {
            submitted = upload();
            assertThat(original).isNotNull();
            template.send(broker.queue(), original);
            template.send(broker.queue(), original);
            await()
                .atMost(LIMIT)
                .until(() -> admin.getQueueInfo(broker.queue()).getMessageCount() == 3);
            assertLockedClaimSkipped(submitted.id());
            assertThat(worker.claimJobById(submitted.id(), 2).state()).isEqualTo(
                ProcessingJobWorker.ClaimState.REVOKED_OR_MISSING
            );
        } finally {
            listener.start();
        }
        completed(submitted.id(), 1);
        assertThat(probe.calls.get()).isOne();
        assertThat(worker.claimJobById(submitted.id()).state()).isEqualTo(
            ProcessingJobWorker.ClaimState.ALREADY_TERMINAL
        );
    }

    private void assertLockedClaimSkipped(UUID id) {
        tx.executeWithoutResult(status -> {
            jdbc.queryForObject("SELECT id FROM processing_job WHERE id=? FOR UPDATE", UUID.class, id);
            var result = java.util.concurrent.CompletableFuture.supplyAsync(() -> worker.claimJobById(id))
                .orTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
                .join();
            assertThat(result.state()).isEqualTo(ProcessingJobWorker.ClaimState.IN_FLIGHT_OR_LOCKED);
            assertThat(result.attempts()).isZero();
        });
    }

    @Test
    void unavailableBroker() throws Exception {
        var live = template.getConnectionFactory();
        var offline = new CachingConnectionFactory("127.0.0.1", 1);
        try {
            template.setConnectionFactory(offline);
            var submitted = upload();
            assertThat(state(submitted.id())).isEqualTo("PENDING");
            assertThat(probe.calls.get()).isZero();
            assertThat(worker.pollOnce()).isOne();
            template.setConnectionFactory(live);
            completed(submitted.id(), 1);
        } finally {
            template.setConnectionFactory(live);
            offline.destroy();
        }
    }

    private Upload reviewableUpload() throws Exception {
        probe.permanent = true;
        Upload first = upload();
        await()
            .atMost(LIMIT)
            .until(() -> "FAILED".equals(state(first.id())));
        probe.permanent = false;
        jdbc.update(
            """
            UPDATE cv_screening_result SET screening_status='NEEDS_REVIEW', reason_codes=ARRAY['SHORT_OR_JUNIOR_REVIEW'],
                stage2_eligible=false, human_review_required=true WHERE processing_job_id=?
            """,
            first.id()
        );
        return first;
    }

    @Test
    void adminApproval() throws Exception {
        Upload first = reviewableUpload();
        var decision = Map.of(
            "expectedProcessingJobId",
            first.id().toString(),
            "decision",
            "APPROVE_FOR_STAGE2",
            "reasonCode",
            "HUMAN_VERIFIED_VALID"
        );
        var response = http.postForEntity(
            "/api/v1/admin/screening/" + first.resume() + "/decision",
            new HttpEntity<>(decision, signIn("ADMIN")),
            JsonNode.class
        );
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        UUID next = UUID.fromString(response.getBody().get("processingJobId").asText());
        completed(next, 1);
        assertThat(json(original).get("processingVersion").asInt()).isEqualTo(2);
        assertThat(probe.correlation).isEqualTo(response.getHeaders().getFirst("X-Correlation-Id"));
    }
}
