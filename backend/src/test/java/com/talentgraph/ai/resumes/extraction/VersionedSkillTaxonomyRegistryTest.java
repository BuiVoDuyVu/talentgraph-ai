package com.talentgraph.ai.resumes.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class VersionedSkillTaxonomyRegistryTest {

    private static final VersionedSkillTaxonomyRegistry MVP = registry("mvp-1");
    private static final UUID JAVA_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");

    @ParameterizedTest
    @CsvSource(
        {
            "springboot,Spring Boot",
            "spring-boot,Spring Boot",
            "postgres,PostgreSQL",
            "psql,PostgreSQL",
            "js,JavaScript",
            "k8s,Kubernetes",
            "Golang,Go",
            "ts,TypeScript",
            "HTML5,HTML",
            "REST APIs,REST API",
            "SPRING   Framework,Spring Framework",
            "C++,C++",
            "C#,C#",
            "Node.js,Node.js",
            "Next.js,Next.js",
            "CI/CD,CI/CD",
            ".NET,.NET",
        }
    )
    void mapsWholeNamesAndAliasesToCanonicalLabels(String term, String label) {
        var mapping = MVP.lookup(term);
        assertThat(mapping.displayName()).isEqualTo(label);
        assertThat(mapping.taxonomyVersion()).isEqualTo("mvp-1");
        assertThat(mapping.ambiguityStatus()).isEqualTo("MAPPED");
        assertThat(mapping.canonicalSkillId()).isNotNull().isEqualTo(MVP.lookup(label).canonicalSkillId());
    }

    @Test
    void normalizesCanonicalUnicodeCaseAndSpaceDeterministically() {
        assertThat(SkillTaxonomyLookup.normalize("  SPRING\u00a0   FrameWORK  ")).isEqualTo(
            "spring framework"
        );
        assertThat(SkillTaxonomyLookup.normalize("Cafe\u0301")).isEqualTo(
            SkillTaxonomyLookup.normalize("Café")
        );
        String lowered = SkillTaxonomyLookup.normalize("\u0130");
        assertThat(lowered).isEqualTo("i\u0307").isEqualTo(SkillTaxonomyLookup.normalize(lowered));
    }

    @Test
    void preservesDistinctIdsAcrossVersionsAndPunctuation() {
        var demo = registry("demo-1");
        var labels = java.util.List.of(
            "Spring Framework",
            "Spring Boot",
            "Java",
            "JavaScript",
            "PostgreSQL",
            "SQL"
        );
        assertThat(
            labels
                .stream()
                .map(label -> MVP.lookup(label).canonicalSkillId())
                .distinct()
                .count()
        ).isEqualTo(6);
        for (String label : labels) {
            assertThat(demo.lookup(label).canonicalSkillId()).isEqualTo(MVP.lookup(label).canonicalSkillId());
        }
        assertThat(MVP.lookup("C++").canonicalSkillId()).isNotEqualTo(MVP.lookup("C#").canonicalSkillId());
        assertThat(MVP.lookup("C").ambiguityStatus()).isEqualTo("UNMAPPED");
        assertThat(demo.lookup("SQL").ambiguityStatus()).isEqualTo("MAPPED");
    }

    @Test
    void reportsAmbiguityWithoutInventingAnIdentityOrLabel() {
        assertUnresolved(MVP.lookup(" SpRiNg "), "AMBIGUOUS");
        assertThat(registry("demo-1").lookup("Spring").ambiguityStatus()).isEqualTo("UNMAPPED");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
        strings = {
            "unknown",
            "Java_Legacy",
            "PostgreSQL-like",
            "unskilled Java",
            "C++++",
            " ",
            "\u00a0",
            "Ja\nva",
            "Ja\u200Bva",
            "Ja\uD800va",
            "Ja\u2588va",
        }
    )
    void leavesUnsafeAndUnsupportedWholeTermsUnmapped(String term) {
        assertUnresolved(MVP.lookup(term), "UNMAPPED");
    }

    @Test
    void declinesOverlongTermsAndSupportsExplicitLocalVersionSelection() {
        assertUnresolved(MVP.lookup("x".repeat(201)), "UNMAPPED");
        assertThat(MVP.findVersion("demo-1")).hasValueSatisfying(demo ->
            assertThat(demo.version()).isEqualTo("demo-1")
        );
        assertThat(MVP.findVersion("../demo-1")).isEmpty();
        assertThat(MVP.findVersion(null)).isEmpty();
    }

    @Test
    void requiresExactNonblankTaxonomyVersionCompatibility() {
        assertThat(SkillTaxonomyLookup.areCompatible("mvp-1", "mvp-1")).isTrue();
        assertThat(SkillTaxonomyLookup.areCompatible("demo-1", "mvp-1")).isFalse();
        assertThat(SkillTaxonomyLookup.areCompatible("", "")).isFalse();
        assertThat(SkillTaxonomyLookup.areCompatible("\u00a0", "\u00a0")).isFalse();
        assertThat(SkillTaxonomyLookup.areCompatible(null, null)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = { " mvp-1", "mvp-1 ", "\u00a0mvp-1", "mvp-1\n", "mvp-1\u200B", "mvp-1\uD800" })
    void rejectsIdenticalButUnsafeTaxonomyVersions(String version) {
        assertThat(SkillTaxonomyLookup.areCompatible(version, version)).isFalse();
    }

    @Test
    void rejectsIdenticalButOverlongTaxonomyVersions() {
        String version = "v".repeat(201);
        assertThat(SkillTaxonomyLookup.areCompatible(version, version)).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { "UNKNOWN", "mapped" })
    void rejectsInvalidMappingStatuses(String status) {
        assertInvalidMapping(null, null, "mvp-1", status);
    }

    @Test
    void requiresSafeVersionAndCompleteMappedIdentity() {
        assertInvalidMapping(JAVA_ID, "Java", " mvp-1", "MAPPED");
        assertInvalidMapping(null, "Java", "mvp-1", "MAPPED");
        assertInvalidMapping(JAVA_ID, null, "mvp-1", "MAPPED");
        assertInvalidMapping(JAVA_ID, "Java ", "mvp-1", "MAPPED");
    }

    @ParameterizedTest
    @ValueSource(strings = { "AMBIGUOUS", "UNMAPPED" })
    void rejectsIdentityOrLabelOnUnresolvedMappings(String status) {
        assertInvalidMapping(JAVA_ID, null, "mvp-1", status);
        assertInvalidMapping(null, "Java", "mvp-1", status);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", " ", " mvp-1", "mvp-1 ", "../mvp-1", "MVP-1", "mvp-1/other" })
    void rejectsMalformedConfigurationOnBinding(String version) {
        Binder binder = new Binder(
            new MapConfigurationPropertySource(Map.of("app.taxonomy.active-version", version))
        );
        assertThatThrownBy(() -> binder.bind("app.taxonomy", SkillTaxonomyProperties.class)).isInstanceOf(
            BindException.class
        );
    }

    @Test
    void rejectsSyntacticallyValidButUnavailableVersion() {
        assertThatThrownBy(() -> registry("missing-1"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Active skill taxonomy version is not available");
    }

    private static VersionedSkillTaxonomyRegistry registry(String version) {
        return new VersionedSkillTaxonomyRegistry(new SkillTaxonomyProperties(version));
    }

    private static void assertUnresolved(SkillTaxonomyLookup.Mapping mapping, String status) {
        assertThat(mapping.ambiguityStatus()).isEqualTo(status);
        assertThat(mapping.taxonomyVersion()).isEqualTo("mvp-1");
        assertThat(mapping.canonicalSkillId()).isNull();
        assertThat(mapping.displayName()).isNull();
    }

    private static void assertInvalidMapping(UUID id, String label, String version, String status) {
        assertThatThrownBy(() -> new SkillTaxonomyLookup.Mapping(id, label, version, status)).isInstanceOf(
            IllegalArgumentException.class
        );
    }
}
