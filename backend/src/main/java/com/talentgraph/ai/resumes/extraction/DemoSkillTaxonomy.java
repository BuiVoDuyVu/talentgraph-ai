package com.talentgraph.ai.resumes.extraction;

import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
final class DemoSkillTaxonomy implements SkillTaxonomyLookup {

    private static final String VERSION = "demo-1";
    private static final Map<String, Integer> TERMS = Map.of(
        "spring framework",
        1,
        "spring boot",
        2,
        "springboot",
        2,
        "java",
        3,
        "javascript",
        4,
        "js",
        4,
        "postgresql",
        5,
        "postgres",
        5,
        "sql",
        6
    );

    @Override
    public String version() {
        return VERSION;
    }

    @Override
    public Mapping lookup(String term) {
        Integer id = TERMS.get(SkillTaxonomyLookup.normalize(term));
        return id == null
            ? new Mapping(null, VERSION, "UNMAPPED")
            : new Mapping(new UUID(0, id), VERSION, "MAPPED");
    }
}
