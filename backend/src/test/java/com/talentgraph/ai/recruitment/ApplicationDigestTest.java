package com.talentgraph.ai.recruitment;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ApplicationDigestTest {
    @Test
    void computesExactTg006ApplyV1Sha256Digest() throws Exception {
        UUID profileId = UUID.fromString("00000000-0000-4000-8000-000000000010");
        UUID jobId = UUID.fromString("00000000-0000-4000-8000-000000000002");
        UUID keyId = UUID.fromString("00000000-0000-4000-8000-000000000099");
        String expectedInput = "apply-v1\n"
                + "00000000-0000-4000-8000-000000000010\n"
                + "00000000-0000-4000-8000-000000000002\n"
                + "00000000-0000-4000-8000-000000000099\n"
                + "3";
        String expectedHex = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(expectedInput.getBytes(StandardCharsets.US_ASCII)));

        String actual = ApplicationService.computeSubmissionIntentDigest(profileId, jobId, keyId, 3L);
        assertThat(actual).isEqualTo(expectedHex).hasSize(64);
        assertThat(ApplicationService.computeSubmissionIntentDigest(profileId, jobId, keyId, 4L)).isNotEqualTo(actual);
    }
}
