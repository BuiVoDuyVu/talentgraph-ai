package com.talentgraph.ai.resumes.messaging;

import static com.talentgraph.ai.resumes.ProcessingJobWorker.*;
import static com.talentgraph.ai.resumes.ProcessingJobWorker.ClaimState.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.talentgraph.ai.resumes.ProcessingJobWorker;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class ResumeDeliveryRouterTest {

    private final ProcessingJobWorker worker = mock(ProcessingJobWorker.class);
    private final ResumeJobPublisher publisher = mock(ResumeJobPublisher.class);
    private final ResumeDeliveryRouter router = new ResumeDeliveryRouter(worker, publisher, 3);
    private final ResumeProcessingMessage message = ResumeMessageCodecTest.sample();

    private void outcome(ClaimState state, int attempts) {
        ClaimedJob job = state == CLAIMED
            ? new ClaimedJob(message.jobId(), null, null, null, null, null, 1, 1, 1, attempts, false)
            : null;
        when(worker.claimJobById(message.jobId(), 1)).thenReturn(new ClaimOutcome(state, job, attempts, 100));
    }

    private void route(int deferrals) {
        router.route(message, router.counters(Map.of("x-tg-defer-count", deferrals)));
    }

    @ParameterizedTest
    @EnumSource(
        value = ClaimState.class,
        names = { "ALREADY_TERMINAL", "IN_FLIGHT_OR_LOCKED", "REVOKED_OR_MISSING" }
    )
    void skipsWithoutWork(ClaimState state) {
        outcome(state, 1);
        route(0);
        verify(worker, never()).executeClaimedJob(any());
        verifyNoInteractions(publisher);
    }

    @Test
    void boundedDeferral() {
        outcome(NOT_DUE_YET, 1);
        route(2);
        route(3);
        verify(publisher).retry(message, 1, 2, 3);
        verifyNoMoreInteractions(publisher);
        verify(worker, never()).executeClaimedJob(any());
        assertThatIllegalArgumentException().isThrownBy(() -> route(4));
        assertThatIllegalArgumentException().isThrownBy(() -> router.counters(Map.of("x-tg-attempt", 4)));
        assertThatIllegalArgumentException().isThrownBy(() -> router.counters(Map.of("x-tg-attempt", "2")));
    }

    @Test
    void rejectsNullHeaders() {
        assertThatIllegalArgumentException().isThrownBy(() -> router.counters(null));
    }

    @Test
    void refundedAttemptAdvancesDeliveryBudgetWithoutChangingTier() {
        outcome(CLAIMED, 1);
        when(worker.executeClaimedJob(any())).thenReturn(PublishStatus.RETRY_SCHEDULED);
        router.route(message, router.counters(Map.of("x-tg-attempt", 2)));
        verify(publisher).retry(message, 1, 3, 0);
        verifyNoMoreInteractions(publisher);
    }

    @Test
    void refundedAttemptCannotRestartExhaustedDeliveryBudget() {
        outcome(CLAIMED, 1);
        when(worker.executeClaimedJob(any())).thenReturn(PublishStatus.RETRY_SCHEDULED);
        router.route(message, router.counters(Map.of("x-tg-attempt", 3)));
        verify(publisher).dead(
            argThat(
                event -> event.reason() == DeadLetterEvent.Reason.ATTEMPTS_EXHAUSTED && event.attempts() == 3
            )
        );
        verifyNoMoreInteractions(publisher);
    }

    @Test
    void earlyDeliveryPreservesHigherHeaderAndStopsAtDeferralLimit() {
        outcome(NOT_DUE_YET, 1);
        router.route(message, router.counters(Map.of("x-tg-attempt", 3)));
        router.route(message, router.counters(Map.of("x-tg-attempt", 3, "x-tg-defer-count", 3)));
        verify(publisher).retry(message, 1, 3, 1);
        verifyNoMoreInteractions(publisher);
        verify(worker, never()).executeClaimedJob(any());
    }

    @Test
    void retryAndCap() {
        when(worker.executeClaimedJob(any())).thenReturn(PublishStatus.RETRY_SCHEDULED);
        for (int i = 1; i <= 3; i++) {
            outcome(CLAIMED, i);
            route(0);
        }
        verify(publisher).retry(message, 1, 2, 0);
        verify(publisher).retry(message, 2, 3, 0);
        verify(publisher).dead(argThat(event -> event.attempts() == 3));
        verifyNoMoreInteractions(publisher);
    }

    @Test
    void completedFencedAndExhausted() {
        outcome(CLAIMED, 3);
        when(worker.executeClaimedJob(any())).thenReturn(
            PublishStatus.FENCED_ABORTED,
            PublishStatus.PUBLISHED
        );
        route(0);
        route(0);
        verifyNoInteractions(publisher);
        when(worker.attemptsExhausted(message.jobId())).thenReturn(true);
        route(0);
        verify(publisher).dead(argThat(event -> event.reason() == DeadLetterEvent.Reason.ATTEMPTS_EXHAUSTED));
    }

    @Test
    void unexpectedErrorAndOfflineDlqDoNotRequeue() {
        outcome(CLAIMED, 1);
        when(worker.executeClaimedJob(any())).thenThrow(new IllegalStateException());
        doThrow(new IllegalStateException()).when(publisher).dead(any());
        route(0);
        verify(publisher).dead(
            argThat(event -> event.reason() == DeadLetterEvent.Reason.UNEXPECTED_CONSUMER_ERROR)
        );
    }
}
