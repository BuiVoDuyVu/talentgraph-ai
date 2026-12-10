package com.talentgraph.ai.resumes.extraction;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class CompiledSkillTaxonomy implements SkillTaxonomyLookup {

    record Entry(UUID canonicalSkillId, String displayName, List<String> aliases) {}

    private final String version;
    private final Map<String, Mapping> mappings;
    private final Mapping unmapped;

    private CompiledSkillTaxonomy(String version, Map<String, Mapping> mappings) {
        this.version = version;
        this.mappings = Map.copyOf(mappings);
        unmapped = new Mapping(null, null, version, "UNMAPPED");
    }

    static CompiledSkillTaxonomy compile(String version, List<Entry> entries) {
        Map<UUID, String> names = new HashMap<>();
        Map<String, Set<UUID>> targets = new HashMap<>();
        for (Entry entry : entries) {
            UUID id = entry.canonicalSkillId();
            if (names.putIfAbsent(id, entry.displayName()) != null) {
                throw new IllegalArgumentException("Duplicate canonical skill UUID");
            }
            index(targets, entry.displayName(), id);
            entry.aliases().forEach(alias -> index(targets, alias, id));
        }
        Map<String, Mapping> mappings = new HashMap<>();
        targets.forEach((key, ids) -> mappings.put(key, mapping(version, names, ids)));
        return new CompiledSkillTaxonomy(version, mappings);
    }

    private static void index(Map<String, Set<UUID>> targets, String term, UUID id) {
        targets.computeIfAbsent(SkillTaxonomyLookup.normalize(term), key -> new HashSet<>()).add(id);
    }

    private static Mapping mapping(String version, Map<UUID, String> names, Set<UUID> ids) {
        if (ids.size() > 1) {
            return new Mapping(null, null, version, "AMBIGUOUS");
        }
        UUID id = ids.iterator().next();
        return new Mapping(id, names.get(id), version, "MAPPED");
    }

    @Override
    public String version() {
        return version;
    }

    @Override
    public Mapping lookup(String term) {
        if (!SkillTaxonomyLookup.isSafeTerm(term)) {
            return unmapped;
        }
        return mappings.getOrDefault(SkillTaxonomyLookup.normalize(term), unmapped);
    }
}
