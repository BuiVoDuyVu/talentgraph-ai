package com.talentgraph.ai.resumes.extraction;

import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.taxonomy")
record SkillTaxonomyProperties(@DefaultValue("mvp-1") String activeVersion) {
    private static final Pattern VERSION = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");

    SkillTaxonomyProperties {
        if (activeVersion == null || !VERSION.matcher(activeVersion).matches()) {
            throw new IllegalArgumentException("Invalid active skill taxonomy version");
        }
    }
}
