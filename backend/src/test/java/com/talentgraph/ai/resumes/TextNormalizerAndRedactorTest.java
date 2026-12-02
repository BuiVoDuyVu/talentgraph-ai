package com.talentgraph.ai.resumes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.talentgraph.ai.resumes.parsing.ParserProperties;
import com.talentgraph.ai.resumes.parsing.PiiRedactor;
import com.talentgraph.ai.resumes.parsing.SimHash64;
import com.talentgraph.ai.resumes.parsing.TextNormalizer;
import java.util.List;
import org.junit.jupiter.api.Test;

class TextNormalizerAndRedactorTest {
    private final PiiRedactor redactor = new PiiRedactor();

    @Test
    void normalizesLineEndingsTabsControlsBiDiVietnameseNfcAndSpaces() {
        // Decomposed Vietnamese 'e' + acute + circumflex, CRLF, lone CR, tab, NUL, BiDi RLO U+202E, extra spaces & blank lines.
        String raw = "\r\n  \n  Kinh\tnghie\u0302\u0323m   Java\u0000\u202E \r\n\tBackend   Engineer  \r  \n\n";
        String normalized = TextNormalizer.normalize(raw);
        assertThat(normalized).isEqualTo("Kinh nghiệm Java\nBackend Engineer");
        assertThat(TextNormalizer.countAlnumCodePoints(normalized)).isEqualTo(29);
    }

    @Test
    void preservesExactCodePointOffsetsInTg007WorkedExample() {
        String normalized = TextNormalizer.normalize("🧪 demo@example.invalid uses SQL");
        assertThat(normalized).isEqualTo("🧪 demo@example.invalid uses SQL");

        PiiRedactor.RedactedWindow result = redactor.redactAndWindow(normalized, 8000);
        assertThat(result.mergedMasks()).hasSize(1);
        assertThat(result.mergedMasks().getFirst().startCp()).isEqualTo(2);
        assertThat(result.mergedMasks().getFirst().endCp()).isEqualTo(22);

        // Exact code-point length preserved and "SQL" sits at [28, 31) in BOTH normalized and redacted strings!
        assertThat(TextNormalizer.codePointLength(result.redactedFullText()))
                .isEqualTo(TextNormalizer.codePointLength(normalized));
        assertThat(TextNormalizer.sliceByCodePoints(normalized, 28, 31)).isEqualTo("SQL");
        assertThat(TextNormalizer.sliceByCodePoints(result.redactedFullText(), 28, 31)).isEqualTo("SQL");
        assertThat(result.intersectsMask(28, 31)).isFalse();
        assertThat(result.intersectsMask(20, 25)).isTrue();
    }

    @Test
    void redactsPiiSecretsHandlesUrlsAndPreservesYearsAndLineBreaks() {
        String syntheticSecret = "sk" + "-" + "1234567890abcdef123456";
        String text = TextNormalizer.normalize("""
                Full Name: Synthetic Candidate One
                Address: 123 Example Street, Ho Chi Minh City
                Contact: demo@example.invalid | +84 912 345 678 | https://github.com/synth-dev | @synthdev
                Token: %s
                Experience (2022 - 2025): Built Java 21 Spring Boot APIs with PostgreSQL.
                """.formatted(syntheticSecret));

        PiiRedactor.RedactedWindow res = redactor.redactAndWindow(text, 8000);
        assertThat(res.redactedFullText())
                .doesNotContain("demo@example.invalid")
                .doesNotContain("912 345 678")
                .doesNotContain("github.com/synth-dev")
                .doesNotContain("@synthdev")
                .doesNotContain(syntheticSecret)
                .doesNotContain("123 Example Street")
                .doesNotContain("Synthetic Candidate One")
                .contains("2022 - 2025")
                .contains("Java 21 Spring Boot APIs with PostgreSQL");
        // Line count must stay identical because LF is never masked.
        assertThat(res.redactedFullText().split("\n", -1).length)
                .isEqualTo(text.split("\n", -1).length);
    }

    @Test
    void respectsBoundedWindowWhitespaceBoundaryAndSkipsLeadingPureMaskLine() {
        String text = TextNormalizer.normalize("""
                demo@example.invalid
                Skills: Java Spring Boot PostgreSQL Docker Kubernetes Redis RabbitMQ TypeScript React
                """);
        PiiRedactor.RedactedWindow res = redactor.redactAndWindow(text, 25);
        // Leading line is purely masked email -> baseOffset starts on line 2!
        assertThat(res.baseOffsetCp()).isEqualTo(21);
        assertThat(res.truncated()).isTrue();
        assertThat(res.windowCodePointCount()).isLessThanOrEqualTo(25);
        assertThat(res.windowText()).startsWith("Skills: Java Spring Boot");
        // Does not slice mid-word into "PostgreSQ".
        assertThat(res.windowText()).doesNotEndWith("PostgreS");

        // Extra manifest spans union cleanly with regex detections.
        PiiRedactor.RedactedWindow extra = redactor.redactAndWindow(
                "Alice uses Java", 8000, List.of(new PiiRedactor.MaskSpan(0, 5, "MANIFEST_NAME")));
        assertThat(extra.redactedFullText()).isEqualTo("█████ uses Java");
    }

    @Test
    void computesDeterministicSimHashForExactNearAndDistinctResumes() {
        String base = TextNormalizer.normalize("""
                Software Engineer Intern
                Skills: Java 21, Spring Boot, PostgreSQL, Docker, React, TypeScript, Git, Linux
                Experience: Built REST APIs with Spring Security, Flyway migrations, and PostgreSQL full-text search.
                Projects: Developed TalentGraph synthetic job platform with explainable ranking and unit tests.
                Education: Bachelor of Software Engineering, GPA 3.7, Expected Graduation 2026.
                """);
        String minorEdit = base.replace("GPA 3.7", "GPA 3.8");
        String unrelated = TextNormalizer.normalize("""
                Pastry Chef and Bakery Operations Specialist
                Skills: Sourdough fermentation, laminated dough, French viennoiserie, food safety HACCP
                Experience: Managed artisan oven schedules, flour inventory, and seasonal pastry menus for cafes.
                """);

        long hBase = SimHash64.compute(base);
        long hMinor = SimHash64.compute(minorEdit);
        long hOther = SimHash64.compute(unrelated);

        assertThat(SimHash64.hammingDistance(hBase, SimHash64.compute(base))).isZero();
        assertThat(SimHash64.hammingDistance(hBase, hMinor)).isLessThanOrEqualTo(4);
        assertThat(SimHash64.hammingDistance(hBase, hOther)).isGreaterThan(10);
    }

    @Test
    void validatesParserPropertiesBounds() {
        assertThat(ParserProperties.defaults().ruleVersion()).isEqualTo("stage1-v2.0.0");
        assertThatThrownBy(() -> new ParserProperties(
                0, 20000, 100000, 30000, 64L * 1024 * 1024, 2,
                256, 8L * 1024 * 1024, 32L * 1024 * 1024, 100, 50, 20, 8000, 3, "v1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ParserProperties(
                100, 20000, 100000, 10, 64L * 1024 * 1024, 2,
                256, 8L * 1024 * 1024, 32L * 1024 * 1024, 100, 50, 20, 8000, 3, "v1"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
