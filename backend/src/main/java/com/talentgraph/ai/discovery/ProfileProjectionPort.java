package com.talentgraph.ai.discovery;

import static com.talentgraph.ai.shared.api.ApiErrorCode.NOT_FOUND;
import static com.talentgraph.ai.shared.api.ContractValidation.isCanonicalTaxonomyVersion;

import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds privacy-filtered, owner-confirmed eligible synthetic profile projections via shared SPI.
 */
@Service
public class ProfileProjectionPort implements ProfileProjectionReader {

    private static final String REDACTED_HEADLINE = "Candidate profile";

    private record ProfileSummaryRow(
        UUID profileId,
        String headline,
        String location,
        String experienceBand
    ) {}

    private final JdbcTemplate db;

    public ProfileProjectionPort(@Lazy JdbcTemplate db) {
        this.db = db;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public ProfileProjection requireEligibleProjection(UUID profileId) {
        var rows = db.query(
            """
            SELECT p.id, p.headline, p.location, p.experience_band
            FROM profile p
            JOIN account a ON a.id = p.account_id
            WHERE p.id = ?
              AND p.revoked_at IS NULL
              AND p.synthetic_fixture = TRUE
              AND p.fixture_provenance_hash IS NOT NULL
              AND p.discovery_opt_in = TRUE
              AND a.enabled = TRUE
              AND a.role = 'CANDIDATE'
            """,
            (rs, i) ->
                new ProfileSummaryRow(
                    rs.getObject("id", UUID.class),
                    rs.getString("headline"),
                    rs.getString("location"),
                    rs.getString("experience_band")
                ),
            profileId
        );
        if (rows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        ProfileSummaryRow row = rows.getFirst();
        var skillsByProfile = loadSupportedSkillsByProfile(List.of(row.profileId()));
        return sanitizeProjection(
            row.profileId(),
            row.headline(),
            row.location(),
            row.experienceBand(),
            skillsByProfile.getOrDefault(row.profileId(), List.of())
        );
    }

    public static ProfileProjection sanitizeProjection(
        UUID profileId,
        String headline,
        String location,
        String experienceBand,
        List<ProjectedSkill> rawSkills
    ) {
        var skills = rawSkills
            .stream()
            .map(ProfileProjectionPort::sanitizeSkill)
            .filter(Objects::nonNull)
            .toList();
        // Keep required wire text intact without indexing a fallback headline that the owner never authored.
        return new ProfileProjection(
            profileId,
            Objects.requireNonNullElse(ProjectionText.searchable(headline), REDACTED_HEADLINE),
            ProjectionText.searchable(location),
            experienceBand,
            skills
        );
    }

    private static ProjectedSkill sanitizeSkill(ProjectedSkill skill) {
        if (
            skill.canonicalSkillId() == null || !isCanonicalTaxonomyVersion(skill.taxonomyVersion())
        ) return null;
        String value = ProjectionText.searchable(skill.value());
        return value == null
            ? null
            : new ProjectedSkill(skill.canonicalSkillId(), skill.taxonomyVersion(), value);
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Map<UUID, List<ProjectedSkill>> loadSupportedSkillsByProfile(List<UUID> profileIds) {
        if (profileIds == null || profileIds.isEmpty()) {
            return Map.of();
        }
        String arrayLiteral =
            "{" + profileIds.stream().map(UUID::toString).collect(Collectors.joining(",")) + "}";
        Map<UUID, List<ProjectedSkill>> grouped = new HashMap<>();
        db.query(
            """
            SELECT profile_id, canonical_skill_id, taxonomy_version, value
            FROM profile_fact
            WHERE profile_id = ANY(?::uuid[])
              AND fact_type = 'SKILL'
              AND assertion_status = 'SUPPORTED'
              AND canonical_skill_id IS NOT NULL
              AND taxonomy_version IS NOT NULL
            ORDER BY profile_id ASC, canonical_skill_id ASC, taxonomy_version ASC
            """,
            rs -> {
                UUID pid = rs.getObject("profile_id", UUID.class);
                grouped
                    .computeIfAbsent(pid, k -> new ArrayList<>())
                    .add(
                        new ProjectedSkill(
                            rs.getObject("canonical_skill_id", UUID.class),
                            rs.getString("taxonomy_version"),
                            rs.getString("value")
                        )
                    );
            },
            arrayLiteral
        );
        return grouped;
    }
}
