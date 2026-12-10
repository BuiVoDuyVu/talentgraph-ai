package com.talentgraph.ai.resumes.extraction;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
final class VersionedSkillTaxonomyRegistry implements SkillTaxonomyLookup {

    private static final Map<String, String> ASSETS = Map.of(
        "demo-1",
        "taxonomy/demo-1.json",
        "mvp-1",
        "taxonomy/mvp-1.json"
    );

    private final Map<String, SkillTaxonomyLookup> versions;
    private final SkillTaxonomyLookup active;

    VersionedSkillTaxonomyRegistry(SkillTaxonomyProperties properties) {
        Map<String, SkillTaxonomyLookup> loaded = new HashMap<>();
        ASSETS.forEach((version, path) -> loaded.put(version, load(version, path)));
        versions = Map.copyOf(loaded);
        active = findVersion(properties.activeVersion()).orElseThrow(() ->
            new IllegalArgumentException("Active skill taxonomy version is not available")
        );
    }

    private static SkillTaxonomyLookup load(String version, String path) {
        try (var input = new ClassPathResource(path).getInputStream()) {
            return SkillTaxonomyAssetLoader.load(version, input);
        } catch (IOException | IllegalArgumentException failure) {
            // Keep unvalidated JSON content outside startup diagnostics.
            throw new IllegalStateException(
                "Invalid or unavailable checked-in skill taxonomy asset: " + version
            );
        }
    }

    Optional<SkillTaxonomyLookup> findVersion(String version) {
        return version == null ? Optional.empty() : Optional.ofNullable(versions.get(version));
    }

    @Override
    public String version() {
        return active.version();
    }

    @Override
    public Mapping lookup(String term) {
        return active.lookup(term);
    }
}
