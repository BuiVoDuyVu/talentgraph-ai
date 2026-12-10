package com.talentgraph.ai.resumes.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.core.JsonProcessingException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SkillTaxonomyAssetLoaderTest {

    private static final String ENTRY = """
        {"canonicalSkillId":"00000000-0000-0000-0000-000000000001","displayName":"Café","aliases":["café"]}
        """;

    @Test
    void compilesNfcEquivalentNamesToOneTarget() throws IOException {
        var taxonomy = load(asset(ENTRY));
        assertThat(taxonomy.lookup("Cafe\u0301").displayName()).isEqualTo("Café");
        assertThat(taxonomy.lookup("Cafe\u0301").canonicalSkillId()).isEqualTo(
            taxonomy.lookup("Café").canonicalSkillId()
        );
    }

    @Test
    void rejectsDuplicateKeysAndTrailingTokens() {
        String valid = asset(ENTRY);
        assertThatThrownBy(() ->
            load(valid.replaceFirst("\\{", "{\"taxonomyVersion\":\"demo-1\","))
        ).isInstanceOf(JsonProcessingException.class);
        assertThatThrownBy(() ->
            load(asset(ENTRY.replaceFirst("\\{", "{\"displayName\":\"SQL\",")))
        ).isInstanceOf(JsonProcessingException.class);
        assertThatThrownBy(() -> load(valid + "{}")).isInstanceOf(JsonProcessingException.class);
    }

    @Test
    void rejectsUnknownOrMissingRequiredFieldsAndMismatch() {
        String valid = asset(ENTRY);
        assertInvalid(valid.replaceFirst("\\{", "{\"unexpected\":true,"), "Invalid skill taxonomy fields");
        assertInvalid(
            asset(ENTRY.replaceFirst("\\{", "{\"unexpected\":true,")),
            "Invalid skill taxonomy fields"
        );
        assertInvalid(asset(ENTRY.replace(",\"aliases\":[\"café\"]", "")), "Invalid skill taxonomy fields");
        assertInvalid(valid.replace("demo-1", "mvp-1"), "Skill taxonomy version does not match asset");
    }

    @Test
    void rejectsDuplicateIdsAndMalformedShortOrNonStringIds() {
        assertInvalid(asset(ENTRY + "," + ENTRY), "Duplicate canonical skill UUID");
        assertInvalid(
            asset(ENTRY.replace("00000000-0000-0000-0000-000000000001", "0-0-0-0-1")),
            "Invalid canonical skill UUID"
        );
        assertInvalid(
            asset(ENTRY.replace("\"00000000-0000-0000-0000-000000000001\"", "1")),
            "Expected a skill taxonomy string"
        );
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "",
            " ",
            " café",
            "café ",
            "\\u00a0café",
            "caf\\u0009é",
            "caf\\u200bé",
            "caf\\ud800é",
            "caf\\u2588é",
        }
    )
    void rejectsBlankUntrimmedOrUnsafeAliases(String alias) {
        assertInvalid(
            asset(ENTRY.replace("[\"café\"]", "[\"" + alias + "\"]")),
            "Invalid skill taxonomy string"
        );
    }

    @Test
    void enforcesCodePointAndArrayBounds() {
        assertInvalid(asset(""), "Invalid skill taxonomy entry count");
        assertInvalid(
            asset(String.join(",", Collections.nCopies(5_001, ENTRY))),
            "Invalid skill taxonomy entry count"
        );
        String aliases = String.join(",", Collections.nCopies(101, "\"café\""));
        assertInvalid(
            asset(ENTRY.replace("[\"café\"]", "[" + aliases + "]")),
            "Invalid skill taxonomy alias count"
        );
        assertInvalid(asset(ENTRY.replace("café", "é".repeat(201))), "Invalid skill taxonomy string");
    }

    @Test
    void rejectsAnOversizedStreamBeforeParsing() {
        var oversized = new ByteArrayInputStream(new byte[4 * 1024 * 1024 + 1]);
        assertThatThrownBy(() -> SkillTaxonomyAssetLoader.load("demo-1", oversized))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Skill taxonomy asset exceeds size limit");
    }

    @Test
    void rejectsNullVersionOrInput() {
        assertThatThrownBy(() -> SkillTaxonomyAssetLoader.load(null, new ByteArrayInputStream(new byte[0])))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Skill taxonomy version and input are required");
        assertThatThrownBy(() -> SkillTaxonomyAssetLoader.load("demo-1", null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Skill taxonomy version and input are required");
    }

    @ParameterizedTest
    @ValueSource(strings = { "[null]", "[123]", "[true]" })
    void rejectsNonTextualAliasEntries(String aliases) {
        assertInvalid(asset(ENTRY.replace("[\"café\"]", aliases)), "Expected a skill taxonomy string");
    }

    @Test
    void rejectsNullAliases() {
        assertInvalid(asset(ENTRY.replace("[\"café\"]", "null")), "Invalid skill taxonomy alias count");
    }

    @ParameterizedTest
    @ValueSource(strings = { "", " \n\t " })
    void rejectsEmptyAndWhitespaceOnlyJson(String json) {
        assertInvalid(json, "Invalid skill taxonomy fields");
    }

    private static String asset(String entries) {
        return "{\"taxonomyVersion\":\"demo-1\",\"entries\":[" + entries + "]}";
    }

    private static CompiledSkillTaxonomy load(String json) throws IOException {
        return SkillTaxonomyAssetLoader.load(
            "demo-1",
            new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))
        );
    }

    private static void assertInvalid(String json, String message) {
        assertThatThrownBy(() -> load(json))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(message);
    }
}
