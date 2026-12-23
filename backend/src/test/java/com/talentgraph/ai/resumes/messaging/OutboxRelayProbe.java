package com.talentgraph.ai.resumes.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.talentgraph.ai.resumes.messaging.ResumeJobPublisher.Outcome;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

public final class OutboxRelayProbe {

    private OutboxRelayProbe() {}

    public static void sweepWithoutPublishing(
        JdbcTemplate db,
        PlatformTransactionManager transactions,
        int maxAttempts
    ) {
        var settings = new OutboxProperties(false, 1000, 30, 20, maxAttempts, 1000, 30000);
        var publisher = mock(ResumeJobPublisher.class);
        var relay = new OutboxRelayService(
            transactions,
            new OutboxRepository(db, settings),
            settings,
            publisher,
            new ResumeMessageCodec(4096)
        );
        assertThat(relay.relayOnce()).isZero();
        verifyNoInteractions(publisher);
    }

    // A confirm has already arrived. Drop only the first completion write.
    public static void interruptAfterConfirm(OutboxRelayService relay) {
        doAnswer(call -> {
            assertThat((Outcome) call.getArgument(1)).isEqualTo(Outcome.ACK);
            return null;
        })
            .doCallRealMethod()
            .when(relay)
            .finalizeClaim(any(), any());
    }

    public static void delayFirstAck(OutboxRelayService relay, Runnable whilePaused) {
        doAnswer(call -> {
            assertThat((Outcome) call.getArgument(1)).isEqualTo(Outcome.ACK);
            whilePaused.run();
            return call.callRealMethod();
        })
            .doCallRealMethod()
            .when(relay)
            .finalizeClaim(any(), any());
    }
}
