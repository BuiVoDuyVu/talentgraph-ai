package com.talentgraph.ai.profiles;

import static com.talentgraph.ai.shared.api.ApiErrorCode.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.identity.AccountModerationPort;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.ports.DiscoveryCacheInvalidationPort;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProfileService {

    public static final Set<String> BANDS = Set.of("ENTRY", "MID", "SENIOR");
    public static final Set<String> FACT_ACTIONS = Set.of("ACCEPT_FROM_CV", "KEEP_INDEPENDENTLY", "MANUAL");
    public static final Set<String> FACT_TYPES = Set.of(
        "SKILL",
        "EXPERIENCE",
        "EDUCATION",
        "PROJECT",
        "CERTIFICATE",
        "LANGUAGE"
    );
    public static final Set<String> ASSERTION_STATUSES = Set.of("SUPPORTED", "CONFIRMED_MISSING");
    private static final Pattern EVIDENCE_POINTER = Pattern.compile(
        "^/suggestions/(0|[1-9][0-9]*)/evidence/(0|[1-9][0-9]*)$"
    );

    public record FactView(
        UUID factId,
        String factType,
        String value,
        String assertionStatus,
        UUID canonicalSkillId,
        String taxonomyVersion,
        String provenanceKind,
        UUID extractionId,
        String evidencePath
    ) {}

    public record ProfileView(
        UUID profileId,
        long revision,
        String headline,
        String location,
        String experienceBand,
        boolean syntheticFixture,
        boolean discoveryOptIn,
        List<FactView> facts
    ) {}

    public record FactResultView(long revision, FactView fact) {}

    public record ProfilePatchCommand(
        long expectedRevision,
        boolean hasHeadline,
        String headline,
        boolean hasLocation,
        String location,
        boolean hasExperienceBand,
        String experienceBand,
        boolean hasDiscoveryOptIn,
        Boolean discoveryOptIn,
        boolean hasSyntheticFixture,
        Boolean syntheticFixture
    ) {}

    public record FactWriteCommand(
        long expectedRevision,
        String action,
        String factType,
        String value,
        String assertionStatus,
        UUID canonicalSkillId,
        String taxonomyVersion,
        UUID extractionId,
        String evidencePath
    ) {}

    private record ProfileRow(
        UUID id,
        UUID accountId,
        String headline,
        String location,
        String experienceBand,
        boolean syntheticFixture,
        String provenanceHash,
        boolean discoveryOptIn,
        long revision,
        boolean revoked
    ) {}

    private final JdbcTemplate db;
    private final AccountModerationPort identityPort;
    private final SyntheticProfileProvenance provenance;
    private final ProfileDiscoverySync discovery;
    private final ObjectMapper json;

    private final DiscoveryCacheInvalidationPort invalidation;

    public ProfileService(
        DiscoveryCacheInvalidationPort invalidation,
        @Lazy JdbcTemplate db,
        AccountModerationPort identityPort,
        SyntheticProfileProvenance provenance,
        ProfileDiscoverySync discovery,
        ObjectMapper json
    ) {
        this.db = db;
        this.invalidation = invalidation;
        this.identityPort = identityPort;
        this.provenance = provenance;
        this.discovery = discovery;
        this.json = json;
    }

    private ProfileRow mapProfile(ResultSet rs, int index) throws SQLException {
        return new ProfileRow(
            rs.getObject("id", UUID.class),
            rs.getObject("account_id", UUID.class),
            rs.getString("headline"),
            rs.getString("location"),
            rs.getString("experience_band"),
            rs.getBoolean("synthetic_fixture"),
            rs.getString("fixture_provenance_hash"),
            rs.getBoolean("discovery_opt_in"),
            rs.getLong("revision"),
            rs.getTimestamp("revoked_at") != null
        );
    }

    private FactView mapFact(ResultSet rs, int index) throws SQLException {
        return new FactView(
            rs.getObject("id", UUID.class),
            rs.getString("fact_type"),
            rs.getString("value"),
            rs.getString("assertion_status"),
            rs.getObject("canonical_skill_id", UUID.class),
            rs.getString("taxonomy_version"),
            rs.getString("provenance_kind"),
            rs.getObject("extraction_id", UUID.class),
            rs.getString("evidence_path")
        );
    }

    private List<FactView> loadFacts(UUID profileId) {
        return db.query(
            """
            SELECT id, fact_type, value, assertion_status, canonical_skill_id,
                   taxonomy_version, provenance_kind, extraction_id, evidence_path
            FROM profile_fact
            WHERE profile_id = ?
            ORDER BY id ASC
            """,
            this::mapFact,
            profileId
        );
    }

    private ProfileView toView(ProfileRow row, List<FactView> facts) {
        return new ProfileView(
            row.id(),
            row.revision(),
            row.headline(),
            row.location(),
            row.experienceBand(),
            row.syntheticFixture(),
            row.discoveryOptIn(),
            facts
        );
    }

    @Transactional
    public ProfileView createProfile(
        AuthenticatedPrincipal principal,
        String headline,
        String location,
        String experienceBand,
        boolean syntheticFixtureDeclaration
    ) {
        // Lock account exclusively then session in TG-005 order to serialize profile creation vs pending purges.
        identityPort.requireLiveUnderLock(principal, true);
        UUID accountId = principal.accountId();
        Integer existingProfiles = db.queryForObject(
            "SELECT count(*) FROM profile WHERE account_id = ?",
            Integer.class,
            accountId
        );
        Integer activeCleanups = db.queryForObject(
            """
            SELECT count(*) FROM cleanup
            WHERE owner_account_id = ? AND target_scope = 'PROFILE' AND state <> 'COMPLETED'
            """,
            Integer.class,
            accountId
        );
        if (
            (existingProfiles != null && existingProfiles > 0) ||
            (activeCleanups != null && activeCleanups > 0)
        ) {
            throw new ApiException(INVALID_STATE, null);
        }
        // Per TG-008: caller declaration alone NEVER sets synthetic_fixture=true or provenance.
        UUID profileId = UUID.randomUUID();
        db.update(
            """
            INSERT INTO profile(id, account_id, headline, location, experience_band,
                                synthetic_fixture, fixture_provenance_hash, discovery_opt_in, revision)
            VALUES (?, ?, ?, ?, ?, FALSE, NULL, FALSE, 0)
            """,
            profileId,
            accountId,
            headline,
            location,
            experienceBand
        );
        return new ProfileView(profileId, 0L, headline, location, experienceBand, false, false, List.of());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ProfileView getProfile(UUID accountId) {
        var rows = db.query(
            """
            SELECT id, account_id, headline, location, experience_band,
                   synthetic_fixture, fixture_provenance_hash, discovery_opt_in, revision, revoked_at
            FROM profile
            WHERE account_id = ? AND revoked_at IS NULL
            """,
            this::mapProfile,
            accountId
        );
        if (rows.isEmpty()) {
            throw new ApiException(INVALID_STATE, null);
        }
        var row = rows.getFirst();
        return toView(row, loadFacts(row.id()));
    }

    @Transactional
    public ProfileView patchProfile(AuthenticatedPrincipal principal, ProfilePatchCommand cmd) {
        identityPort.requireLiveUnderLock(principal, false);
        UUID accountId = principal.accountId();
        var current = lockLiveProfile(accountId);
        if (current.revision() != cmd.expectedRevision()) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        String nextHeadline = cmd.hasHeadline() ? cmd.headline() : current.headline();
        String nextLocation = cmd.hasLocation() ? cmd.location() : current.location();
        String nextBand = cmd.hasExperienceBand() ? cmd.experienceBand() : current.experienceBand();

        boolean clearSynthetic = cmd.hasSyntheticFixture() && Boolean.FALSE.equals(cmd.syntheticFixture());
        boolean verified =
            !clearSynthetic &&
            current.syntheticFixture() &&
            provenance.matches(
                accountId,
                current.id(),
                nextHeadline,
                nextLocation,
                nextBand,
                current.provenanceHash()
            );

        boolean nextSynthetic = verified;
        String nextProvenanceHash = verified ? current.provenanceHash() : null;

        boolean nextOptIn;
        if (cmd.hasDiscoveryOptIn()) {
            if (Boolean.TRUE.equals(cmd.discoveryOptIn())) {
                if (!verified) {
                    throw ApiException.invalidField("discoveryOptIn");
                }
                nextOptIn = true;
            } else {
                nextOptIn = false;
            }
        } else {
            // Any content edit outside verified content clears discovery eligibility atomically.
            nextOptIn = verified && current.discoveryOptIn();
        }

        boolean changed =
            !java.util.Objects.equals(current.headline(), nextHeadline) ||
            !java.util.Objects.equals(current.location(), nextLocation) ||
            !java.util.Objects.equals(current.experienceBand(), nextBand) ||
            current.syntheticFixture() != nextSynthetic ||
            current.discoveryOptIn() != nextOptIn;
        if (!changed) {
            throw new ApiException(INVALID_VALUE, null);
        }

        long nextRevision = current.revision() + 1L;
        int updated = db.update(
            """
            UPDATE profile
            SET headline = ?, location = ?, experience_band = ?,
                synthetic_fixture = ?, fixture_provenance_hash = ?, discovery_opt_in = ?,
                revision = ?, updated_at = clock_timestamp()
            WHERE id = ? AND revision = ?
            """,
            nextHeadline,
            nextLocation,
            nextBand,
            nextSynthetic,
            nextProvenanceHash,
            nextOptIn,
            nextRevision,
            current.id(),
            current.revision()
        );
        if (updated != 1) {
            throw new ApiException(REVISION_CONFLICT, null);
        }

        if (current.discoveryOptIn() && !nextOptIn) invalidation.account(accountId);
        if (nextOptIn) {
            discovery.upsert(current.id(), nextRevision, nextHeadline, nextLocation, nextBand);
        } else {
            discovery.invalidate(current.id());
        }

        return new ProfileView(
            current.id(),
            nextRevision,
            nextHeadline,
            nextLocation,
            nextBand,
            nextSynthetic,
            nextOptIn,
            loadFacts(current.id())
        );
    }

    @Transactional
    public FactResultView createFact(AuthenticatedPrincipal principal, FactWriteCommand cmd) {
        validateFactWrite(cmd);
        identityPort.requireLiveUnderLock(principal, false);
        var profile = lockLiveProfile(principal.accountId());
        if (profile.revision() != cmd.expectedRevision()) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        String provenanceKind = resolveProvenanceKind(profile.id(), cmd);
        UUID factId = UUID.randomUUID();
        UUID extractionId = "EXTRACTION_ACCEPTED".equals(provenanceKind) ? cmd.extractionId() : null;
        String evidencePath = "EXTRACTION_ACCEPTED".equals(provenanceKind) ? cmd.evidencePath() : null;

        try {
            db.update(
                """
                INSERT INTO profile_fact(id, profile_id, extraction_id, fact_type, canonical_skill_id,
                                         taxonomy_version, assertion_status, value, provenance_kind, evidence_path)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                factId,
                profile.id(),
                extractionId,
                cmd.factType(),
                cmd.canonicalSkillId(),
                cmd.taxonomyVersion(),
                cmd.assertionStatus(),
                cmd.value(),
                provenanceKind,
                evidencePath
            );
        } catch (DuplicateKeyException duplicate) {
            throw new ApiException(INTENT_CONFLICT, null);
        }
        long nextRevision = bumpProfileRevision(profile);
        var fact = new FactView(
            factId,
            cmd.factType(),
            cmd.value(),
            cmd.assertionStatus(),
            cmd.canonicalSkillId(),
            cmd.taxonomyVersion(),
            provenanceKind,
            extractionId,
            evidencePath
        );
        return new FactResultView(nextRevision, fact);
    }

    @Transactional
    public FactResultView updateFact(AuthenticatedPrincipal principal, UUID factId, FactWriteCommand cmd) {
        validateFactWrite(cmd);
        identityPort.requireLiveUnderLock(principal, false);
        var profile = lockLiveProfile(principal.accountId());
        // Check target existence before revision/evidence checks (A1) without violating TG-005 lock order.
        var existingCheck = db.queryForList(
            "SELECT id FROM profile_fact WHERE id = ? AND profile_id = ?",
            UUID.class,
            factId,
            profile.id()
        );
        if (existingCheck.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        if (profile.revision() != cmd.expectedRevision()) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        String provenanceKind = resolveProvenanceKind(profile.id(), cmd);
        var lockedFact = db.queryForList(
            "SELECT id FROM profile_fact WHERE id = ? AND profile_id = ? FOR UPDATE",
            UUID.class,
            factId,
            profile.id()
        );
        if (lockedFact.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        UUID extractionId = "EXTRACTION_ACCEPTED".equals(provenanceKind) ? cmd.extractionId() : null;
        String evidencePath = "EXTRACTION_ACCEPTED".equals(provenanceKind) ? cmd.evidencePath() : null;
        try {
            db.update(
                """
                UPDATE profile_fact
                SET fact_type = ?, value = ?, assertion_status = ?,
                    canonical_skill_id = ?, taxonomy_version = ?,
                    provenance_kind = ?, extraction_id = ?, evidence_path = ?,
                    updated_at = clock_timestamp()
                WHERE id = ? AND profile_id = ?
                """,
                cmd.factType(),
                cmd.value(),
                cmd.assertionStatus(),
                cmd.canonicalSkillId(),
                cmd.taxonomyVersion(),
                provenanceKind,
                extractionId,
                evidencePath,
                factId,
                profile.id()
            );
        } catch (DuplicateKeyException duplicate) {
            throw new ApiException(INTENT_CONFLICT, null);
        }
        long nextRevision = bumpProfileRevision(profile);
        var fact = new FactView(
            factId,
            cmd.factType(),
            cmd.value(),
            cmd.assertionStatus(),
            cmd.canonicalSkillId(),
            cmd.taxonomyVersion(),
            provenanceKind,
            extractionId,
            evidencePath
        );
        return new FactResultView(nextRevision, fact);
    }

    @Transactional
    public long deleteFact(AuthenticatedPrincipal principal, UUID factId, long expectedRevision) {
        identityPort.requireLiveUnderLock(principal, false);
        var profile = lockLiveProfile(principal.accountId());
        var existingRows = db.queryForList(
            "SELECT id FROM profile_fact WHERE id = ? AND profile_id = ? FOR UPDATE",
            UUID.class,
            factId,
            profile.id()
        );
        if (existingRows.isEmpty()) {
            throw new ApiException(NOT_FOUND, null);
        }
        if (profile.revision() != expectedRevision) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        db.update("DELETE FROM profile_fact WHERE id = ? AND profile_id = ?", factId, profile.id());
        return bumpProfileRevision(profile);
    }

    private void validateFactWrite(FactWriteCommand cmd) {
        if (!FACT_ACTIONS.contains(cmd.action())) {
            throw ApiException.invalidField("action");
        }
        if (!FACT_TYPES.contains(cmd.factType())) {
            throw ApiException.invalidField("factType");
        }
        if (!ASSERTION_STATUSES.contains(cmd.assertionStatus())) {
            throw ApiException.invalidField("assertionStatus");
        }
        if ("CONFIRMED_MISSING".equals(cmd.assertionStatus()) && !"MANUAL".equals(cmd.action())) {
            throw ApiException.invalidField("assertionStatus");
        }
        if ("SKILL".equals(cmd.factType())) {
            if (cmd.canonicalSkillId() == null) {
                throw ApiException.invalidField("canonicalSkillId");
            }
            if (cmd.taxonomyVersion() == null || cmd.taxonomyVersion().isBlank()) {
                throw ApiException.invalidField("taxonomyVersion");
            }
        } else {
            if (cmd.canonicalSkillId() != null) {
                throw ApiException.invalidField("canonicalSkillId");
            }
            if (cmd.taxonomyVersion() != null) {
                throw ApiException.invalidField("taxonomyVersion");
            }
        }
        if ("ACCEPT_FROM_CV".equals(cmd.action())) {
            if (cmd.extractionId() == null || cmd.evidencePath() == null || cmd.evidencePath().isBlank()) {
                throw new ApiException(INVALID_EVIDENCE, null);
            }
        } else {
            if (cmd.extractionId() != null) {
                throw ApiException.invalidField("extractionId");
            }
            if (cmd.evidencePath() != null) {
                throw ApiException.invalidField("evidencePath");
            }
        }
    }

    private String resolveProvenanceKind(UUID profileId, FactWriteCommand cmd) {
        if (!"ACCEPT_FROM_CV".equals(cmd.action())) {
            return "OWNER_AUTHORED";
        }
        // Discover resume_id first, then lock resume -> processing_job -> extraction in TG-005 canonical order.
        var resumeIds = db.queryForList(
            "SELECT resume_id FROM processing_job WHERE id = ?",
            UUID.class,
            cmd.extractionId()
        );
        if (resumeIds.isEmpty()) {
            throw new ApiException(INVALID_EVIDENCE, null);
        }
        UUID resumeId = resumeIds.getFirst();
        var liveSourceRevs = db.queryForList(
            """
            SELECT source_revision FROM resume
            WHERE id = ? AND profile_id = ? AND revoked_at IS NULL
            FOR SHARE
            """,
            Long.class,
            resumeId,
            profileId
        );
        if (liveSourceRevs.isEmpty()) {
            throw new ApiException(INVALID_EVIDENCE, null);
        }
        long sourceRevision = liveSourceRevs.getFirst();
        var completedJob = db.queryForList(
            """
            SELECT id FROM processing_job
            WHERE id = ? AND resume_id = ? AND state = 'COMPLETED'
            FOR SHARE
            """,
            UUID.class,
            cmd.extractionId(),
            resumeId
        );
        if (completedJob.isEmpty()) {
            throw new ApiException(INVALID_EVIDENCE, null);
        }
        var payloads = db.queryForList(
            """
            SELECT payload_json::text FROM extraction
            WHERE processing_job_id = ? AND source_revision = ?
            FOR SHARE
            """,
            String.class,
            cmd.extractionId(),
            sourceRevision
        );
        if (payloads.isEmpty() || !evidencePathPresent(payloads.getFirst(), cmd.evidencePath())) {
            throw new ApiException(INVALID_EVIDENCE, null);
        }
        return "EXTRACTION_ACCEPTED";
    }

    static boolean evidencePathPresent(ObjectMapper json, String payloadJson, String evidencePath) {
        if (evidencePath == null) {
            return false;
        }
        Matcher matcher = EVIDENCE_POINTER.matcher(evidencePath);
        if (!matcher.matches()) {
            return false;
        }
        int suggestionIdx;
        int evidenceIdx;
        try {
            suggestionIdx = Integer.parseInt(matcher.group(1));
            evidenceIdx = Integer.parseInt(matcher.group(2));
        } catch (NumberFormatException overflow) {
            return false;
        }
        try {
            JsonNode root = json.readTree(payloadJson);
            JsonNode suggestions = root.path("suggestions");
            if (!suggestions.isArray() || suggestionIdx >= suggestions.size()) {
                return false;
            }
            JsonNode evidence = suggestions.get(suggestionIdx).path("evidence");
            if (!evidence.isArray() || evidenceIdx >= evidence.size()) {
                return false;
            }
            JsonNode span = evidence.get(evidenceIdx);
            if (!span.isObject()) {
                return false;
            }
            JsonNode pathNode = span.get("path");
            JsonNode startNode = span.get("start");
            JsonNode endNode = span.get("end");
            if (pathNode == null || !pathNode.isTextual() || pathNode.textValue().isBlank()) {
                return false;
            }
            if (
                startNode == null ||
                !startNode.isIntegralNumber() ||
                !startNode.canConvertToInt() ||
                endNode == null ||
                !endNode.isIntegralNumber() ||
                !endNode.canConvertToInt()
            ) {
                return false;
            }
            int start = startNode.intValue();
            int end = endNode.intValue();
            return start >= 0 && start < end;
        } catch (Exception invalid) {
            return false;
        }
    }

    private boolean evidencePathPresent(String payloadJson, String evidencePath) {
        return evidencePathPresent(json, payloadJson, evidencePath);
    }

    private ProfileRow lockLiveProfile(UUID accountId) {
        var rows = db.query(
            """
            SELECT id, account_id, headline, location, experience_band,
                   synthetic_fixture, fixture_provenance_hash, discovery_opt_in, revision, revoked_at
            FROM profile
            WHERE account_id = ? AND revoked_at IS NULL
            FOR UPDATE
            """,
            this::mapProfile,
            accountId
        );
        if (rows.isEmpty()) {
            throw new ApiException(INVALID_STATE, null);
        }
        return rows.getFirst();
    }

    private long bumpProfileRevision(ProfileRow profile) {
        long nextRevision = profile.revision() + 1L;
        int updated = db.update(
            """
            UPDATE profile
            SET revision = ?, updated_at = clock_timestamp()
            WHERE id = ? AND revision = ?
            """,
            nextRevision,
            profile.id(),
            profile.revision()
        );
        if (updated != 1) {
            throw new ApiException(REVISION_CONFLICT, null);
        }
        if (profile.discoveryOptIn() && profile.syntheticFixture() && profile.provenanceHash() != null) {
            discovery.upsert(
                profile.id(),
                nextRevision,
                profile.headline(),
                profile.location(),
                profile.experienceBand()
            );
        }
        return nextRevision;
    }
}
