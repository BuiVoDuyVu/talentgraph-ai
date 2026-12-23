package com.talentgraph.ai.resumes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.talentgraph.ai.resumes.ProcessingJobWorker.ClaimState;
import com.talentgraph.ai.shared.ports.ScreeningAdminPort;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProcessingJobWorkerUnitTest {

    @Test
    void computesExactTg007DeterministicSha256Backoff() throws Exception {
        UUID jobId = UUID.fromString("12345678-1234-4123-8123-1234567890ab");

        long attempt1 = ProcessingJobWorker.computeBackoffMs(jobId, 1);
        long attempt2 = ProcessingJobWorker.computeBackoffMs(jobId, 2);

        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        byte[] d1 = sha.digest((jobId + ":1").getBytes(StandardCharsets.UTF_8));
        long expected1 = 5_000L + ((((d1[0] & 0xFF) << 8) | (d1[1] & 0xFF)) % 1001);
        byte[] d2 = sha.digest((jobId + ":2").getBytes(StandardCharsets.UTF_8));
        long expected2 = 10_000L + ((((d2[0] & 0xFF) << 8) | (d2[1] & 0xFF)) % 1001);

        assertThat(attempt1).isEqualTo(expected1).isBetween(5_000L, 6_000L);
        assertThat(attempt2).isEqualTo(expected2).isBetween(10_000L, 11_000L);
        assertThat(ProcessingJobWorker.computeBackoffMs(jobId, 1)).isEqualTo(attempt1);
        assertThatThrownBy(() -> ProcessingJobWorker.computeBackoffMs(null, 1)).isInstanceOf(
            IllegalArgumentException.class
        );
        assertThatThrownBy(() -> ProcessingJobWorker.computeBackoffMs(jobId, 0)).isInstanceOf(
            IllegalArgumentException.class
        );
    }

    @Test
    void validatesProcessingJobPropertiesBounds() {
        ProcessingJobProperties defaults = ProcessingJobProperties.defaults();
        assertThat(defaults.leaseSeconds()).isEqualTo(120);
        assertThat(defaults.pollIntervalMs()).isEqualTo(5_000L);
        assertThat(defaults.maxAttempts()).isEqualTo(3);
        assertThat(defaults.batchSize()).isEqualTo(2);

        assertThatThrownBy(() -> new ProcessingJobProperties(true, 100L, 120, 3, 2)).isInstanceOf(
            IllegalArgumentException.class
        );
        assertThatThrownBy(() -> new ProcessingJobProperties(true, 5_000L, 5, 3, 2)).isInstanceOf(
            IllegalArgumentException.class
        );
        assertThatThrownBy(() -> new ProcessingJobProperties(true, 5_000L, 120, 0, 2)).isInstanceOf(
            IllegalArgumentException.class
        );
        assertThatThrownBy(() -> new ProcessingJobProperties(true, 5_000L, 120, 3, 0)).isInstanceOf(
            IllegalArgumentException.class
        );
    }

    @Test
    void exhaustedPendingIsTerminalEvenWithFutureDelay() {
        var worker = new ProcessingJobWorker(
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            ProcessingJobProperties.defaults(),
            null
        );
        assertThat(worker.classifyMiss("PENDING", 3, 100).state()).isEqualTo(ClaimState.ALREADY_TERMINAL);
        assertThat(worker.classifyMiss("PENDING", 4, 0).state()).isEqualTo(ClaimState.ALREADY_TERMINAL);
        assertThat(worker.classifyMiss("PENDING", 2, 100).state()).isEqualTo(ClaimState.NOT_DUE_YET);
        assertThat(worker.classifyMiss("PENDING", 2, 0).state()).isEqualTo(ClaimState.IN_FLIGHT_OR_LOCKED);
        assertThat(worker.classifyMiss("PROCESSING", 3, 0).state()).isEqualTo(ClaimState.IN_FLIGHT_OR_LOCKED);
    }

    @Test
    void maintainsClosedScreeningReasonAllowlists() {
        assertThat(ScreeningAdminPort.SCREENING_STATUSES).hasSize(8);
        assertThat(ScreeningAdminPort.SCREENING_DECISIONS).containsExactlyInAnyOrder(
            "APPROVE_FOR_STAGE2",
            "CONFIRM_NON_ELIGIBLE"
        );
        assertThat(ScreeningAdminPort.APPROVE_REASON_CODES).doesNotContainAnyElementsOf(
            ScreeningAdminPort.NON_ELIGIBLE_REASON_CODES
        );
    }
}
