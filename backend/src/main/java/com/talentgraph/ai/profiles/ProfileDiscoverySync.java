package com.talentgraph.ai.profiles;

import com.talentgraph.ai.discovery.DiscoveryProjectionPort;
import com.talentgraph.ai.discovery.DiscoveryProjectionPort.SkillTriple;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Synchronizes Discovery while the owning mutation holds the profile lock. */
@Service
class ProfileDiscoverySync {

    private record ProfileFields(long revision, String headline, String location, String band) {}

    private final JdbcTemplate db;
    private final DiscoveryProjectionPort discovery;
    private final ProfileProjectionReader profiles;

    ProfileDiscoverySync(
        @Lazy JdbcTemplate db,
        DiscoveryProjectionPort discovery,
        ProfileProjectionReader profiles
    ) {
        this.db = db;
        this.discovery = discovery;
        this.profiles = profiles;
    }

    void upsert(UUID profileId, long revision, String headline, String location, String band) {
        List<SkillTriple> skills = profiles
            .loadSupportedSkillsByProfile(List.of(profileId))
            .getOrDefault(profileId, List.of())
            .stream()
            .map(skill -> new SkillTriple(skill.taxonomyVersion(), skill.canonicalSkillId(), skill.value()))
            .toList();
        discovery.upsertProfileProjection(profileId, revision, headline, location, band, skills);
    }

    void refreshAfterResumeDeletion(UUID profileId) {
        var eligible = db.query(
            """
            SELECT revision, headline, location, experience_band
            FROM profile
            WHERE id = ? AND revoked_at IS NULL AND discovery_opt_in = TRUE
              AND synthetic_fixture = TRUE AND fixture_provenance_hash IS NOT NULL
            """,
            (rs, row) -> new ProfileFields(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)),
            profileId
        );
        if (eligible.isEmpty()) {
            invalidate(profileId);
            return;
        }
        var fields = eligible.getFirst();
        upsert(profileId, fields.revision(), fields.headline(), fields.location(), fields.band());
    }

    void invalidate(UUID profileId) {
        discovery.invalidateProfileProjection(profileId);
    }
}
