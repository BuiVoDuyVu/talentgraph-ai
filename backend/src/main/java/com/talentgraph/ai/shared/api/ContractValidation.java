package com.talentgraph.ai.shared.api;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

public final class ContractValidation {

    public static final long MAX_SAFE_JSON_INTEGER = 9_007_199_254_740_991L;
    private static final Instant MIN_BOUNDED_INSTANT = Instant.parse("1970-01-01T00:00:00Z");
    private static final Instant MAX_BOUNDED_INSTANT = Instant.parse("9999-12-31T23:59:59.999999Z");
    private static final Pattern TAXONOMY_VERSION = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private ContractValidation() {}

    public static void requireOnlyFields(JsonNode body, Set<String> allowed) {
        if (body == null || !body.isObject()) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST, null);
        }
        var names = body.fieldNames();
        while (names.hasNext()) {
            if (!allowed.contains(names.next())) {
                throw new ApiException(ApiErrorCode.INVALID_REQUEST, null);
            }
        }
    }

    public static void requireOnlyQueryParams(HttpServletRequest request, Set<String> allowed) {
        requireOnlyQueryParams(request, allowed, Set.of());
    }

    public static void requireOnlyQueryParams(
        HttpServletRequest request,
        Set<String> allowed,
        Set<String> multiValued
    ) {
        if (request == null) {
            return;
        }
        for (var entry : request.getParameterMap().entrySet()) {
            String key = entry.getKey();
            String[] values = entry.getValue();
            if (
                !allowed.contains(key) || values == null || (!multiValued.contains(key) && values.length > 1)
            ) {
                throw new ApiException(ApiErrorCode.INVALID_REQUEST, null);
            }
        }
    }

    public static void requireEmptyBody(HttpServletRequest request) {
        if (request == null) {
            return;
        }
        try {
            if (request.getInputStream().read() != -1) {
                throw new ApiException(ApiErrorCode.INVALID_REQUEST, null);
            }
        } catch (java.io.IOException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST, null);
        }
    }

    public static UUID requireUuid(JsonNode node, String field) {
        UUID parsed = optionalUuid(node, field);
        if (parsed == null) {
            throw ApiException.invalidField(field);
        }
        return parsed;
    }

    public static UUID parseUuidParam(String raw, String field) {
        if (raw == null) {
            throw ApiException.invalidField(field);
        }
        try {
            UUID parsed = UUID.fromString(raw);
            if (!parsed.toString().equalsIgnoreCase(raw)) {
                throw ApiException.invalidField(field);
            }
            return parsed;
        } catch (IllegalArgumentException invalid) {
            throw ApiException.invalidField(field);
        }
    }

    public static String requireText(JsonNode node, String field, int min, int max) {
        if (node == null || !node.isTextual()) {
            throw ApiException.invalidField(field);
        }
        return normalizeText(node.textValue(), field, min, max);
    }

    public static String requireMultilineText(JsonNode node, String field, int min, int max) {
        if (node == null || !node.isTextual()) {
            throw ApiException.invalidField(field);
        }
        String normalized = node.textValue().replace("\r\n", "\n").replace("\r", "\n");
        if (normalized.codePoints().anyMatch(cp -> cp != '\n' && Character.isISOControl(cp))) {
            throw ApiException.invalidField(field);
        }
        String trimmed = normalized.strip();
        int len = trimmed.codePointCount(0, trimmed.length());
        if (len < min || len > max) {
            throw ApiException.invalidField(field);
        }
        return trimmed;
    }

    public static String requireEnum(JsonNode node, String field, Set<String> allowed) {
        if (node == null || !node.isTextual() || !allowed.contains(node.textValue())) {
            throw ApiException.invalidField(field);
        }
        return node.textValue();
    }

    public static String requireTaxonomyVersion(JsonNode node) {
        String value = node == null ? null : node.textValue();
        if (!isCanonicalTaxonomyVersion(value)) {
            throw ApiException.invalidField("taxonomyVersion");
        }
        return value;
    }

    public static String optionalTaxonomyVersion(JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull() ? null : requireTaxonomyVersion(node);
    }

    public static boolean isCanonicalTaxonomyVersion(String value) {
        return value != null && TAXONOMY_VERSION.matcher(value).matches();
    }

    public static String optionalText(JsonNode node, String field, int min, int max) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (!node.isTextual()) {
            throw ApiException.invalidField(field);
        }
        return normalizeText(node.textValue(), field, min, max);
    }

    public static String normalizeText(String raw, String field, int min, int max) {
        if (raw == null || raw.codePoints().anyMatch(Character::isISOControl)) {
            throw ApiException.invalidField(field);
        }
        String trimmed = raw.strip();
        int len = trimmed.codePointCount(0, trimmed.length());
        if (len < min || len > max) {
            throw ApiException.invalidField(field);
        }
        return trimmed;
    }

    public static long requireNonNegativeLong(JsonNode node, String field) {
        if (node == null || !node.isIntegralNumber() || !node.canConvertToLong()) {
            throw ApiException.invalidField(field);
        }
        long value = node.longValue();
        if (value < 0 || value > MAX_SAFE_JSON_INTEGER) {
            throw ApiException.invalidField(field);
        }
        return value;
    }

    public static boolean requireBoolean(JsonNode node, String field) {
        if (node == null || !node.isBoolean()) {
            throw ApiException.invalidField(field);
        }
        return node.booleanValue();
    }

    public static UUID optionalUuid(JsonNode node, String field) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (!node.isTextual()) {
            throw ApiException.invalidField(field);
        }
        try {
            String raw = node.textValue();
            UUID parsed = UUID.fromString(raw);
            if (!parsed.toString().equalsIgnoreCase(raw)) {
                throw ApiException.invalidField(field);
            }
            return parsed;
        } catch (IllegalArgumentException invalid) {
            throw ApiException.invalidField(field);
        }
    }

    public static Instant parseBoundedOptionalInstant(String raw, String field) {
        if (raw == null) {
            return null;
        }
        if (raw.isBlank()) {
            throw ApiException.invalidField(field);
        }
        try {
            Instant parsed = Instant.parse(raw);
            if (parsed.isBefore(MIN_BOUNDED_INSTANT) || parsed.isAfter(MAX_BOUNDED_INSTANT)) {
                throw ApiException.invalidField(field);
            }
            return parsed;
        } catch (DateTimeParseException invalid) {
            throw ApiException.invalidField(field);
        }
    }

    public static long parseIfMatchRevision(String header) {
        if (header == null || !header.matches("\"(?:0|[1-9][0-9]{0,15})\"")) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST, null);
        }
        try {
            long value = Long.parseLong(header.substring(1, header.length() - 1));
            if (value < 0 || value > MAX_SAFE_JSON_INTEGER) {
                throw new ApiException(ApiErrorCode.INVALID_REQUEST, null);
            }
            return value;
        } catch (NumberFormatException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST, null);
        }
    }

    public static String formatEtag(long revision) {
        return "\"" + revision + "\"";
    }
}
