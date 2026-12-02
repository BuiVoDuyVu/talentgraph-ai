package com.talentgraph.ai.shared.ports;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Shared SPI and DTOs for privacy-filtered, owner-confirmed eligible synthetic profile projections.
 */
public interface ProfileProjectionReader {
    record ProjectedSkill(
            UUID canonicalSkillId,
            String taxonomyVersion,
            String value) {}

    record ProfileProjection(
            UUID profileId,
            String headline,
            String location,
            String experienceBand,
            List<ProjectedSkill> skills) {}

    ProfileProjection requireEligibleProjection(UUID profileId);

    Map<UUID, List<ProjectedSkill>> loadSupportedSkillsByProfile(List<UUID> profileIds);
}
