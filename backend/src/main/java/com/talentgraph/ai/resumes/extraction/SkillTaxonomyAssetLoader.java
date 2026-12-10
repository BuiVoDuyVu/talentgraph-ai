package com.talentgraph.ai.resumes.extraction;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.talentgraph.ai.resumes.extraction.CompiledSkillTaxonomy.Entry;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

final class SkillTaxonomyAssetLoader {

    private static final Set<String> ASSET_FIELDS = Set.of("taxonomyVersion", "entries");
    private static final Set<String> ENTRY_FIELDS = Set.of("canonicalSkillId", "displayName", "aliases");
    private static final Pattern UUID_FORMAT = Pattern.compile(
        "[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"
    );
    private static final int MAX_ASSET_BYTES = 4 * 1024 * 1024;
    private static final int MAX_ENTRIES = 5_000;
    private static final int MAX_ALIASES = 100;

    private static final JsonMapper MAPPER = JsonMapper.builder()
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .build();

    private SkillTaxonomyAssetLoader() {}

    static CompiledSkillTaxonomy load(String version, InputStream input) throws IOException {
        require(version != null && input != null, "Skill taxonomy version and input are required");
        byte[] raw = input.readNBytes(MAX_ASSET_BYTES + 1);
        require(raw.length <= MAX_ASSET_BYTES, "Skill taxonomy asset exceeds size limit");
        JsonNode asset = MAPPER.readTree(raw);
        requireFields(asset, ASSET_FIELDS);
        require(
            version.equals(text(asset.get("taxonomyVersion"))),
            "Skill taxonomy version does not match asset"
        );
        JsonNode entries = asset.get("entries");
        require(
            entries.isArray() && !entries.isEmpty() && entries.size() <= MAX_ENTRIES,
            "Invalid skill taxonomy entry count"
        );
        List<Entry> parsed = new ArrayList<>(entries.size());
        for (JsonNode node : entries) {
            parsed.add(entry(node));
        }
        return CompiledSkillTaxonomy.compile(version, parsed);
    }

    private static Entry entry(JsonNode node) {
        requireFields(node, ENTRY_FIELDS);
        String id = text(node.get("canonicalSkillId"));
        require(UUID_FORMAT.matcher(id).matches(), "Invalid canonical skill UUID");
        String name = text(node.get("displayName"));
        JsonNode aliases = node.get("aliases");
        require(aliases.isArray() && aliases.size() <= MAX_ALIASES, "Invalid skill taxonomy alias count");
        List<String> terms = new ArrayList<>(aliases.size());
        for (JsonNode alias : aliases) {
            terms.add(text(alias));
        }
        return new Entry(UUID.fromString(id), name, List.copyOf(terms));
    }

    private static void requireFields(JsonNode node, Set<String> fields) {
        require(
            node != null &&
                node.isObject() &&
                node.size() == fields.size() &&
                fields.stream().allMatch(node::has),
            "Invalid skill taxonomy fields"
        );
    }

    private static String text(JsonNode node) {
        require(node.isTextual(), "Expected a skill taxonomy string");
        String value = node.textValue();
        require(SkillTaxonomyLookup.isSafeTrimmedTerm(value), "Invalid skill taxonomy string");
        return value;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
