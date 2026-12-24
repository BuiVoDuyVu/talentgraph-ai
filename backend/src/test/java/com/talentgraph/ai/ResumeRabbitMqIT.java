package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import com.talentgraph.ai.resumes.ProcessingJobWorker;
import com.talentgraph.ai.resumes.Stage2ExtractionHook;
import com.talentgraph.ai.resumes.messaging.OutboxRelayProbe;
import com.talentgraph.ai.resumes.messaging.OutboxRelayService;
import com.talentgraph.ai.resumes.messaging.OutboxWriter;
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
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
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
    private static HttpHeaders candidateSession;
    private static HttpHeaders adminSession;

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
    OutboxWriter writer;

    @MockitoSpyBean
    OutboxRelayService relay;

    private final List<String> publishedIds = new CopyOnWriteArrayList<>();

    private final List<Integer> deferrals = new CopyOnWriteArrayList<>();
    private final List<Long> delays = new CopyOnWriteArrayList<>();
    private final List<Long> elapsed = new CopyOnWriteArrayList<>();
    private long lastPublish;
    private volatile Message original;

    @BeforeAll
    static void openSessions(@Autowired TestRestTemplate http, @Autowired AdminPopulationGuard accounts) {
        candidateSession = signIn(http, accounts, "CANDIDATE");
        adminSession = signIn(http, accounts, "ADMIN");
        var profile = Map.of("headline", "Synthetic messaging profile", "syntheticFixture", true);
        var created = http.postForEntity(
            "/api/v1/profile",
            new HttpEntity<>(profile, candidateSession),
            JsonNode.class
        );
        assertThat(created.getStatusCode().value()).isEqualTo(201);
    }

    @AfterAll
    static void verifySessionReuse(@Autowired JdbcTemplate jdbc) {
        candidateSession = null;
        adminSession = null;
        assertThat(jdbc.queryForObject("SELECT count(*) FROM session", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM profile", Integer.class)).isOne();
    }

    @BeforeEach
    void prepare() {
        assertThat(jdbc.queryForObject("SELECT current_database()", String.class)).isEqualTo(
            "talentgraph_test"
        );
        // Reusing the same candidate and DOCX must not trigger cross-scenario duplicate detection.
        tx.executeWithoutResult(status -> {
            jdbc.update("DELETE FROM cv_screening_result");
            jdbc.update("DELETE FROM extraction");
            jdbc.update("DELETE FROM outbox_event");
            jdbc.update("DELETE FROM processing_job");
            jdbc.update("DELETE FROM resume");
        });
        probe.calls.set(0);
        probe.failures = 0;
        probe.permanent = false;
        probe.correlation = null;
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
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            publishedIds.add(json(message).get("messageId").asText());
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

    private static HttpHeaders signIn(TestRestTemplate http, AdminPopulationGuard accounts, String role) {
        String login = "tg44-" + UUID.randomUUID().toString().substring(0, 12);
        String pass = UUID.randomUUID().toString();
        accounts.provision(login, pass, role);
        var headers = new HttpHeaders();
        headers.setOrigin("http://localhost:5173");
        var request = new HttpEntity<>(Map.of("login", login, "password", pass), headers);
        var response = http.postForEntity("/api/v1/auth/sessions", request, JsonNode.class);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        headers.setBearerAuth(response.getBody().get("accessToken").asText());
        return HttpHeaders.readOnlyHttpHeaders(headers);
    }

    record Upload(UUID id, String resume, String correlation) {}

    private Upload upload() throws Exception {
        var headers = new HttpHeaders();
        headers.putAll(candidateSession);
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
        var result = upload();
        completed(result.id(), 1);
        assertPublished(result);
        UUID rolledBack = UUID.randomUUID();
        original = null;
        clearInvocations(relay);
        tx.executeWithoutResult(status -> {
            jdbc.update(
                """
                INSERT INTO processing_job(id,resume_id,processing_version,state)
                VALUES (?,?,2,'PENDING')
                """,
                rolledBack,
                UUID.fromString(result.resume())
            );
            writer.enqueue(new ResumeProcessingJobCreatedEvent(rolledBack, 2, result.correlation()));
            assertThat(outboxState(rolledBack)).isEqualTo("PENDING");
            status.setRollbackOnly();
        });
        assertThat(outboxState(rolledBack)).isNull();
        verify(relay, never()).relayEventById(any());
        assertThat(original).isNull();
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
            assertThat(relay.relayOnce()).isZero();
            assertThat(outboxState(submitted.id())).isEqualTo("CANCELLED");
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
            new HttpEntity<>(decision, adminSession),
            JsonNode.class
        );
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        UUID next = UUID.fromString(response.getBody().get("processingJobId").asText());
        completed(next, 1);
        assertPublished(new Upload(next, first.resume(), response.getHeaders().getFirst("X-Correlation-Id")));
        assertThat(json(original).get("processingVersion").asInt()).isEqualTo(2);
        assertThat(probe.correlation).isEqualTo(response.getHeaders().getFirst("X-Correlation-Id"));
    }

    private String outboxState(UUID job) {
        return jdbc.queryForObject(
            "SELECT max(state) FROM outbox_event WHERE processing_job_id=?",
            String.class,
            job
        );
    }

    private String eventId(UUID job) {
        return jdbc.queryForObject(
            "SELECT id::text FROM outbox_event WHERE processing_job_id=?",
            String.class,
            job
        );
    }

    private void assertPublished(Upload submitted) {
        assertThat(
            jdbc.queryForObject(
                """
                SELECT count(*) FROM outbox_event WHERE processing_job_id=? AND state='PUBLISHED'
                AND published_at IS NOT NULL AND lease_until IS NULL AND last_error_code IS NULL AND correlation_id=?
                """,
                Integer.class,
                submitted.id(),
                UUID.fromString(submitted.correlation())
            )
        ).isOne();
        assertThat(json(original).get("messageId").asText()).isEqualTo(eventId(submitted.id()));
        assertThat(json(original).get("jobId").asText()).isEqualTo(submitted.id().toString());
    }

    private Upload pausedUpload() throws Exception {
        doNothing().when(relay).relayEventById(any());
        Upload pending = upload();
        assertThat(outboxState(pending.id())).isEqualTo("PENDING");
        assertThat(publishedIds).isEmpty();
        return pending;
    }

    private void awaitDue(UUID id) {
        await()
            .atMost(LIMIT)
            .until(() ->
                jdbc.queryForObject(
                    """
                    SELECT state='PENDING' AND next_attempt_at <= clock_timestamp()
                    FROM outbox_event WHERE processing_job_id=?
                    """,
                    Boolean.class,
                    id
                )
            );
    }

    private void assertPendingOutage(Upload pending) {
        assertThat(state(pending.id())).isEqualTo("PENDING");
        assertThat(
            jdbc.queryForObject(
                """
                SELECT state='PENDING' AND attempts=1 AND last_error_code='BROKER_UNAVAILABLE'
                    AND lease_until IS NULL AND next_attempt_at > updated_at
                FROM outbox_event WHERE processing_job_id=?
                """,
                Boolean.class,
                pending.id()
            )
        ).isTrue();
        assertThat(probe.calls.get()).isZero();
    }

    @Test
    void recoverCommittedUploadAfterBrokerOutage() throws Exception {
        var live = template.getConnectionFactory();
        var offline = new CachingConnectionFactory("127.0.0.1", 1);
        Upload firstPending;
        Upload secondPending;
        try {
            doNothing().when(relay).relayEventById(any());
            firstPending = upload();
            secondPending = upload();
            assertThat(outboxState(firstPending.id())).isEqualTo("PENDING");
            assertThat(outboxState(secondPending.id())).isEqualTo("PENDING");
            jdbc.update(
                "UPDATE outbox_event SET next_attempt_at = clock_timestamp() - interval '1 second' WHERE processing_job_id = ?",
                firstPending.id()
            );

            template.setConnectionFactory(offline);
            // Early-break: BROKER_UNAVAILABLE applies backoff to the first due event and stops the batch immediately.
            assertThat(relay.relayOnce()).isOne();
            assertPendingOutage(firstPending);
            assertThat(
                jdbc.queryForObject(
                    """
                    SELECT state='PENDING' AND attempts=0 AND last_error_code IS NULL AND lease_until IS NULL
                    FROM outbox_event WHERE processing_job_id=?
                    """,
                    Boolean.class,
                    secondPending.id()
                )
            ).isTrue();
        } finally {
            doCallRealMethod().when(relay).relayEventById(any());
            template.setConnectionFactory(live);
            offline.destroy();
        }
        awaitDue(firstPending.id());
        assertThat(relay.relayOnce()).isEqualTo(2);
        for (Upload submitted : List.of(firstPending, secondPending)) {
            assertThat(
                jdbc.queryForObject(
                    """
                    SELECT count(*) FROM outbox_event WHERE processing_job_id=? AND state='PUBLISHED'
                    AND published_at IS NOT NULL AND lease_until IS NULL AND last_error_code IS NULL AND correlation_id=?
                    """,
                    Integer.class,
                    submitted.id(),
                    UUID.fromString(submitted.correlation())
                )
            ).isOne();
            await()
                .atMost(LIMIT)
                .until(() -> "COMPLETED".equals(state(submitted.id())));
            assertThat(
                jdbc.queryForObject(
                    "SELECT attempts FROM processing_job WHERE id = ?",
                    Integer.class,
                    submitted.id()
                )
            ).isOne();
        }
        assertThat(
            jdbc.queryForObject("SELECT coalesce(sum(actual_settled),0) FROM cost_entry", BigDecimal.class)
        ).isZero();
        assertThat(template.receive(broker.dlq(), 200)).isNull();
        assertThat(publishedIds).containsExactlyInAnyOrder(
            eventId(firstPending.id()),
            eventId(secondPending.id())
        );
        int callsAfterRecovery = probe.calls.get();
        assertThat(callsAfterRecovery).isBetween(1, 2);

        // Consumer idempotency after broker recovery: redelivering a confirmed message creates zero extra extractions.
        assertThat(original).isNotNull();
        int extractionsBefore = jdbc.queryForObject(
            "SELECT count(*) FROM extraction WHERE processing_job_id IN (?, ?)",
            Integer.class,
            firstPending.id(),
            secondPending.id()
        );
        assertThat(extractionsBefore).isBetween(1, 2);
        template.send(broker.queue(), original);
        await()
            .atMost(LIMIT)
            .until(() -> admin.getQueueInfo(broker.queue()).getMessageCount() == 0);
        assertThat(probe.calls.get()).isEqualTo(callsAfterRecovery);
        assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM extraction WHERE processing_job_id IN (?, ?)",
                Integer.class,
                firstPending.id(),
                secondPending.id()
            )
        ).isEqualTo(extractionsBefore);
    }

    private void expireAndReclaim(UUID job) {
        assertThat(
            jdbc.update(
                """
                UPDATE outbox_event SET lease_until=clock_timestamp() - interval '1 second'
                WHERE processing_job_id=? AND state='PUBLISHING' AND generation=1 AND attempts=1
                """,
                job
            )
        ).isOne();
        relay.relayOnce();
        assertThat(
            jdbc.queryForObject(
                """
                SELECT state='PENDING' AND generation=2 AND lease_until IS NULL
                    AND last_error_code='BROKER_UNCONFIRMED'
                    AND next_attempt_at - updated_at BETWEEN interval '990 milliseconds' AND interval '1010 milliseconds'
                FROM outbox_event WHERE processing_job_id=?
                """,
                Boolean.class,
                job
            )
        ).isTrue();
    }

    @Test
    void crashAfterConfirmReplaysSameMessageOnlyOnceLogically() throws Exception {
        listener.stop();
        Upload pending;
        try {
            OutboxRelayProbe.interruptAfterConfirm(relay);
            pending = upload();
            String messageId = eventId(pending.id());
            assertThat(publishedIds).containsExactly(messageId);
            expireAndReclaim(pending.id());
            awaitDue(pending.id());
            assertThat(relay.relayOnce()).isOne();
            assertPublished(pending);
            assertThat(publishedIds).containsExactly(messageId, messageId);
            await()
                .atMost(LIMIT)
                .until(() -> admin.getQueueInfo(broker.queue()).getMessageCount() == 2);
        } finally {
            listener.start();
        }
        completed(pending.id(), 1);
        assertThat(probe.calls.get()).isOne();
    }

    @Test
    void concurrentRelaysClaimOnlyOnce() throws Exception {
        Upload pending = pausedUpload();
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Integer> sweep = () -> {
                gate.await(10, TimeUnit.SECONDS);
                return relay.relayOnce();
            };
            var first = pool.submit(sweep);
            var second = pool.submit(sweep);
            assertThat(first.get(30, TimeUnit.SECONDS) + second.get(30, TimeUnit.SECONDS)).isOne();
        }
        assertThat(publishedIds).containsExactly(eventId(pending.id()));
        assertPublished(pending);
        completed(pending.id(), 1);
        assertThat(probe.calls.get()).isOne();
    }

    private void assertActiveJobIsPreserved(Upload pending) {
        jdbc.update(
            """
            UPDATE processing_job SET state='PROCESSING',generation=1,
                lease_until=clock_timestamp() + interval '2 minutes' WHERE id=?
            """,
            pending.id()
        );
        assertThat(relay.relayOnce()).isZero();
        assertThat(outboxState(pending.id())).isEqualTo("PENDING");
        jdbc.update("UPDATE processing_job SET state='PENDING',lease_until=NULL WHERE id=?", pending.id());
    }

    @Test
    void revokedBeforeRelayPreventsDispatch() throws Exception {
        Upload pending = pausedUpload();
        assertActiveJobIsPreserved(pending);
        jdbc.update(
            "UPDATE resume SET revoked_at=clock_timestamp() WHERE id=?",
            UUID.fromString(pending.resume())
        );
        assertThat(relay.relayOnce()).isZero();
        assertThat(
            jdbc.queryForObject(
                """
                SELECT state='CANCELLED' AND attempts=0 AND last_error_code='JOB_NOT_PENDING'
                FROM outbox_event WHERE processing_job_id=?
                """,
                Boolean.class,
                pending.id()
            )
        ).isTrue();
        assertThat(publishedIds).isEmpty();
        assertThat(probe.calls.get()).isZero();
    }

    @Test
    void staleGenerationCannotMarkAReclaimedEventPublished() throws Exception {
        Upload pending = pausedUpload();
        listener.stop();
        try {
            doCallRealMethod().when(relay).relayEventById(any());
            var sql = "SELECT * FROM outbox_event WHERE processing_job_id=?";
            var reclaimed = new AtomicReference<Map<String, Object>>();
            OutboxRelayProbe.delayFirstAck(relay, () -> {
                expireAndReclaim(pending.id());
                reclaimed.set(jdbc.queryForMap(sql, pending.id()));
            });
            relay.relayEventById(UUID.fromString(eventId(pending.id())));
            assertThat(reclaimed.get()).isNotNull();
            assertThat(jdbc.queryForMap(sql, pending.id())).isEqualTo(reclaimed.get());
            awaitDue(pending.id());
            assertThat(relay.relayOnce()).isOne();
            assertPublished(pending);
        } finally {
            listener.start();
        }
        completed(pending.id(), 1);
        assertThat(probe.calls.get()).isOne();
    }
}
