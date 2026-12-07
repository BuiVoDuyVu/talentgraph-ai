package com.talentgraph.ai.resumes.extraction;

import java.text.Normalizer;
import java.util.Locale;
import java.util.UUID;

interface SkillTaxonomyLookup {
    record Mapping(UUID canonicalSkillId, String taxonomyVersion, String ambiguityStatus) {}

    String version();

    Mapping lookup(String term);

    static String normalize(String term) {
        return Normalizer.normalize(term, Normalizer.Form.NFC)
            .toLowerCase(Locale.ROOT)
            .replaceAll("(?U)\\s+", " ")
            .strip();
    }
}
