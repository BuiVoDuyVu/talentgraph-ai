package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.discovery.DiscoveryProjectionPort;
import com.talentgraph.ai.discovery.EmbeddingMaterializationService;
import com.talentgraph.ai.discovery.cache.ScopedDiscoveryCache;
import com.talentgraph.ai.discovery.cache.ScopedDiscoveryCache.Ticket;
import com.talentgraph.ai.identity.AdminPopulationGuard;
import com.talentgraph.ai.shared.ports.DiscoveryCacheInvalidationPort;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingResponse;
import com.talentgraph.ai.shared.ports.RevocationJournal;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Tag("redis-it")
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
@SpringBootTest(properties = { "app.cache.redis.enabled=true" })
@AutoConfigureMockMvc(
    printOnlyOnFailure = false,
    print = org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE
)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DiscoveryRedisIT {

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

    record Actor(UUID id, String token) {}

    record Job(UUID id, UUID company, UUID document) {}

    private static final String QUERY = "Java RedisDepth";
    private static final String JOBS = "/api/v1/search/jobs";
    private static final String SEMANTIC = "SEMANTIC_ONLY";
    private static final String HYBRID = "HYBRID";
    private static final UUID COMPANY = UUID.randomUUID(),
        OTHER = UUID.randomUUID();
    private static final List<Job> jobs = new ArrayList<>();
    private static Actor candidate, second, recruiter, otherRecruiter, admin, deleted, disabled;
    private static UUID profile, document;
    private static RedisClient client;
    private static StatefulRedisConnection<String, String> connection;
    private static RedisCommands<String, String> redis;

    @Autowired
    MockMvc http;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcTemplate db;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    DiscoveryProjectionPort projections;

    @Autowired
    EmbeddingMaterializationService materializer;

    @Autowired
    RevocationJournal journal;

    @Autowired
    DiscoveryCacheInvalidationPort invalidation;

    @MockitoSpyBean
    EmbeddingProviderPort provider;

    @MockitoSpyBean
    ScopedDiscoveryCache cache;

    @BeforeAll
    static void setup(
        @Autowired AdminPopulationGuard accounts,
        @Autowired MockMvc http,
        @Autowired ObjectMapper mapper
    ) throws Exception {
        candidate = login(accounts, http, mapper, "CANDIDATE");
        second = login(accounts, http, mapper, "CANDIDATE");
        deleted = login(accounts, http, mapper, "CANDIDATE");
        disabled = login(accounts, http, mapper, "CANDIDATE");
        recruiter = login(accounts, http, mapper, "RECRUITER");
        otherRecruiter = login(accounts, http, mapper, "RECRUITER");
        admin = login(accounts, http, mapper, "ADMIN");
        client = RedisClient.create(
            RedisURI.Builder.redis("redis")
                .withPassword(System.getenv("REDIS_PASSWORD").toCharArray())
                .build()
        );
        client.setOptions(ClientOptions.builder().autoReconnect(false).build());
        connection = client.connect();
        redis = connection.sync();
    }

    @AfterAll
    static void close() {
        if (connection != null) connection.close();
        if (client != null) client.shutdown();
    }

    private static Actor login(AdminPopulationGuard accounts, MockMvc http, ObjectMapper mapper, String role)
        throws Exception {
        String login = "redis-" + UUID.randomUUID().toString().substring(0, 12);
        String pass = UUID.randomUUID().toString();
        UUID id = accounts.provision(login, pass, role);
        var request = post("/api/v1/auth/sessions")
            .header("Origin", "http://localhost:5173")
            .contentType(MediaType.APPLICATION_JSON)
            .content(mapper.writeValueAsBytes(Map.of("login", login, "password", pass)));
        var response = http.perform(request).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        return new Actor(id, mapper.readTree(response.getContentAsByteArray()).get("accessToken").asText());
    }

    private JsonNode send(Actor actor, MockHttpServletRequestBuilder request, int status) throws Exception {
        var result = http
            .perform(
                request
                    .header("Authorization", "Bearer " + actor.token())
                    .header("Origin", "http://localhost:5173")
            )
            .andReturn()
            .getResponse();
        assertThat(result.getStatus()).isEqualTo(status);
        assertThat(result.getHeaders("Cache-Control")).containsExactly("no-store");
        return json.readTree(result.getContentAsByteArray());
    }

    private static String profiles(UUID company) {
        return "/api/v1/companies/" + company + "/search/profiles";
    }

    private JsonNode search(Actor actor, String path, String mode) throws Exception {
        var page = send(actor, get(path).param("mode", mode).param("query", QUERY).param("limit", "20"), 200);
        assertThat(page.path("retrievalMode").asText()).isEqualTo(mode);
        assertThat(page.path("degraded").asBoolean()).isFalse();
        return page;
    }

    private void company(UUID id, Actor actor) {
        db.update("INSERT INTO company(id,name,description) VALUES (?,'Synthetic Studio','')", id);
        db.update("INSERT INTO membership(company_id,account_id) VALUES (?,?)", id, actor.id());
    }

    private Job cloneJob(UUID company) {
        UUID job = UUID.randomUUID();
        db.update(
            """
            INSERT INTO job(id, company_id, title, description, requirements_text, location, employment_type,
                            experience_band, state, published_at, cleared_content_revision)
            VALUES (?, ?, 'Java', 'Synthetic', 'Java', 'Hue', 'INTERN', 'ENTRY', 'PUBLISHED', clock_timestamp(), 1)
            """,
            job,
            company
        );
        tx.executeWithoutResult(status ->
            projections.upsertJobProjection(
                company,
                job,
                1,
                "Java",
                "Synthetic",
                "Java",
                List.of(),
                "Hue",
                "INTERN",
                "ENTRY"
            )
        );
        return new Job(
            job,
            company,
            db.queryForObject("SELECT id FROM search_document WHERE job_id=?", UUID.class, job)
        );
    }

    private UUID newProfile(Actor actor) {
        UUID id = UUID.randomUUID();
        db.update(
            """
            INSERT INTO profile(id,account_id,headline,location,experience_band,synthetic_fixture,fixture_provenance_hash,discovery_opt_in)
            VALUES (?,?,'Java','Hue','ENTRY',true,repeat('0',64),true)
            """,
            id,
            actor.id()
        );
        tx.executeWithoutResult(status ->
            projections.upsertProfileProjection(id, 0, "Java", "Hue", "ENTRY", List.of())
        );
        return id;
    }

    private UUID embeddedProfile(Actor actor) {
        UUID id = newProfile(actor);
        materialize(db.queryForObject("SELECT id FROM search_document WHERE profile_id=?", UUID.class, id));
        return id;
    }

    private void materialize(UUID id) {
        assertThat(materializer.materialize(id).outcome()).isEqualTo(
            EmbeddingMaterializationService.Outcome.CREATED
        );
    }

    static class Counts {

        int calls, tokens, hits, misses;
        final List<JsonNode> pages = new ArrayList<>();

        Object count(Object value) {
            if (((Optional<?>) value).isPresent()) hits++;
            else misses++;
            return value;
        }

        String totals() {
            return calls + "/" + hits + "/" + misses + "/" + tokens;
        }
    }

    private Counts counters() {
        Counts counts = new Counts();
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            EmbeddingResponse response = (EmbeddingResponse) call.callRealMethod();
            assertThat(response.success()).isTrue();
            counts.calls++;
            counts.tokens += response.inputTokens();
            return response;
        })
            .when(provider)
            .embed(any());
        doAnswer(call -> counts.count(call.callRealMethod()))
            .when(cache)
            .vector(any(Ticket.class));
        doAnswer(call -> counts.count(call.callRealMethod()))
            .when(cache)
            .page(any(Ticket.class));
        return counts;
    }

    private Counts searches(int passes) throws Exception {
        Counts counts = counters();
        for (int i = 0; i < passes; i++) {
            for (String mode : List.of(SEMANTIC, HYBRID)) {
                counts.pages.add(search(candidate, JOBS, mode));
                counts.pages.add(search(recruiter, profiles(COMPANY), mode));
            }
        }
        assertThat(counts.pages).allSatisfy(page -> assertThat(page.get("items").size()).isPositive());
        return counts;
    }

    record Run(Counts jobs, Counts profile, Counts cold, Counts warm) {
        int calls() {
            return jobs.calls + profile.calls + cold.calls + warm.calls;
        }

        String totals() {
            return String.join(" ", jobs.totals(), profile.totals(), cold.totals(), warm.totals());
        }
    }

    private Run workload(boolean enabled) throws Exception {
        doReturn(enabled).when(cache).enabled();
        for (Job job : jobs) db.update("DELETE FROM embedding WHERE document_id=?", job.document());
        Counts clones = counters();
        for (Job job : jobs) materialize(job.document());
        Counts unchanged = counters();
        for (int i = 0; i < 10; i++) {
            // Remove only this fixture's PG reuse shortcut in both arms.
            db.update("DELETE FROM embedding WHERE document_id=?", document);
            materialize(document);
        }
        Counts cold = searches(1);
        return new Run(clones, unchanged, cold, searches(9));
    }

    @Test
    @Order(1)
    void identicalWorkloadAndZeroBilling() throws Exception {
        company(COMPANY, recruiter);
        company(OTHER, otherRecruiter);
        profile = newProfile(candidate);
        document = db.queryForObject(
            "SELECT id FROM search_document WHERE profile_id=?",
            UUID.class,
            profile
        );
        for (int i = 0; i < 10; i++) jobs.add(cloneJob(COMPANY));
        Run baseline = workload(false);
        Run cached = workload(true);
        assertThat(baseline.calls()).isEqualTo(60);
        assertThat(cached.jobs.calls).isOne();
        assertThat(cached.profile.calls).isOne();
        assertThat(cached.cold.calls).isEqualTo(2);
        assertThat(cached.warm.calls).isZero();
        assertThat(cached.cold.pages).isEqualTo(baseline.cold.pages);
        assertThat(cached.warm.pages).isEqualTo(baseline.warm.pages);
        double reduction = ((baseline.calls() - cached.calls()) * 100.0) / baseline.calls();
        assertThat(reduction).isGreaterThanOrEqualTo(60.0);
        assertThat(
            db.queryForObject("SELECT COALESCE(sum(actual_settled),0) FROM cost_entry", BigDecimal.class)
        ).isEqualByComparingTo("0.000000");
        System.out.printf(
            Locale.ROOT,
            "TG046 measured baseline=%s cached=%s calls=%d/%d reduction=%.4f settled=0.000000%n",
            baseline.totals(),
            cached.totals(),
            baseline.calls(),
            cached.calls(),
            reduction
        );
    }

    @Test
    @Order(2)
    void inspectIsolationAndExpiredEpochs() throws Exception {
        UUID secondProfile = embeddedProfile(second);
        Counts counts = counters();
        search(second, JOBS, HYBRID);
        search(otherRecruiter, profiles(OTHER), HYBRID);
        assertThat(counts.calls).isEqualTo(2);
        search(second, JOBS, HYBRID);
        assertThat(counts.hits).isPositive();
        materialize(cloneJob(OTHER).document());
        assertThat(counts.calls).isEqualTo(3);
        assertOpaque(secondProfile);
        String owner = "COMPANY:" + COMPANY;
        var first = cache.vector(true, owner, 0, "model-a", 2, "synthetic");
        cache.putVector(first, "[1,0]");
        assertThat(cache.vector(first)).contains("[1,0]");
        assertThat(cache.vector(cache.vector(true, owner, 0, "model-b", 2, "synthetic"))).isEmpty();
        assertThat(cache.vector(cache.vector(true, owner, 0, "model-a", 3, "synthetic"))).isEmpty();
        var original = cache.vector(false, "CANDIDATE:" + second.id(), 0, "mock", 2, QUERY);
        for (String key : redis.keys("tg:v1:epoch:*")) redis.del(key);
        assertThat(cache.vector(false, "CANDIDATE:" + second.id(), 0, "mock", 2, QUERY)).isNotEqualTo(
            original
        );
    }

    private void assertOpaque(UUID secondProfile) {
        var keys = redis.keys("*");
        for (String family : List.of("qemb", "demb", "srch", "epoch"))
            assertThat(keys).anyMatch(k -> k.startsWith("tg:v1:" + family + ":"));
        for (String key : keys) {
            assertThat(redis.ttl(key)).isBetween(1L, 900L);
            assertThat(key + " " + redis.get(key)).doesNotContain(
                QUERY,
                "RedisDepth",
                "objectKey",
                "Java",
                "Hue",
                "Synthetic Studio",
                profile.toString(),
                secondProfile.toString(),
                candidate.id().toString(),
                second.id().toString(),
                recruiter.id().toString(),
                otherRecruiter.id().toString(),
                COMPANY.toString(),
                OTHER.toString()
            );
        }
    }

    @Test
    @Order(3)
    void corruptionAndRollbackAreSafe() throws Exception {
        search(candidate, JOBS, HYBRID);
        for (String key : redis.keys("tg:v1:srch:*")) redis.setex(key, 60, "corrupt");
        for (String key : redis.keys("tg:v1:qemb:*")) redis.setex(key, 60, "x".repeat(33000));
        Counts counts = counters();
        search(candidate, JOBS, HYBRID);
        assertThat(counts.calls).isOne();
        tx.executeWithoutResult(status -> {
            invalidation.account(candidate.id());
            status.setRollbackOnly();
        });
        search(candidate, JOBS, HYBRID);
        assertThat(counts.hits).isOne();
        assertThat(counts.calls).isOne();
    }

    @Test
    @Order(4)
    void publicationAndClosureRecheckEveryOwner() throws Exception {
        Job job = jobs.getFirst();
        assertThat(search(candidate, JOBS, HYBRID).toString()).contains(job.id().toString());
        // Simulate a missed notification to exercise SQL revalidation of an already cached page.
        db.update(
            "UPDATE job SET state='DRAFT',content_revision=2,cleared_content_revision=NULL WHERE id=?",
            job.id()
        );
        assertThat(search(candidate, JOBS, HYBRID).toString()).doesNotContain(job.id().toString());
        Job closed = jobs.get(1);
        tx.executeWithoutResult(status -> {
            db.update("UPDATE job SET state='CLOSED',closed_at=clock_timestamp() WHERE id=?", closed.id());
            projections.invalidateJobProjection(closed.company(), closed.id());
        });
        assertThat(search(candidate, JOBS, HYBRID).toString()).doesNotContain(closed.id().toString());
        assertThat(materializer.materialize(closed.document()).outcome()).isEqualTo(
            EmbeddingMaterializationService.Outcome.STALE_OR_INELIGIBLE
        );
    }

    private void patchJson(Actor actor, String path, Map<String, Object> body) throws Exception {
        send(
            actor,
            patch(path).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body)),
            200
        );
    }

    private String candidates() throws Exception {
        return search(recruiter, profiles(COMPANY), HYBRID).get("items").toString();
    }

    @Test
    @Order(5)
    void optOutAndAccountDisable() throws Exception {
        UUID opt = db.queryForObject("SELECT id FROM profile WHERE account_id=?", UUID.class, second.id());
        UUID id = embeddedProfile(disabled);
        assertThat(candidates()).contains(opt.toString(), id.toString());
        patchJson(second, "/api/v1/profile", Map.of("expectedRevision", 0, "discoveryOptIn", false));
        assertThat(candidates()).doesNotContain(opt.toString());
        search(disabled, JOBS, HYBRID);
        String scope = "PROFILE:" + id + ":" + disabled.id();
        var before = cache.vector(true, scope, 0, "mock", 2, "synthetic");
        assertThat(before).isNotNull();
        patchJson(
            admin,
            "/api/v1/admin/accounts/" + disabled.id(),
            Map.of("expectedSessionEpoch", 0, "enabled", false, "reasonCode", "POLICY_VIOLATION")
        );
        send(disabled, get(JOBS), 401);
        assertThat(cache.vector(true, scope, 0, "mock", 2, "synthetic")).isNotNull().isNotEqualTo(before);
        assertThat(candidates()).doesNotContain(id.toString());
    }

    @Test
    @Order(6)
    void resumeAndProfileDeletionChangeSequenceAndKeys() throws Exception {
        UUID id = embeddedProfile(deleted);
        UUID resume = UUID.randomUUID();
        db.update(
            """
            INSERT INTO resume(id,profile_id,request_key,object_key,content_digest,media_type,byte_size)
            VALUES (?,?,?,?,repeat('a',64),'application/pdf',88)
            """,
            resume,
            id,
            UUID.randomUUID(),
            "synthetic/" + resume + ".pdf"
        );
        search(deleted, JOBS, HYBRID);
        assertThat(candidates()).contains(id.toString());
        send(deleted, delete("/api/v1/resumes/" + resume), 202);
        Counts counts = counters();
        search(deleted, JOBS, HYBRID);
        assertThat(counts.calls).isOne();
        assertThat(candidates()).contains(id.toString());
        send(deleted, delete("/api/v1/profile").header("X-Profile-Id", id.toString()), 202);
        assertThat(candidates()).doesNotContain(id.toString());
        assertThat(
            db.queryForObject("SELECT last_sequence FROM revocation_cursor WHERE id=1", Long.class)
        ).isEqualTo(2L);
    }

    @Test
    @Order(7)
    void membershipJournalReplayAndCompanyDisable() throws Exception {
        search(otherRecruiter, profiles(OTHER), HYBRID);
        String scope = "CANDIDATE:" + candidate.id();
        var original = cache.search(scope, true, 2, QUERY);
        assertThat(original).isNotNull();
        assertThat(journal.verifyAndReconcile()).isTrue();
        assertThat(cache.search(scope, true, 2, QUERY)).isNotNull().isNotEqualTo(original);
        UUID pending = cloneJob(COMPANY).document();
        tx.executeWithoutResult(status -> {
            journal.appendAndAdvanceCursor(
                RevocationJournal.ActionType.REVOKE_MEMBERSHIP,
                RevocationJournal.TargetScope.MEMBERSHIP,
                UUID.randomUUID(),
                OTHER + ":" + otherRecruiter.id(),
                java.time.Instant.now(),
                otherRecruiter.id()
            );
            checkConcurrentSnapshot(pending);
            status.setRollbackOnly();
        });
        send(candidate, get(JOBS).param("query", QUERY), 503);
        assertThat(journal.verifyAndReconcile()).isTrue();
        send(otherRecruiter, get(profiles(OTHER)), 404);
        assertThat(search(candidate, JOBS, HYBRID).toString()).contains(OTHER.toString());
        patchJson(
            admin,
            "/api/v1/admin/companies/" + OTHER,
            Map.of("enabled", false, "expectedRevision", 0, "reasonCode", "POLICY_VIOLATION")
        );
        assertThat(search(candidate, JOBS, HYBRID).toString()).doesNotContain(OTHER.toString());
    }

    private void checkConcurrentSnapshot(UUID pending) {
        clearInvocations(cache);
        // The append is durable, but an independent reader still sees the old committed cursor.
        try (var executor = Executors.newSingleThreadExecutor()) {
            var result = executor.submit(() -> {
                var response = search(candidate, JOBS, HYBRID);
                materialize(pending);
                return response;
            });
            assertThat(result.get(20, TimeUnit.SECONDS).path("items").size()).isPositive();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
        verify(cache, never()).search(anyString(), anyBoolean(), anyLong(), anyString());
        verify(cache, never()).vector(
            anyBoolean(),
            anyString(),
            anyLong(),
            anyString(),
            anyInt(),
            anyString()
        );
        verify(cache, never()).page(any());
        verify(cache, never()).vector(any());
        verify(cache, never()).putPage(any(), any());
        verify(cache, never()).putVector(any(), any());
    }

    @Test
    @Order(8)
    void redisOutageKeepsSearchAndReadinessLive() throws Exception {
        redis.shutdown(false);
        Counts counts = counters();
        assertThat(search(candidate, JOBS, HYBRID).get("items").size()).isPositive();
        assertThat(counts.calls).isOne();
        assertThat(http.perform(get("/api/v1/ready")).andReturn().getResponse().getStatus()).isEqualTo(200);
    }
}
