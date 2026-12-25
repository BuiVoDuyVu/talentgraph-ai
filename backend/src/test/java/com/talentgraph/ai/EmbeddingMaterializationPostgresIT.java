package com.talentgraph.ai;

import static com.talentgraph.ai.discovery.EmbeddingMaterializationService.Outcome.CREATED;
import static com.talentgraph.ai.discovery.EmbeddingMaterializationService.Outcome.PERMANENT_FAILURE;
import static com.talentgraph.ai.discovery.EmbeddingMaterializationService.Outcome.REUSED;
import static com.talentgraph.ai.discovery.EmbeddingMaterializationService.Outcome.STALE_OR_INELIGIBLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.talentgraph.ai.aiusage.provider.TieredAiProviderGateway;
import com.talentgraph.ai.discovery.DiscoveryProjectionPort;
import com.talentgraph.ai.discovery.DiscoveryProjectionPort.SkillTriple;
import com.talentgraph.ai.discovery.EmbeddingMaterializationService;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingRequest;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Tag("postgres-it")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(properties = { "app.ai.provider-mode=mock", "app.ai.paid-dispatch-enabled=false" })
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
class EmbeddingMaterializationPostgresIT {

    private static final String ACTIVE_MODEL = "mock:hash-1536:v1:1536";
    private static final String TITLE = "Synthetic materialization fixture";
    private static final String LOCATION = "Da Nang";
    private static final UUID SKILL = UUID.fromString("ef441b68-dadd-48ef-947b-ca101bb02961");
    private static final int MAX_BATCH = 50;

    @Autowired
    JdbcTemplate db;

    @Autowired
    PlatformTransactionManager transactions;

    @Autowired
    DiscoveryProjectionPort projections;

    @Autowired
    EmbeddingMaterializationService service;

    @MockitoSpyBean
    TieredAiProviderGateway provider;

    private final List<UUID> profiles = new ArrayList<>();
    private final List<UUID> accounts = new ArrayList<>();
    private final List<UUID> jobs = new ArrayList<>();
    private final List<UUID> companies = new ArrayList<>();

    @AfterEach
    void cleanupFixtures() {
        for (UUID id : profiles) {
            db.update("DELETE FROM search_document WHERE profile_id = ?", id);
            db.update("DELETE FROM profile WHERE id = ?", id);
        }
        for (UUID id : jobs) {
            db.update("DELETE FROM search_document WHERE job_id = ?", id);
            db.update("DELETE FROM job WHERE id = ?", id);
        }
        for (UUID id : companies) db.update("DELETE FROM company WHERE id = ?", id);
        for (UUID id : accounts) db.update("DELETE FROM account WHERE id = ?", id);
    }

    @Test
    void createsDeterministicMockVectorsForCanonicalJobsAndProfilesAndReusesTheExactRows() {
        UUID first = job(true).documentId();
        UUID matching = job(true).documentId();
        UUID profile = profile().documentId();
        assertThat(canonical(matching)).isEqualTo(canonical(first));
        createAll(first, matching, profile);
        assertThat(stored(first).vector()).isEqualTo(stored(matching).vector());
        for (UUID id : List.of(first, matching, profile)) {
            assertCurrentVector(id);
            OffsetDateTime original = stored(id).createdAt();
            assertThat(service.materialize(id).outcome()).isEqualTo(REUSED);
            assertThat(stored(id).createdAt()).isEqualTo(original);
        }
        assertMockRequests(first, matching, profile);
        assertThat(pendingIds()).doesNotContain(first, matching, profile);
    }

    @Test
    void pendingAndMaterializationExcludeEachIneligibleOrLegacyProjection() {
        List<UUID> excluded = ineligibleDocuments();
        UUID active = job(true).documentId();
        UUID alsoActive = profile().documentId();
        markOld(active);
        markOld(alsoActive);
        excluded.forEach(this::markOld);
        List<UUID> pending = pendingIds();
        assertThat(pending).contains(active, alsoActive).doesNotContainAnyElementsOf(excluded);
        assertPendingOrder(active, alsoActive);
        for (UUID id : excluded) {
            assertThat(service.materialize(id).outcome()).isEqualTo(STALE_OR_INELIGIBLE);
            assertThat(vectorCount(id)).isZero();
        }
        assertThat(service.materialize(UUID.randomUUID()).outcome()).isEqualTo(STALE_OR_INELIGIBLE);
        verify(provider, never()).embed(any());
    }

    @Test
    void preflightRejectsBlankAndOversizedCanonicalTextWithoutCallingProvider() {
        UUID blank = job(true).documentId();
        UUID oversized = job(true).documentId();
        db.update("UPDATE search_document SET authorized_text = '   ' WHERE id = ?", blank);
        db.update(
            "UPDATE search_document SET authorized_text = ? WHERE id = ?",
            "x".repeat(32_769),
            oversized
        );
        assertThat(service.materialize(blank).outcome()).isEqualTo(PERMANENT_FAILURE);
        assertThat(service.materialize(oversized).outcome()).isEqualTo(PERMANENT_FAILURE);
        assertThat(vectorCount(blank)).isZero();
        assertThat(vectorCount(oversized)).isZero();
        verify(provider, never()).embed(any());
    }

    @Test
    void replacesWrongDimensionsEvenWithTheSameKeyAndPurgesIncompatibleRows() {
        UUID first = job(true).documentId();
        UUID other = profile().documentId();
        insertTwoDimensions(first, ACTIVE_MODEL, currentHash(first));
        assertThat(service.materialize(first).outcome()).isEqualTo(CREATED);
        assertCurrentVector(first);
        assertThat(vectorCount(first)).isEqualTo(1);
        insertTwoDimensions(first, "obsolete-model-space", currentHash(first));
        insertTwoDimensions(first, ACTIVE_MODEL, "f".repeat(64));
        insertTwoDimensions(other, ACTIVE_MODEL, currentHash(other));
        assertThat(service.purgeIncompatibleEmbeddings()).isGreaterThanOrEqualTo(3);
        assertThat(vectorCount(first)).isEqualTo(1);
        assertThat(vectorCount(other)).isZero();
        assertCurrentVector(first);
    }

    @Test
    void refusesToPublishAfterConcurrentOptOutDuringProviderIo() {
        Profile fixture = profile();
        mutateWhileEmbedded(() ->
            new TransactionTemplate(transactions).executeWithoutResult(tx -> {
                db.update(
                    "UPDATE profile SET discovery_opt_in = FALSE, revision = revision + 1 WHERE id = ?",
                    fixture.id()
                );
                projections.invalidateProfileProjection(fixture.id());
            })
        );
        assertStale(fixture.documentId());
    }

    @Test
    void refusesToPublishAfterConcurrentSkillEditDuringProviderIo() {
        Profile fixture = profile();
        String previousHash = currentHash(fixture.documentId());
        mutateWhileEmbedded(() ->
            new TransactionTemplate(transactions).executeWithoutResult(tx -> {
                db.update("UPDATE profile SET revision = revision + 1 WHERE id = ?", fixture.id());
                projections.upsertProfileProjection(
                    fixture.id(),
                    1,
                    TITLE,
                    LOCATION,
                    "ENTRY",
                    List.of(new SkillTriple("mvp-1", SKILL, "Java"))
                );
            })
        );
        assertStale(fixture.documentId());
        assertThat(currentHash(fixture.documentId())).isNotEqualTo(previousHash);
        assertThat(canonical(fixture.documentId())).contains("Java");
    }

    @Test
    void rechecksLiveCompanyUnderLocksEvenWhenTheProjectionStillExists() {
        Job fixture = job(true);
        mutateWhileEmbedded(() ->
            db.update("UPDATE company SET enabled = FALSE WHERE id = ?", fixture.companyId())
        );
        assertStale(fixture.documentId());
        assertThat(canonical(fixture.documentId())).contains(TITLE);
    }

    @Test
    void refusesToPublishAfterConcurrentJobClosureDuringProviderIo() {
        Job fixture = job(true);
        mutateWhileEmbedded(() ->
            new TransactionTemplate(transactions).executeWithoutResult(tx -> {
                closeJob(fixture.id());
                projections.invalidateJobProjection(fixture.companyId(), fixture.id());
            })
        );
        assertStale(fixture.documentId());
    }

    private List<UUID> ineligibleDocuments() {
        var excluded = new ArrayList<>(ineligibleJobDocuments());
        excluded.addAll(ineligibleProfileDocuments());
        return List.copyOf(excluded);
    }

    private List<UUID> ineligibleJobDocuments() {
        var draft = job(true);
        var closed = job(true);
        var suppressed = job(true);
        var disabled = job(false);
        var legacy = job(true);
        var stale = job(true);
        db.update("UPDATE job SET state = 'DRAFT' WHERE id = ?", draft.id());
        closeJob(closed.id());
        db.update(
            "UPDATE job SET state = 'DRAFT', cleared_content_revision = NULL WHERE id = ?",
            suppressed.id()
        );
        db.update("UPDATE search_document SET projection_version = 'v1' WHERE id = ?", legacy.documentId());
        db.update("UPDATE search_document SET source_revision = 0 WHERE id = ?", stale.documentId());
        return List.of(
            draft.documentId(),
            closed.documentId(),
            suppressed.documentId(),
            disabled.documentId(),
            legacy.documentId(),
            stale.documentId()
        );
    }

    private List<UUID> ineligibleProfileDocuments() {
        var optedOut = profile();
        var unverified = profile();
        var revoked = profile();
        var disabledAccount = profile();
        db.update("UPDATE profile SET discovery_opt_in = FALSE WHERE id = ?", optedOut.id());
        db.update(
            "UPDATE profile SET discovery_opt_in = FALSE, fixture_provenance_hash = NULL WHERE id = ?",
            unverified.id()
        );
        db.update(
            "UPDATE profile SET discovery_opt_in = FALSE, revoked_at = clock_timestamp() WHERE id = ?",
            revoked.id()
        );
        db.update("UPDATE account SET enabled = FALSE WHERE id = ?", disabledAccount.accountId());
        return List.of(
            optedOut.documentId(),
            unverified.documentId(),
            revoked.documentId(),
            disabledAccount.documentId()
        );
    }

    private void createAll(UUID... ids) {
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return call.callRealMethod();
        })
            .when(provider)
            .embed(any());
        for (UUID id : ids) assertThat(service.materialize(id).outcome()).isEqualTo(CREATED);
    }

    private void assertMockRequests(UUID... ids) {
        var requests = ArgumentCaptor.forClass(EmbeddingRequest.class);
        verify(provider, times(ids.length)).embed(requests.capture());
        var values = requests.getAllValues();
        assertThat(values).extracting(EmbeddingRequest::operationKey).doesNotHaveDuplicates();
        for (int i = 0; i < ids.length; i++) {
            var request = values.get(i);
            assertThat(request.redactedCanonicalText()).isEqualTo(canonical(ids[i]));
            assertThat(request.stage1Eligible()).isTrue();
            assertThat(request.syntheticProvenanceVerified()).isTrue();
            assertThat(request.requestedModelSpace()).isEqualTo(ACTIVE_MODEL);
            assertThat(request.expectedDimensions()).isEqualTo(1536);
            assertThat(request.operationKey())
                .matches("[0-9a-f-]{36}:1")
                .doesNotContain(ids[i].toString(), currentHash(ids[i]), ACTIVE_MODEL);
            assertThat(UUID.fromString(request.operationKey().substring(0, 36)).version()).isEqualTo(4);
        }
    }

    private void mutateWhileEmbedded(Runnable mutation) {
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            CompletableFuture.runAsync(mutation).get(5, TimeUnit.SECONDS);
            return call.callRealMethod();
        })
            .when(provider)
            .embed(any());
    }

    private void assertStale(UUID id) {
        assertThat(service.materialize(id).outcome()).isEqualTo(STALE_OR_INELIGIBLE);
        assertThat(vectorCount(id)).isZero();
        verify(provider).embed(any());
    }

    private List<UUID> pendingIds() {
        return pending(MAX_BATCH, null).stream().map(EmbeddingMaterializationPostgresIT::pendingId).toList();
    }

    private void assertPendingOrder(UUID first, UUID second) {
        var expected = List.of(first, second)
            .stream()
            .map(UUID::toString)
            .sorted()
            .map(UUID::fromString)
            .toList();
        Object firstPage = pending(1, null).getFirst();
        assertThat(pendingId(firstPage)).isEqualTo(expected.getFirst());
        assertThat(pendingId(pending(1, firstPage).getFirst())).isEqualTo(expected.getLast());
    }

    private List<?> pending(int limit, Object after) {
        return ReflectionTestUtils.invokeMethod(service, "pending", limit, after);
    }

    private static UUID pendingId(Object position) {
        return ReflectionTestUtils.invokeMethod(position, "documentId");
    }

    private void markOld(UUID docId) {
        db.update(
            "UPDATE search_document SET updated_at = TIMESTAMPTZ '2000-01-01 00:00:00Z' WHERE id = ?",
            docId
        );
    }

    private void closeJob(UUID jobId) {
        db.update("UPDATE job SET state = 'CLOSED', closed_at = clock_timestamp() WHERE id = ?", jobId);
    }

    private Job job(boolean enabled) {
        UUID companyId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        companies.add(companyId);
        jobs.add(jobId);
        db.update(
            "INSERT INTO company(id, name, description, enabled) VALUES (?, 'Synthetic Embedding Studio', '', ?)",
            companyId,
            enabled
        );
        db.update(
            """
            INSERT INTO job(id, company_id, title, description, requirements_text, location, employment_type,
                            experience_band, state, published_at, cleared_content_revision)
            VALUES (?, ?, ?, 'Built in test.', 'Java', ?, 'INTERN', 'ENTRY', 'PUBLISHED', clock_timestamp(), 1)
            """,
            jobId,
            companyId,
            TITLE,
            LOCATION
        );
        new TransactionTemplate(transactions).executeWithoutResult(tx ->
            projections.upsertJobProjection(
                companyId,
                jobId,
                1,
                TITLE,
                "Built in test.",
                "Java",
                List.of(),
                LOCATION,
                "INTERN",
                "ENTRY"
            )
        );
        return new Job(
            jobId,
            companyId,
            db.queryForObject("SELECT id FROM search_document WHERE job_id = ?", UUID.class, jobId)
        );
    }

    private Profile profile() {
        UUID accountId = UUID.randomUUID();
        UUID profileId = UUID.randomUUID();
        accounts.add(accountId);
        profiles.add(profileId);
        db.update(
            "INSERT INTO account(id, login, password_digest, role) VALUES (?, ?, 'unused', 'CANDIDATE')",
            accountId,
            "embed-it-" + accountId
        );
        db.update(
            """
            INSERT INTO profile(id, account_id, headline, location, experience_band, synthetic_fixture, fixture_provenance_hash, discovery_opt_in)
            VALUES (?, ?, ?, ?, 'ENTRY', TRUE, repeat('0', 64), TRUE)
            """,
            profileId,
            accountId,
            TITLE,
            LOCATION
        );
        new TransactionTemplate(transactions).executeWithoutResult(tx ->
            projections.upsertProfileProjection(profileId, 0, TITLE, LOCATION, "ENTRY", List.of())
        );
        return new Profile(
            profileId,
            accountId,
            db.queryForObject("SELECT id FROM search_document WHERE profile_id = ?", UUID.class, profileId)
        );
    }

    private void insertTwoDimensions(UUID documentId, String model, String hash) {
        db.update(
            "INSERT INTO embedding(document_id, model_version, content_hash, vec, dimensions) VALUES (?, ?, ?, '[1,0]'::vector, 2)",
            documentId,
            model,
            hash
        );
    }

    private void assertCurrentVector(UUID id) {
        var value = stored(id);
        assertThat(value.modelSpace()).isEqualTo(ACTIVE_MODEL);
        assertThat(value.dimensions()).isEqualTo(1536);
        assertThat(value.actualDimensions()).isEqualTo(1536);
        assertThat(value.norm()).isCloseTo(1.0d, within(0.000001d));
        assertThat(value.hash()).isEqualTo(currentHash(id));
    }

    private Stored stored(UUID id) {
        return db.queryForObject(
            """
            SELECT model_version, dimensions, vector_dims(vec), vector_norm(vec), content_hash, vec::text, created_at
            FROM embedding WHERE document_id = ?
            """,
            (rs, row) ->
                new Stored(
                    rs.getString(1),
                    rs.getInt(2),
                    rs.getInt(3),
                    rs.getDouble(4),
                    rs.getString(5),
                    rs.getString(6),
                    rs.getObject(7, OffsetDateTime.class)
                ),
            id
        );
    }

    private String canonical(UUID id) {
        return db.queryForObject(
            "SELECT authorized_text FROM search_document WHERE id = ?",
            String.class,
            id
        );
    }

    private String currentHash(UUID id) {
        return db.queryForObject("SELECT content_hash FROM search_document WHERE id = ?", String.class, id);
    }

    private int vectorCount(UUID documentId) {
        return db.queryForObject(
            "SELECT count(*) FROM embedding WHERE document_id = ?",
            Integer.class,
            documentId
        );
    }

    private record Job(UUID id, UUID companyId, UUID documentId) {}

    private record Profile(UUID id, UUID accountId, UUID documentId) {}

    private record Stored(
        String modelSpace,
        int dimensions,
        int actualDimensions,
        double norm,
        String hash,
        String vector,
        OffsetDateTime createdAt
    ) {}
}
