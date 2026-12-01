package com.talentgraph.ai.profiles;

import static com.talentgraph.ai.shared.api.ContractValidation.normalizeText;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SyntheticProfileProvenance {
    private static final String RELEASE_VERSION = "tg-synthetic-v1";

    private final byte[] hmacKey;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public SyntheticProfileProvenance(@Lazy JdbcTemplate db, ObjectMapper json, Environment env) {
        this.db = db;
        this.json = json;
        String configured = env.getProperty("app.synthetic.manifest-hmac-key");
        if (configured != null && !configured.isBlank()) {
            this.hmacKey = configured.getBytes(StandardCharsets.UTF_8);
        } else if (env.acceptsProfiles(Profiles.of("local", "test", "postgres-it"))) {
            byte[] ephemeral = new byte[32];
            new SecureRandom().nextBytes(ephemeral);
            this.hmacKey = ephemeral;
        } else {
            throw new IllegalStateException("Missing app.synthetic.manifest-hmac-key in non-local environment");
        }
    }

    public String computeHash(UUID accountId, UUID profileId, String headline,
                              String location, String experienceBand) {
        try {
            byte[] canonical = json.writeValueAsBytes(Arrays.asList(
                    RELEASE_VERSION,
                    accountId.toString(),
                    profileId.toString(),
                    headline,
                    location,
                    experienceBand));
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hmacKey, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(canonical));
        } catch (GeneralSecurityException | com.fasterxml.jackson.core.JsonProcessingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public boolean matches(UUID accountId, UUID profileId, String headline,
                           String location, String experienceBand, String storedHash) {
        if (storedHash == null || storedHash.isBlank()) {
            return false;
        }
        String expected = computeHash(accountId, profileId, headline, location, experienceBand);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.US_ASCII),
                storedHash.getBytes(StandardCharsets.US_ASCII));
    }

    /**
     * Offline / test seeder for operator-verified synthetic profiles. Never exposed over HTTP.
     */
    @Transactional
    public UUID seedVerifiedSyntheticProfile(UUID accountId, String headline,
                                             String location, String experienceBand) {
        String cleanHeadline = normalizeText(headline, "headline", 1, 200);
        String cleanLocation = location == null ? null : normalizeText(location, "location", 1, 200);
        if (experienceBand != null && !ProfileService.BANDS.contains(experienceBand)) {
            throw new IllegalArgumentException("Invalid experienceBand: " + experienceBand);
        }
        var roles = db.queryForList(
                "SELECT role FROM account WHERE id = ? AND enabled = TRUE FOR UPDATE", String.class, accountId);
        if (roles.isEmpty() || !"CANDIDATE".equals(roles.getFirst())) {
            throw new IllegalStateException("Account must be an enabled CANDIDATE to seed a synthetic profile");
        }
        UUID profileId = UUID.randomUUID();
        String hash = computeHash(accountId, profileId, cleanHeadline, cleanLocation, experienceBand);
        db.update("""
                INSERT INTO profile(id, account_id, headline, location, experience_band,
                                    synthetic_fixture, fixture_provenance_hash, discovery_opt_in, revision)
                VALUES (?, ?, ?, ?, ?, TRUE, ?, FALSE, 0)
                """, profileId, accountId, cleanHeadline, cleanLocation, experienceBand, hash);
        return profileId;
    }
}
