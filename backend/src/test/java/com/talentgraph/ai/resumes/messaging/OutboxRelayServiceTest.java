package com.talentgraph.ai.resumes.messaging;

import static com.talentgraph.ai.resumes.messaging.ResumeJobPublisher.Outcome.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.talentgraph.ai.resumes.messaging.OutboxRepository.Claim;
import com.talentgraph.ai.resumes.messaging.ResumeJobPublisher.Outcome;
import com.talentgraph.ai.shared.web.CorrelationIdFilter;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

class OutboxRelayServiceTest {

    private final OutboxRepository repo = mock(OutboxRepository.class);
    private final ResumeJobPublisher publisher = mock(ResumeJobPublisher.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final OutboxProperties settings = new OutboxProperties(true, 1000, 30, 2, 5, 1000, 5000);
    private final ResumeMessageCodec codec = new ResumeMessageCodec(4096);
    private final ResumeProcessingMessage event = ResumeMessageCodecTest.sample();
    private final String json = new String(codec.encode(event), StandardCharsets.UTF_8);
    private final OutboxRelayService service = new OutboxRelayService(
        manager,
        repo,
        settings,
        publisher,
        codec
    );

    OutboxRelayServiceTest() {
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
    }

    private Claim row(int attempts) {
        return new Claim(
            event.messageId(),
            event.jobId(),
            event.processingVersion(),
            event.correlationId(),
            json,
            attempts,
            7
        );
    }

    @Test
    void fastPathClaimsAndFencesAckInSeparateTransactions() {
        var claim = row(1);
        when(repo.claimEventById(claim.id())).thenReturn(claim);
        when(publisher.publishOutbox(event)).thenAnswer(call -> {
            assertThat(MDC.get(CorrelationIdFilter.ATTRIBUTE)).isEqualTo(event.correlationId().toString());
            return ACK;
        });
        when(repo.finish(claim, "PUBLISHED", null, 0)).thenReturn(true);
        service.relayEventById(claim.id());
        assertThat(MDC.get(CorrelationIdFilter.ATTRIBUTE)).isNull();
        var ordered = inOrder(repo, manager, publisher);
        ordered.verify(repo).claimEventById(claim.id());
        ordered.verify(manager).commit(any());
        ordered.verify(publisher).publishOutbox(event);
        ordered.verify(repo).finish(claim, "PUBLISHED", null, 0);
        verify(manager, times(2)).getTransaction(
            argThat(
                definition ->
                    definition.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW
            )
        );
        verify(manager).getTransaction(
            argThat(
                definition ->
                    definition.getPropagationBehavior() == TransactionDefinition.PROPAGATION_NOT_SUPPORTED
            )
        );
    }

    @ParameterizedTest
    @EnumSource(
        value = Outcome.class,
        names = { "BROKER_UNAVAILABLE", "BROKER_UNCONFIRMED", "BROKER_UNROUTED" }
    )
    void cappedBackoffAndExhaustion(Outcome failure) {
        Claim first = row(4);
        Claim last = row(5);
        when(repo.claimNextDueEvent()).thenReturn(first, last);
        when(publisher.publishOutbox(event)).thenReturn(failure);
        assertThat(service.relayOnce()).isEqualTo(2);
        verify(repo).finish(first, "PENDING", failure.name(), 5000);
        verify(repo).finish(last, "FAILED", "ATTEMPTS_EXHAUSTED", 0);
        verify(repo, times(2)).claimNextDueEvent();
    }

    @Test
    void exceptionIsRedactedAndExistingMdcRestored() {
        var claim = row(2);
        when(repo.claimEventById(claim.id())).thenReturn(claim);
        when(publisher.publishOutbox(event)).thenThrow(new IllegalStateException("untrusted-details"));
        var caller = UUID.randomUUID().toString();
        try (var ignored = MDC.putCloseable(CorrelationIdFilter.ATTRIBUTE, caller)) {
            service.relayEventById(claim.id());
            assertThat(MDC.get(CorrelationIdFilter.ATTRIBUTE)).isEqualTo(caller);
        }
        verify(repo).finish(claim, "PENDING", "BROKER_UNAVAILABLE", 2000);
    }

    @Test
    void mismatchedEnvelopeIsNeverPublished() {
        var original = row(1);
        var wrong = UUID.randomUUID();
        for (var claim : new Claim[] {
            new Claim(wrong, original.jobId(), 1, original.correlationId(), json, 1, 7),
            new Claim(original.id(), wrong, 1, original.correlationId(), json, 1, 7),
            new Claim(original.id(), original.jobId(), 2, original.correlationId(), json, 1, 7),
            new Claim(original.id(), original.jobId(), 1, wrong, json, 1, 7),
            new Claim(original.id(), original.jobId(), 1, original.correlationId(), "{}", 1, 7),
        }) {
            when(repo.claimEventById(claim.id())).thenReturn(claim);
            service.relayEventById(claim.id());
            verify(repo).finish(claim, "PENDING", "BROKER_UNCONFIRMED", 1000);
        }
        verifyNoInteractions(publisher);
    }

    private void expiredRows(JdbcTemplate db, UUID first, UUID last) throws Exception {
        var rows = mock(ResultSet.class);
        when(rows.getObject("id", UUID.class)).thenReturn(first, last);
        when(rows.getInt("attempts")).thenReturn(2, 5);
        when(
            db.query(
                contains("FOR UPDATE SKIP LOCKED"),
                org.mockito.ArgumentMatchers.<RowMapper<Object>>any(),
                eq(settings.batchSize())
            )
        ).thenAnswer(call -> {
            RowMapper<?> mapper = call.getArgument(1);
            return List.of(mapper.mapRow(rows, 0), mapper.mapRow(rows, 1));
        });
    }

    @Test
    void expiredLeasesRetryOrFailWithoutRecordingBrokerDetails() throws Exception {
        var db = mock(JdbcTemplate.class);
        var first = UUID.randomUUID();
        var last = UUID.randomUUID();
        expiredRows(db, first, last);
        new OutboxRepository(db, settings).reclaimExpired();
        verify(db).update(
            contains("generation = generation + 1"),
            eq("PENDING"),
            eq(2000L),
            eq("BROKER_UNCONFIRMED"),
            eq(first)
        );
        verify(db).update(
            contains("lease_until = NULL"),
            eq("FAILED"),
            eq(0L),
            eq("ATTEMPTS_EXHAUSTED"),
            eq(last)
        );
    }

    @Test
    void pendingAtOrAboveTheNewAttemptLimitFailsWithoutWaitingForItsDueTime() {
        var db = mock(JdbcTemplate.class);
        new OutboxRepository(db, settings).failExhaustedPending();
        var query = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(db).update(query.capture(), eq(settings.maxAttempts()), eq(settings.batchSize()));
        assertThat(query.getValue())
            .contains(
                "WHERE state = 'PENDING' AND attempts >= ?",
                "ORDER BY id ASC LIMIT ? FOR UPDATE SKIP LOCKED",
                "state = 'FAILED'",
                "last_error_code = 'ATTEMPTS_EXHAUSTED'",
                "generation = generation + 1",
                "updated_at = clock_timestamp()",
                "WHERE id IN (SELECT id FROM exhausted)"
            )
            .doesNotContain("next_attempt_at");
    }

    @Test
    void cancelledWorkIncludesVersionMismatchTerminalOrRevokedRows() {
        var db = mock(JdbcTemplate.class);
        new OutboxRepository(db, settings).cancelObsolete();
        var query = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(db).update(query.capture(), eq(settings.batchSize()));
        assertThat(query.getValue())
            .contains(
                "state = 'CANCELLED'",
                "last_error_code = 'JOB_NOT_PENDING'",
                "pj.state IN ('COMPLETED', 'FAILED', 'CANCELLED')",
                "OR pj.processing_version <> oe.processing_version",
                "r.revoked_at IS NOT NULL",
                "p.revoked_at IS NOT NULL",
                "FOR UPDATE OF oe SKIP LOCKED"
            )
            .doesNotContain("'PROCESSING'");
    }

    @Test
    void sweepCompletesAllMaintenanceInOneTransactionBeforeClaim() {
        assertThat(service.relayOnce()).isZero();
        var ordered = inOrder(repo, manager);
        ordered.verify(manager).getTransaction(any());
        ordered.verify(repo).reclaimExpired();
        ordered.verify(repo).failExhaustedPending();
        ordered.verify(repo).cancelObsolete();
        ordered.verify(manager).commit(any());
        ordered.verify(manager).getTransaction(any());
        ordered.verify(repo).claimNextDueEvent();
        verify(manager, times(2)).commit(any());
        verifyNoInteractions(publisher);
    }

    @Test
    void fencedCompletionDoesNotOverwriteNewGeneration() {
        when(repo.finish(row(1), "PUBLISHED", null, 0)).thenReturn(false);
        service.finalizeClaim(row(1), ACK);
        verify(repo).finish(row(1), "PUBLISHED", null, 0);
        verifyNoMoreInteractions(repo);
    }

    @Test
    void afterCommitNeverPropagatesFailedClaim() {
        var wakeup = new OutboxWakeup(service);
        var pending = new OutboxWriter.Pending(event.messageId());
        when(repo.claimEventById(event.messageId())).thenThrow(new IllegalStateException());
        assertThatCode(() -> wakeup.wake(pending)).doesNotThrowAnyException();
        verifyNoInteractions(publisher);
    }

    @Test
    void sweepCannotOverlapAndRecoversAfterFailure() {
        var scheduler = new OutboxRelayScheduler(service);
        doAnswer(invocation -> {
            scheduler.tick();
            throw new IllegalStateException();
        })
            .doNothing()
            .when(repo)
            .reclaimExpired();
        scheduler.tick();
        scheduler.tick();
        verify(repo, times(2)).reclaimExpired();
        verify(repo).cancelObsolete();
    }
}
