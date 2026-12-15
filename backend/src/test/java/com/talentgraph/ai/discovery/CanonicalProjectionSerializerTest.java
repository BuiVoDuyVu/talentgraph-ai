package com.talentgraph.ai.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.talentgraph.ai.discovery.DiscoveryProjectionPort.JobRequirementTriple;
import com.talentgraph.ai.discovery.DiscoveryProjectionPort.SkillTriple;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader.ProjectedSkill;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CanonicalProjectionSerializerTest {

    private static final UUID SMALL = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final UUID LARGE = UUID.fromString("f0000000-0000-4000-8000-000000000002");

    @Test
    void profileUsesCanonicalUnicodeNullsAndUnsignedLexicalSkillOrder() throws Exception {
        var later = new SkillTriple("mvp-1", SMALL, "Java");
        var first = new SkillTriple("demo-1", SMALL, "C++");
        var second = new SkillTriple("demo-1", LARGE, "Node.js");
        var profile = CanonicalProjectionSerializer.profile(
            "\r\n \tCafe\u0301  engineer\r \t Remote   work\u0007 \r\n",
            null,
            " MID ",
            List.of(later, second, first)
        );
        String expected =
            "[\"Caf\u00e9 engineer\\nRemote work\",null,\"MID\",[[\"demo-1\",\"" +
            SMALL +
            "\",\"C++\"],[\"demo-1\",\"" +
            LARGE +
            "\",\"Node.js\"],[\"mvp-1\",\"" +
            SMALL +
            "\",\"Java\"]]]";
        assertThat(profile.authorizedText()).isEqualTo(expected);
        assertThat(profile.ftsText()).isEqualTo("Caf\u00e9 engineer\nRemote work\nMID\nC++\nNode.js\nJava");
        assertThat(profile.canonicalSkillIds()).containsExactly(SMALL, LARGE);
        assertThat(profile.contentHash()).isEqualTo(referenceHash(expected));
        assertThat(
            CanonicalProjectionSerializer.profile(
                "Caf\u00e9 engineer\nRemote work",
                null,
                "MID",
                List.of(first, later, second)
            )
        ).isEqualTo(profile);
    }

    @Test
    void jobUsesFullSortedRequirementsButIndexesOnlyHumanReadableFields() throws Exception {
        var required = new JobRequirementTriple("demo-1", SMALL, "REQUIRED");
        var preferred = new JobRequirementTriple("demo-1", LARGE, "PREFERRED");
        var job = CanonicalProjectionSerializer.job(
            "Java  role",
            "Develop\rAPIs",
            null,
            List.of(preferred, required),
            "Ho Chi Minh City",
            "FULL_TIME",
            "ENTRY"
        );
        String expected =
            "[\"Java role\",\"Develop\\nAPIs\",null,[[\"demo-1\",\"" +
            SMALL +
            "\",\"REQUIRED\"],[\"demo-1\",\"" +
            LARGE +
            "\",\"PREFERRED\"]],\"Ho Chi Minh City\",\"FULL_TIME\",\"ENTRY\"]";
        assertThat(job.authorizedText()).isEqualTo(expected);
        assertThat(job.ftsText()).isEqualTo("Java role\nHo Chi Minh City\nDevelop\nAPIs\nFULL_TIME\nENTRY");
        assertThat(job.ftsText()).doesNotContain(
            "REQUIRED",
            "PREFERRED",
            "demo-1",
            SMALL.toString(),
            LARGE.toString()
        );
        assertThat(job.contentHash()).isEqualTo(referenceHash(expected));
    }

    @Test
    void rejectsDuplicateValidSkillIdentitiesForProfilesAndJobs() {
        var skills = List.of(
            new SkillTriple("demo-1", SMALL, "Java"),
            new SkillTriple("demo-1", SMALL, "SQL")
        );
        var requirements = List.of(
            new JobRequirementTriple("demo-1", SMALL, "REQUIRED"),
            new JobRequirementTriple("demo-1", SMALL, "PREFERRED")
        );
        assertThatThrownBy(() -> CanonicalProjectionSerializer.profile("Engineer", null, null, skills))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Duplicate canonical skill identity");
        assertThatThrownBy(() ->
            CanonicalProjectionSerializer.job("Engineer", null, null, requirements, null, null, null)
        )
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Duplicate canonical skill identity");
    }

    @Test
    void contactsInsideProfileTextAreAbsentFromCanonicalTextAndKeywordRankInputs() {
        var skill = new SkillTriple("demo-1", SMALL, "Java social handle: @private_handle");
        var profile = CanonicalProjectionSerializer.profile(
            "Engineer demo@example.invalid linkedin.com/in/private-profile",
            "Remote https://example.invalid/personal-address tel: +84 912 345 678",
            "MID",
            List.of(skill, new SkillTriple("demo@example.invalid", SMALL, "Excluded taxonomy fixture"))
        );
        assertThat(profile.ftsText()).isEqualTo("Engineer\nRemote\nMID\nJava");
        assertThat(profile.authorizedText()).doesNotContain(
            "demo@example.invalid",
            "example.invalid",
            "personal-address",
            "private-profile",
            "private_handle",
            "912",
            "678"
        );
        assertThat(profile).isEqualTo(
            CanonicalProjectionSerializer.profile(
                "Engineer",
                "Remote",
                "MID",
                List.of(new SkillTriple("demo-1", SMALL, "Java"))
            )
        );
    }

    @Test
    void preservesTechnicalVocabularyAndSalaryQuantitiesInKeywordInputs() {
        String tools = "@angular/core @nestjs/common @types/node @tanstack/react-query @aws-sdk/client-s3";
        String technologies =
            "@Transactional @SpringBootApplication @RestController Node.js ASP.NET C# CI/CD HTTP/2";
        String compensation = "Salary +10 000 000 VND\nBonus +500.000";
        var job = CanonicalProjectionSerializer.job(
            tools,
            technologies,
            compensation,
            List.of(),
            null,
            null,
            null
        );
        assertThat(job.ftsText()).isEqualTo(tools + "\n" + technologies + "\n" + compensation);
        assertThat(job.authorizedText()).contains(
            tools,
            technologies,
            "Salary +10 000 000 VND",
            "Bonus +500.000"
        );
    }

    @Test
    void contactOnlyLocationAndSkillsAreAbsentFromBothProjectionShapes() {
        String location = "https://example.invalid/contact";
        String contactOnlySkill = "+84 912 345 678";
        var index = CanonicalProjectionSerializer.profile(
            "Engineer",
            location,
            "MID",
            List.of(
                new SkillTriple("demo-1", SMALL, contactOnlySkill),
                new SkillTriple("demo-1", LARGE, "Node.js")
            )
        );
        assertThat(index.location()).isNull();
        assertThat(index.ftsText()).isEqualTo("Engineer\nMID\nNode.js");
        assertThat(index.authorizedText()).isEqualTo(
            "[\"Engineer\",null,\"MID\",[[\"demo-1\",\"" + LARGE + "\",\"Node.js\"]]]"
        );
        assertThat(index.canonicalSkillIds()).containsExactly(LARGE);

        var wire = ProfileProjectionPort.sanitizeProjection(
            SMALL,
            "Engineer",
            location,
            "MID",
            List.of(
                new ProjectedSkill(SMALL, "demo-1", contactOnlySkill),
                new ProjectedSkill(LARGE, "demo-1", "Node.js")
            )
        );
        assertThat(wire.location()).isNull();
        assertThat(wire.skills()).containsExactly(new ProjectedSkill(LARGE, "demo-1", "Node.js"));
    }

    @Test
    void fallsBackForRedactedRequiredHeadlineWithoutAddingFtsTerms() {
        var index = CanonicalProjectionSerializer.profile("demo@example.invalid", null, null, List.of());
        assertThat(index.authorizedText()).isEqualTo("[null,null,null,[]]");
        assertThat(index.ftsText()).isEmpty();
        assertThat(
            ProfileProjectionPort.sanitizeProjection(
                SMALL,
                "demo@example.invalid",
                null,
                null,
                List.of()
            ).headline()
        ).isEqualTo("Candidate profile");
    }

    @Test
    void discardsMalformedLegacyVersionsWithoutMergingValidSkillIdentities() {
        String legacy = "demo\u200B-1";
        var profile = CanonicalProjectionSerializer.profile(
            "Engineer",
            null,
            null,
            List.of(new SkillTriple(legacy, SMALL, "Legacy value"), new SkillTriple("demo-1", SMALL, "Java"))
        );
        var job = CanonicalProjectionSerializer.job(
            "Engineer",
            null,
            null,
            List.of(
                new JobRequirementTriple(legacy, SMALL, "PREFERRED"),
                new JobRequirementTriple("demo-1", SMALL, "REQUIRED")
            ),
            null,
            null,
            null
        );
        var wire = ProfileProjectionPort.sanitizeProjection(
            SMALL,
            "Engineer",
            null,
            null,
            List.of(
                new ProjectedSkill(SMALL, legacy, "Legacy value"),
                new ProjectedSkill(SMALL, "demo-1", "Java")
            )
        );
        assertThat(profile.ftsText()).isEqualTo("Engineer\nJava");
        assertThat(profile.canonicalSkillIds()).containsExactly(SMALL);
        assertThat(job.authorizedText()).contains("REQUIRED").doesNotContain("PREFERRED");
        assertThat(wire.skills()).containsExactly(new ProjectedSkill(SMALL, "demo-1", "Java"));
    }

    private static String referenceHash(String canonical) throws NoSuchAlgorithmException {
        var sha256 = MessageDigest.getInstance("SHA-256");
        sha256.update(DiscoveryProjectionPort.PROJECTION_VERSION.getBytes(StandardCharsets.UTF_8));
        sha256.update((byte) 0);
        return HexFormat.of().formatHex(sha256.digest(canonical.getBytes(StandardCharsets.UTF_8)));
    }
}
