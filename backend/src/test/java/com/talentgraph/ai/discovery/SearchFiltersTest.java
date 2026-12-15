package com.talentgraph.ai.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SearchFiltersTest {

    private static final String FIRST = "10000000-0000-4000-8000-000000000001";
    private static final String LAST = "f0000000-0000-4000-8000-000000000002";

    @ParameterizedTest
    @CsvSource(
        {
            "limit,0",
            "limit,101",
            "limit,1000",
            "limit,+1",
            "mode,EXPERIMENTAL",
            "experienceBand,UNKNOWN",
            "employmentType,REMOTE",
            "skills,1-1-1-1-1",
            "unknown,anything",
        }
    )
    void rejectsInvalidScalarAndUuidFilters(String field, String value) {
        rejects(Map.of(field, new String[] { value }), true);
    }

    @ParameterizedTest
    @ValueSource(strings = { "query", "location" })
    void rejectsInvisibleAndMalformedText(String field) {
        for (String value : List.of(
            "spaces\t",
            "for\u200Bmat",
            "\u00A0",
            "x".repeat(201),
            String.valueOf((char) 0xD800)
        )) {
            rejects(Map.of(field, new String[] { value }), true);
        }
    }

    @Test
    void rejectsExcessSkillsAndProfileEmploymentType() {
        String[] excess = new String[21];
        Arrays.fill(excess, FIRST);
        rejects(Map.of("skills", excess), true);
        rejects(Map.of("employmentType", new String[] { "INTERN" }), false);
    }

    @ParameterizedTest
    @CsvSource(
        {
            "query,Java",
            "limit,20",
            "cursor,signed.cursor",
            "location,Da Nang",
            "experienceBand,ENTRY",
            "employmentType,INTERN",
            "mode,KEYWORD_ONLY",
        }
    )
    void rejectsPollutionForEachSingleValuedParameter(String field, String valid) {
        assertThat(SearchFilters.parse(Map.of(field, new String[] { valid }), true)).isNotNull();
        assertThatThrownBy(() ->
            SearchFilters.parse(Map.of(field, new String[] { valid, valid }), true)
        ).isInstanceOfSatisfying(ApiException.class, failure -> {
            assertThat(failure.code()).isEqualTo(ApiErrorCode.INVALID_VALUE);
            assertThat(failure.fieldErrors())
                .singleElement()
                .satisfies(error -> assertThat(error.field()).isEqualTo(field));
        });
    }

    @Test
    void rejectsBlankSkillAndCursorWithTheirContractErrors() {
        rejects(Map.of("skills", new String[] { "" }), true);
        assertThatThrownBy(() ->
            SearchFilters.parse(Map.of("cursor", new String[] { "" }), true)
        ).isInstanceOfSatisfying(ApiException.class, failure ->
            assertThat(failure.code()).isEqualTo(ApiErrorCode.INVALID_CURSOR)
        );
    }

    @Test
    void foldsUnicodeSpacesBeforeTrimmingQueryAndLocation() {
        var unicode = SearchFilters.parse(
            Map.of(
                "query",
                new String[] { "\u00A0Spring\u202FBoot\u00A0" },
                "location",
                new String[] { "\u202FDa\u00A0Nang\u202F" }
            ),
            true
        );
        var ascii = SearchFilters.parse(
            Map.of("query", new String[] { "Spring Boot" }, "location", new String[] { "Da Nang" }),
            true
        );
        assertThat(unicode.query()).isEqualTo(ascii.query());
        assertThat(unicode.location()).isEqualTo(ascii.location());
        assertThat(unicode.filtersHash()).isEqualTo(ascii.filtersHash());
    }

    @Test
    void normalizesFilterHashAndTreatsWildcardsLiterally() {
        var filters = SearchFilters.parse(
            Map.of("query", new String[] { " Cafe\u0301 " }, "skills", new String[] { LAST, FIRST, LAST }),
            true
        );
        var reordered = SearchFilters.parse(
            Map.of(
                "query",
                new String[] { "Caf\u00E9" },
                "skills",
                new String[] { FIRST, LAST },
                "limit",
                new String[] { "2" }
            ),
            true
        );
        assertThat(filters.query()).isEqualTo("Caf\u00E9");
        assertThat(filters.skills()).containsExactly(UUID.fromString(FIRST), UUID.fromString(LAST));
        assertThat(filters.filtersHash()).isEqualTo(reordered.filtersHash());
        assertThat(SearchFilters.likeSubstring("a%b_c\\d")).isEqualTo("%a\\%b\\_c\\\\d%");
    }

    @Test
    void responseStatesKeywordFallbackOnlyWhenRequestedModeNeedsIt() {
        var only = SearchFilters.parse(Map.of("mode", new String[] { "KEYWORD_ONLY" }), true);
        var semantic = SearchFilters.parse(Map.of("mode", new String[] { "SEMANTIC_ONLY" }), true);
        var defaults = SearchFilters.parse(Map.of(), true);
        var response = KeywordSearchResponse.from(only, List.of(), null);
        assertThat(response.retrievalMode()).isEqualTo("KEYWORD_ONLY");
        assertThat(response.degraded()).isFalse();
        assertThat(response.degradedReason()).isNull();
        assertThat(response.scoringVersion()).isEqualTo("keyword-fts-1");
        assertThat(response.modelVersion()).isNull();
        assertThat(only.filtersHash()).isNotEqualTo(defaults.filtersHash());
        for (var filters : List.of(defaults, semantic)) {
            var fallback = KeywordSearchResponse.from(filters, List.of(), null);
            assertThat(fallback.retrievalMode()).isEqualTo("KEYWORD_FALLBACK");
            assertThat(fallback.degraded()).isTrue();
            assertThat(fallback.degradedReason()).isEqualTo("SEMANTIC_UNAVAILABLE");
            assertThat(fallback.page().limit()).isEqualTo(20);
        }
    }

    private static void rejects(Map<String, String[]> params, boolean jobs) {
        assertThatThrownBy(() -> SearchFilters.parse(params, jobs)).isInstanceOfSatisfying(
            ApiException.class,
            failure -> assertThat(failure.code()).isEqualTo(ApiErrorCode.INVALID_VALUE)
        );
    }
}
