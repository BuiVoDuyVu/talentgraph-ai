package com.talentgraph.ai.resumes.messaging;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ResumeMessageCodecTest {

    private final ResumeMessageCodec codec = new ResumeMessageCodec(4096);

    static ResumeProcessingMessage sample() {
        return ResumeProcessingMessage.create(ResumeProcessingJobCreatedEvent.upload(UUID.randomUUID()));
    }

    @Test
    void roundTripOpaqueFieldsOnly() {
        var sample = sample();
        var bytes = codec.encode(sample);
        assertThat(codec.decode(bytes)).isEqualTo(sample);
        assertThat(new String(bytes, StandardCharsets.UTF_8)).doesNotContain(
            "profileId",
            "objectKey",
            "text",
            "email"
        );
        assertThatIllegalArgumentException().isThrownBy(() -> codec.encode(new Object()));
    }

    @Test
    void rejectsNullBody() {
        reject(null);
    }

    @ParameterizedTest
    @ValueSource(strings = { "schemaVersion", "messageId", "jobId", "correlationId", "enqueuedAt" })
    void rejectsNonTextualFields(String field) throws Exception {
        var mapper = new ObjectMapper();
        var node = (ObjectNode) mapper.readTree(codec.encode(sample()));
        node.put(field, 123);
        reject(mapper.writeValueAsBytes(node));
    }

    @Test
    void rejectsMalformedBytesAndTrailingData() {
        String json = new String(codec.encode(sample()), StandardCharsets.UTF_8);
        reject(new byte[] { (byte) 0xc0, (byte) 0x80 });
        reject(new byte[4097]);
        reject((json + " {}").getBytes());
        reject(("{\"objectKey\":\"x\"," + json.substring(1)).getBytes());
        reject(("{\"processingVersion\":1," + json.substring(1)).getBytes());
        reject(json.replace("resume-job-v1", "resume-job-v2").getBytes());
        reject(json.replaceFirst("\"jobId\":\"[^\"]+\",", "").getBytes());
        reject(json.replaceFirst("\"jobId\":\"[^\"]+\"", "\"jobId\":\"1-1-1-1-1\"").getBytes());
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "-1", "null", "1.5", "\"1\"" })
    void onlyPositiveIntegers(String invalid) {
        String json = new String(codec.encode(sample()), StandardCharsets.UTF_8);
        reject(json.replace("\"processingVersion\":1", "\"processingVersion\":" + invalid).getBytes());
    }

    private void reject(byte[] input) {
        assertThatIllegalArgumentException().isThrownBy(() -> codec.decode(input));
    }
}
