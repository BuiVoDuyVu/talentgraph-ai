package com.talentgraph.ai.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.talentgraph.ai.discovery.EmbeddingMaterializationRepository.Position;
import com.talentgraph.ai.discovery.EmbeddingMaterializationService.Outcome;
import com.talentgraph.ai.discovery.EmbeddingMaterializationService.Result;
import com.talentgraph.ai.shared.ports.AiModelRouterPort;
import com.talentgraph.ai.shared.web.CorrelationIdFilter;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessResourceFailureException;

class EmbeddingMaterializationSchedulerTest {

    private static final Position FIRST = new Position(Instant.EPOCH, new UUID(0L, 1L));
    private static final Position SECOND = new Position(Instant.EPOCH, new UUID(0L, 2L));
    private static final Position THIRD = new Position(Instant.EPOCH, new UUID(0L, 3L));
    private static final Result CREATED = new Result(Outcome.CREATED, false);
    private static final int BATCH_SIZE = 2;
    private static final int WAIT_SECONDS = 5;

    private final EmbeddingMaterializationService service = mock(EmbeddingMaterializationService.class);
    private final AiModelRouterPort router = mock(AiModelRouterPort.class);

    @Test
    void skipsAnOverlappingTickWhileTheFirstTickOwnsThePoll() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var scheduler = scheduler(BATCH_SIZE);
        when(service.pending(BATCH_SIZE, null))
            .thenAnswer(invocation -> {
                entered.countDown();
                assertThat(release.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
                return List.of(FIRST);
            })
            .thenReturn(List.of());
        when(service.materialize(FIRST.documentId())).thenReturn(CREATED);

        try (var executor = Executors.newSingleThreadExecutor()) {
            var initialPoll = executor.submit(scheduler::pollOnce);
            try {
                assertThat(entered.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
                scheduler.pollOnce();
                verify(service).pending(BATCH_SIZE, null);
            } finally {
                release.countDown();
            }
            initialPoll.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
        verify(service).materialize(FIRST.documentId());
        verifyNoMoreInteractions(service);
    }

    @Test
    void stopsTheCurrentBatchImmediatelyOnGateDenial() {
        var scheduler = scheduler(BATCH_SIZE);
        when(service.pending(BATCH_SIZE, null)).thenReturn(List.of(FIRST, SECOND));
        when(service.pending(BATCH_SIZE, FIRST)).thenReturn(List.of(SECOND));
        when(service.materialize(FIRST.documentId())).thenReturn(new Result(Outcome.GATE_DENIED, false));
        when(service.materialize(SECOND.documentId())).thenReturn(CREATED);

        scheduler.pollOnce();
        verify(service, never()).materialize(SECOND.documentId());
        scheduler.pollOnce();

        var calls = inOrder(service);
        calls.verify(service).pending(BATCH_SIZE, null);
        calls.verify(service).materialize(FIRST.documentId());
        calls.verify(service).pending(BATCH_SIZE, FIRST);
        calls.verify(service).materialize(SECOND.documentId());
        calls.verifyNoMoreInteractions();
    }

    @ParameterizedTest
    @EnumSource(Outcome.class)
    void haltsAutomaticPaidPollingForAnyCostUncertainOutcome(Outcome outcome) {
        var scheduler = scheduler(BATCH_SIZE);
        when(router.isPaidDispatchConfigured()).thenReturn(true);
        when(service.pending(BATCH_SIZE, null)).thenReturn(List.of(FIRST, SECOND));
        when(service.materialize(FIRST.documentId())).thenReturn(new Result(outcome, true));

        scheduler.pollOnce();
        scheduler.pollOnce();
        scheduler.pollOnce();

        verify(service).pending(BATCH_SIZE, null);
        verify(service).materialize(FIRST.documentId());
        verifyNoMoreInteractions(service);
    }

    @ParameterizedTest
    @EnumSource(value = Outcome.class, names = { "PERMANENT_FAILURE", "INVALID_VECTOR" })
    void continuesTheBatchAfterAPermanentOrInvalidResult(Outcome failure) {
        var scheduler = scheduler(BATCH_SIZE);
        when(service.pending(BATCH_SIZE, null)).thenReturn(List.of(FIRST, SECOND));
        when(service.materialize(FIRST.documentId())).thenReturn(new Result(failure, false));
        when(service.materialize(SECOND.documentId())).thenReturn(CREATED);

        scheduler.pollOnce();

        var calls = inOrder(service);
        calls.verify(service).pending(BATCH_SIZE, null);
        calls.verify(service).materialize(FIRST.documentId());
        calls.verify(service).materialize(SECOND.documentId());
        verifyNoMoreInteractions(service);
    }

    @ParameterizedTest
    @EnumSource(value = Outcome.class, names = { "PERMANENT_FAILURE", "INVALID_VECTOR" })
    void advancesPastFailedHeadWithBatchSizeOneAndWrapsAfterTheCorpus(Outcome failure) {
        var scheduler = scheduler(1);
        when(service.pending(1, null)).thenReturn(List.of(FIRST));
        when(service.pending(1, FIRST)).thenReturn(List.of(SECOND));
        when(service.pending(1, SECOND)).thenReturn(List.of());
        when(service.materialize(FIRST.documentId())).thenReturn(new Result(failure, false));
        when(service.materialize(SECOND.documentId())).thenReturn(CREATED);

        scheduler.pollOnce();
        scheduler.pollOnce();
        scheduler.pollOnce();

        var calls = inOrder(service);
        calls.verify(service).pending(1, null);
        calls.verify(service).materialize(FIRST.documentId());
        calls.verify(service).pending(1, FIRST);
        calls.verify(service).materialize(SECOND.documentId());
        calls.verify(service).pending(1, SECOND);
        calls.verify(service).pending(1, null);
        calls.verify(service).materialize(FIRST.documentId());
        calls.verifyNoMoreInteractions();
    }

    @Test
    void continuesTheCurrentBatchAndFuturePollsWhenMockReportsUncertainCost() {
        var scheduler = scheduler(BATCH_SIZE);
        when(service.pending(BATCH_SIZE, null)).thenReturn(List.of(FIRST, SECOND));
        when(service.pending(BATCH_SIZE, SECOND)).thenReturn(List.of(THIRD));
        when(service.materialize(FIRST.documentId())).thenReturn(new Result(Outcome.TRANSIENT_FAILURE, true));
        when(service.materialize(SECOND.documentId())).thenReturn(CREATED);
        when(service.materialize(THIRD.documentId())).thenReturn(CREATED);

        scheduler.pollOnce();
        scheduler.pollOnce();

        var calls = inOrder(service);
        calls.verify(service).pending(BATCH_SIZE, null);
        calls.verify(service).materialize(FIRST.documentId());
        calls.verify(service).materialize(SECOND.documentId());
        calls.verify(service).pending(BATCH_SIZE, SECOND);
        calls.verify(service).materialize(THIRD.documentId());
        calls.verifyNoMoreInteractions();
    }

    @Test
    void logsOnlyACorrelatedStatusAndRecoversOnTheNextPoll() {
        var scheduler = scheduler(BATCH_SIZE);
        when(service.pending(BATCH_SIZE, null))
            .thenThrow(new DataAccessResourceFailureException("synthetic private outage detail"))
            .thenReturn(List.of(FIRST));
        when(service.materialize(FIRST.documentId())).thenReturn(CREATED);
        var logger = (Logger) LoggerFactory.getLogger(EmbeddingMaterializationScheduler.class);
        var events = new MdcCapturingAppender();
        events.start();
        logger.addAppender(events);
        try {
            scheduler.pollOnce();
            scheduler.pollOnce();
        } finally {
            logger.detachAppender(events);
            events.stop();
        }

        assertThat(events.list)
            .filteredOn(event -> event.getFormattedMessage().startsWith("embedding_poll"))
            .singleElement()
            .satisfies(event -> {
                assertThat(event.getFormattedMessage()).isEqualTo("embedding_poll status=UNAVAILABLE");
                assertThat(event.getThrowableProxy()).isNull();
                String correlation = event.getMDCPropertyMap().get(CorrelationIdFilter.ATTRIBUTE);
                assertThat(UUID.fromString(correlation).toString()).isEqualTo(correlation);
            });
        assertThat(MDC.get(CorrelationIdFilter.ATTRIBUTE)).isNull();
        verify(service).materialize(FIRST.documentId());
    }

    private EmbeddingMaterializationScheduler scheduler(int batchSize) {
        return new EmbeddingMaterializationScheduler(
            service,
            router,
            new EmbeddingProperties(true, 5000, batchSize)
        );
    }

    private static class MdcCapturingAppender extends ListAppender<ILoggingEvent> {

        @Override
        protected void append(ILoggingEvent event) {
            event.prepareForDeferredProcessing();
            super.append(event);
        }
    }
}
