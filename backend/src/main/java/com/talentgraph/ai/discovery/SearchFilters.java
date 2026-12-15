package com.talentgraph.ai.discovery;

import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.ContractValidation;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.api.PageResponse;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

record SearchFilters(
    int limit,
    String cursor,
    String query,
    List<UUID> skills,
    String experienceBand,
    String location,
    String employmentType,
    String mode
) {
    private static final int MAX_SKILLS = 20;
    private static final int MAX_TEXT_CODE_POINTS = 200;
    private static final Set<String> JOB_PARAMS = Set.of(
        "limit",
        "cursor",
        "query",
        "skills",
        "experienceBand",
        "location",
        "employmentType",
        "mode"
    );
    private static final Set<String> PROFILE_PARAMS = Set.of(
        "limit",
        "cursor",
        "query",
        "skills",
        "experienceBand",
        "location",
        "mode"
    );
    private static final Set<String> BANDS = Set.of("ENTRY", "MID", "SENIOR");
    private static final Set<String> EMPLOYMENT_TYPES = Set.of(
        "INTERN",
        "FULL_TIME",
        "PART_TIME",
        "CONTRACT"
    );
    private static final Set<String> MODES = Set.of("HYBRID", "SEMANTIC_ONLY", "KEYWORD_ONLY");

    static SearchFilters parse(Map<String, String[]> params, boolean jobs) {
        validateFields(params, jobs ? JOB_PARAMS : PROFILE_PARAMS);
        String mode = choice(value(params, "mode"), "mode", MODES);
        return new SearchFilters(
            pageLimit(value(params, "limit")),
            cursor(value(params, "cursor")),
            text(value(params, "query"), "query"),
            skillIds(params.get("skills")),
            choice(value(params, "experienceBand"), "experienceBand", BANDS),
            text(value(params, "location"), "location"),
            choice(value(params, "employmentType"), "employmentType", EMPLOYMENT_TYPES),
            mode == null ? "HYBRID" : mode
        );
    }

    private static void validateFields(Map<String, String[]> params, Set<String> allowed) {
        for (var param : params.entrySet()) {
            if (!allowed.contains(param.getKey())) {
                throw ApiException.invalidField(
                    JOB_PARAMS.contains(param.getKey()) ? param.getKey() : "query"
                );
            }
            String[] values = param.getValue();
            if (
                values == null ||
                values.length == 0 ||
                (!param.getKey().equals("skills") && values.length != 1)
            ) {
                throw ApiException.invalidField(param.getKey());
            }
        }
    }

    private static String value(Map<String, String[]> params, String field) {
        String[] values = params.get(field);
        return values == null ? null : values[0];
    }

    private static int pageLimit(String value) {
        if (value != null && !value.matches("[1-9][0-9]{0,2}")) {
            throw ApiException.invalidField("limit");
        }
        return PageResponse.parseLimit(value == null ? null : Integer.valueOf(value));
    }

    private static String cursor(String raw) {
        if (raw != null && raw.isBlank()) throw new ApiException(ApiErrorCode.INVALID_CURSOR, null);
        return raw;
    }

    private static List<UUID> skillIds(String[] values) {
        if (values == null) return List.of();
        if (values.length > MAX_SKILLS) throw ApiException.invalidField("skills");
        return Arrays.stream(values)
            .map(value -> ContractValidation.parseUuidParam(value, "skills"))
            .distinct()
            .sorted(Comparator.comparing(UUID::toString))
            .toList();
    }

    private static String text(String raw, String field) {
        if (raw == null) return null;
        var spaces = new StringBuilder(raw.length());
        raw
            .codePoints()
            .forEach(cp ->
                spaces.appendCodePoint(Character.getType(cp) == Character.SPACE_SEPARATOR ? ' ' : cp)
            );
        String value = Normalizer.normalize(spaces.toString().strip(), Normalizer.Form.NFC);
        if (
            raw.codePoints().anyMatch(SearchFilters::unsafeCodePoint) ||
            value.codePointCount(0, value.length()) > MAX_TEXT_CODE_POINTS ||
            value.codePoints().allMatch(cp -> Character.isWhitespace(cp) || Character.isSpaceChar(cp))
        ) {
            throw ApiException.invalidField(field);
        }
        return value;
    }

    private static boolean unsafeCodePoint(int cp) {
        int type = Character.getType(cp);
        return Character.isISOControl(cp) || type == Character.FORMAT || type == Character.SURROGATE;
    }

    private static String choice(String raw, String field, Set<String> values) {
        if (raw != null && !values.contains(raw)) throw ApiException.invalidField(field);
        return raw;
    }

    String filtersHash() {
        return KeysetCursor.sha256Hex(
            String.join(
                "\0",
                empty(query),
                skillArray(),
                empty(experienceBand),
                empty(location),
                empty(employmentType),
                mode
            )
        );
    }

    String skillArray() {
        return skills.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}"));
    }

    static String likeSubstring(String text) {
        return "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static String empty(String value) {
        return value == null ? "" : value;
    }
}
