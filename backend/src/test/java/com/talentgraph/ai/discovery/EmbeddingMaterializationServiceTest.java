package com.talentgraph.ai.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.talentgraph.ai.discovery.EmbeddingMaterializationRepository.Owner;
import com.talentgraph.ai.discovery.EmbeddingMaterializationRepository.Publication;
import com.talentgraph.ai.discovery.EmbeddingMaterializationRepository.Snapshot;
import com.talentgraph.ai.discovery.EmbeddingMaterializationService.Outcome;
import com.talentgraph.ai.discovery.EmbeddingMaterializationService.Result;
import com.talentgraph.ai.discovery.cache.ScopedDiscoveryCache;
import com.talentgraph.ai.shared.ports.AiModelRouterPort;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingRequest;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingResponse;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
class EmbeddingMaterializationServiceTest {

    private static final String SPACE = "mock:hash-2:v1:2";
    private static final int DIMENSIONS = 2;
    private static final String PROJECTION = "[\"Backend engineer\",null,null,[]]";
    private static final UUID DOCUMENT = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final UUID PROFILE = UUID.fromString("10000000-0000-4000-8000-000000000002");
    private static final UUID ACCOUNT = UUID.fromString("10000000-0000-4000-8000-000000000003");
    private static final String CONTENT_HASH = "a".repeat(64);

    @Mock
    private EmbeddingMaterializationRepository repository;

    @Mock
    private AiModelRouterPort router;

    @Mock
    private EmbeddingProviderPort provider;

    @Mock
    private ObjectProvider<PlatformTransactionManager> transactions;

    @Mock
    private PlatformTransactionManager manager;

    @Mock
    private ScopedDiscoveryCache cache;

    @Mock
    private DiscoveryCacheSnapshot fence;

    private EmbeddingMaterializationService service;

    @BeforeEach
    void createService() {
        service = new EmbeddingMaterializationService(
            cache,
            fence,
            repository,
            router,
            provider,
            transactions
        );
    }

    @Test
    void refusesAmbientTransactionBeforeReadingDispatchingOrPurging() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatIllegalStateException().isThrownBy(() -> service.materialize(DOCUMENT));
            assertThatIllegalStateException().isThrownBy(() -> service.pending(1, null));
            assertThatIllegalStateException().isThrownBy(service::purgeIncompatibleEmbeddings);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
        verifyNoInteractions(repository, router, provider, transactions);
    }

    @Test
    void closesTheReadSnapshotBeforeDispatchAndStartsAFreshWrite() {
        var read = new SimpleTransactionStatus();
        var write = new SimpleTransactionStatus();
        Snapshot candidate = snapshot(PROJECTION, false);
        configureModelAndRead(Optional.of(candidate));
        when(manager.getTransaction(any())).thenReturn(read, write);
        when(provider.embed(any())).thenReturn(vector(SPACE, false));
        when(repository.publish(eq(candidate), eq(SPACE), eq(DIMENSIONS), eq("[1.0,0.0]"), any())).thenAnswer(
            invocation -> {
                assertThat(invocation.<BooleanSupplier>getArgument(4).getAsBoolean()).isTrue();
                return Publication.CREATED;
            }
        );
        assertThat(service.materialize(DOCUMENT)).isEqualTo(new Result(Outcome.CREATED, false));
        var definitions = ArgumentCaptor.forClass(TransactionDefinition.class);
        var order = inOrder(manager, repository, provider);
        order.verify(manager).getTransaction(definitions.capture());
        order.verify(repository).load(DOCUMENT, SPACE, DIMENSIONS);
        order.verify(manager).commit(read);
        order.verify(provider).embed(any());
        order.verify(manager).getTransaction(definitions.capture());
        order.verify(repository).publish(eq(candidate), eq(SPACE), eq(DIMENSIONS), eq("[1.0,0.0]"), any());
        order.verify(manager).commit(write);
        assertReadAndWritePolicies(
            definitions.getAllValues().getFirst(),
            definitions.getAllValues().getLast()
        );
    }

    private static void assertReadAndWritePolicies(TransactionDefinition read, TransactionDefinition write) {
        assertThat(read.isReadOnly()).isTrue();
        assertThat(read.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        assertThat(write.isReadOnly()).isFalse();
        assertThat(write.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Test
    void createsFreshOpaqueAttemptKeysAndOnlySendsAuthorizedText() {
        configureModelAndRead(Optional.of(snapshot(PROJECTION, false)));
        when(provider.embed(any())).thenReturn(EmbeddingResponse.gateDenied("NO_BUDGET", SPACE, "mock"));
        assertThat(service.materialize(DOCUMENT).outcome()).isEqualTo(Outcome.GATE_DENIED);
        assertThat(service.materialize(DOCUMENT).outcome()).isEqualTo(Outcome.GATE_DENIED);
        var requests = ArgumentCaptor.forClass(EmbeddingRequest.class);
        verify(provider, times(2)).embed(requests.capture());
        assertThat(requests.getAllValues()).allSatisfy(
            EmbeddingMaterializationServiceTest::assertSafeRequest
        );
        assertThat(
            requests.getAllValues().stream().map(EmbeddingRequest::operationKey)
        ).doesNotHaveDuplicates();
    }

    private static void assertSafeRequest(EmbeddingRequest request) {
        assertThat(request.redactedCanonicalText()).isEqualTo(PROJECTION);
        assertThat(request.expectedDimensions()).isEqualTo(DIMENSIONS);
        assertThat(request.requestedModelSpace()).isEqualTo(SPACE);
        assertThat(request.stage1Eligible()).isTrue();
        assertThat(request.syntheticProvenanceVerified()).isTrue();
        assertThat(request.operationKey())
            .matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}:1")
            .doesNotContain(DOCUMENT.toString(), PROFILE.toString(), ACCOUNT.toString(), SPACE, CONTENT_HASH);
    }

    @Test
    void returnsReuseFromTheSnapshotWithoutCallingTheProvider() {
        configureModelAndRead(Optional.of(snapshot(PROJECTION, true)));
        assertThat(service.materialize(DOCUMENT)).isEqualTo(new Result(Outcome.REUSED, false));
        verifyNoInteractions(provider);
    }

    @Test
    void refusesAMissingOrIneligibleSnapshot() {
        configureModelAndRead(Optional.empty());
        assertThat(service.materialize(DOCUMENT)).isEqualTo(new Result(Outcome.STALE_OR_INELIGIBLE, false));
        verifyNoInteractions(provider);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { " \t\n" })
    void rejectsBlankAuthorizedText(String blank) {
        expectInvalidInput(blank);
    }

    @Test
    void rejectsInputBeyondTheCodePointLimit() {
        expectInvalidInput("\uD83D\uDD27".repeat(32_769));
    }

    private void expectInvalidInput(String text) {
        configureModelAndRead(Optional.of(snapshot(text, false)));
        assertThat(service.materialize(DOCUMENT)).isEqualTo(new Result(Outcome.PERMANENT_FAILURE, false));
        verifyNoInteractions(provider);
    }

    @Test
    void rejectsModelSubstitutionAndKeepsTheProviderUncertaintyFlag() {
        configureModelAndRead(Optional.of(snapshot(PROJECTION, false)));
        when(provider.embed(any())).thenReturn(vector("other:model:v1:2", true));
        assertThat(service.materialize(DOCUMENT)).isEqualTo(new Result(Outcome.INVALID_VECTOR, true));
        verify(repository, never()).publish(any(), any(), anyInt(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void requestsAPollHaltOnlyInPaidModeWhenSettledSuccessCannotBeEncoded(boolean paid) {
        configureModelAndRead(Optional.of(snapshot(PROJECTION, false)));
        when(router.isPaidDispatchConfigured()).thenReturn(paid);
        when(provider.embed(any())).thenReturn(vector("other:model:v1:2", false));
        assertThat(service.materialize(DOCUMENT)).isEqualTo(new Result(Outcome.INVALID_VECTOR, paid));
        verify(repository, never()).publish(any(), any(), anyInt(), any(), any());
    }

    @Test
    void checksTheActiveDimensionsAgainUnderThePublishFence() {
        Snapshot candidate = snapshot(PROJECTION, false);
        configureModelAndRead(Optional.of(candidate));
        when(router.activeEmbeddingDimensions()).thenReturn(DIMENSIONS, DIMENSIONS, DIMENSIONS + 1);
        when(provider.embed(any())).thenReturn(vector(SPACE, false));
        when(repository.publish(eq(candidate), eq(SPACE), eq(DIMENSIONS), any(), any())).thenAnswer(
            invocation -> {
                assertThat(invocation.<BooleanSupplier>getArgument(4).getAsBoolean()).isFalse();
                return Publication.STALE_OR_INELIGIBLE;
            }
        );
        assertThat(service.materialize(DOCUMENT)).isEqualTo(new Result(Outcome.STALE_OR_INELIGIBLE, false));
    }

    @Test
    void treatsTransportExceptionsAsAmbiguousWhenPaidDispatchIsConfigured() {
        configureModelAndRead(Optional.of(snapshot(PROJECTION, false)));
        when(router.isPaidDispatchConfigured()).thenReturn(true);
        when(provider.embed(any())).thenThrow(new IllegalStateException("untrusted upstream message"));
        assertThat(service.materialize(DOCUMENT)).isEqualTo(new Result(Outcome.TRANSIENT_FAILURE, true));
    }

    @Test
    void rejectsANullMockResponseWithoutWritingOrHoldingBudget() {
        configureModelAndRead(Optional.of(snapshot(PROJECTION, false)));
        when(provider.embed(any())).thenReturn(null);
        assertThat(service.materialize(DOCUMENT)).isEqualTo(new Result(Outcome.TRANSIENT_FAILURE, false));
        verify(repository, never()).publish(any(), any(), anyInt(), any(), any());
    }

    @Test
    void doesNotSignalAnAutomaticPaidReplacementAfterWriteFailure() {
        Snapshot candidate = snapshot(PROJECTION, false);
        configureModelAndRead(Optional.of(candidate));
        when(router.isPaidDispatchConfigured()).thenReturn(true);
        when(provider.embed(any())).thenReturn(vector(SPACE, false));
        when(repository.publish(eq(candidate), eq(SPACE), eq(DIMENSIONS), any(), any())).thenThrow(
            new DataAccessResourceFailureException("untrusted DB message")
        );
        assertThat(service.materialize(DOCUMENT)).isEqualTo(new Result(Outcome.TRANSIENT_FAILURE, true));
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void publishesUnderTheSameFenceOnOwnerHitAndMiss(boolean hit) {
        Snapshot candidate = snapshot(PROJECTION, false);
        configureModelAndRead(Optional.of(candidate));
        when(cache.enabled()).thenReturn(true);
        when(router.activeProviderId()).thenReturn("mock");
        when(fence.sequence()).thenReturn(7L);
        var ticket = new ScopedDiscoveryCache.Ticket("synthetic", "demb", 600);
        when(
            cache.vector(true, "PROFILE:" + PROFILE + ":" + ACCOUNT, 7L, SPACE, DIMENSIONS, CONTENT_HASH)
        ).thenReturn(ticket);
        when(cache.vector(ticket)).thenReturn(hit ? Optional.of("[1,0]") : Optional.empty());
        if (!hit) when(provider.embed(any())).thenReturn(vector(SPACE, false));
        when(repository.publish(eq(candidate), eq(SPACE), eq(DIMENSIONS), eq("[1.0,0.0]"), any())).thenReturn(
            Publication.CREATED
        );
        assertThat(service.materialize(DOCUMENT).outcome()).isEqualTo(Outcome.CREATED);
        verify(provider, times(hit ? 0 : 1)).embed(any());
        verify(cache, times(hit ? 0 : 1)).putVector(ticket, "[1.0,0.0]");
    }

    private void configureModelAndRead(Optional<Snapshot> candidate) {
        when(router.activeEmbeddingModelSpace()).thenReturn(SPACE);
        when(router.activeEmbeddingDimensions()).thenReturn(DIMENSIONS);
        when(transactions.getIfAvailable()).thenReturn(manager);
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(repository.load(DOCUMENT, SPACE, DIMENSIONS)).thenReturn(candidate);
    }

    private static Snapshot snapshot(String authorizedText, boolean reused) {
        return new Snapshot(
            DOCUMENT,
            Owner.PROFILE,
            PROFILE,
            ACCOUNT,
            1,
            CONTENT_HASH,
            authorizedText,
            "v2",
            reused
        );
    }

    private static EmbeddingResponse vector(String space, boolean uncertain) {
        return EmbeddingResponse.success(
            new float[] { 1.0f, 0.0f },
            space,
            "mock",
            0,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            uncertain,
            null
        );
    }
}
