package com.talentgraph.ai.resumes.messaging;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;

final class ResumeMessageCodec {

    private final ObjectMapper mapper = new ObjectMapper()
        .registerModule(new JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
        .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
        .enable(
            DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
            DeserializationFeature.FAIL_ON_TRAILING_TOKENS
        );
    private final int limit;

    ResumeMessageCodec(int limit) {
        this.limit = limit;
    }

    byte[] encode(Object event) {
        if (!(event instanceof ResumeProcessingMessage || event instanceof DeadLetterEvent)) {
            throw new IllegalArgumentException("Unsupported event");
        }
        try {
            return mapper.writeValueAsBytes(event);
        } catch (IOException invalid) {
            throw new IllegalStateException("Cannot encode event");
        }
    }

    ResumeProcessingMessage decode(byte[] bytes) {
        if (bytes == null || bytes.length > limit) {
            throw new IllegalArgumentException("Missing or oversized envelope");
        }
        try {
            String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            JsonNode node = mapper.readTree(json);
            checkFields(node);
            return mapper.treeToValue(node, ResumeProcessingMessage.class);
        } catch (IOException | DateTimeParseException invalid) {
            throw new IllegalArgumentException("Invalid envelope");
        }
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isTextual()) {
            throw new IllegalArgumentException("Expected a string field");
        }
        return value.textValue();
    }

    private void checkFields(JsonNode node) {
        if (
            node == null ||
            !node.isObject() ||
            !node.path("processingVersion").isInt() ||
            !ResumeProcessingMessage.VERSION.equals(text(node, "schemaVersion"))
        ) {
            throw new IllegalArgumentException("Invalid fields");
        }
        Instant.parse(text(node, "enqueuedAt"));
        for (String field : new String[] { "messageId", "jobId", "correlationId" }) {
            String raw = text(node, field);
            if (!UUID.fromString(raw).toString().equalsIgnoreCase(raw)) {
                throw new IllegalArgumentException("Invalid UUID");
            }
        }
    }
}
