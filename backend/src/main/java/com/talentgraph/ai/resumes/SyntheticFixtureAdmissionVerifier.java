package com.talentgraph.ai.resumes;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.health.ReadinessIndicator;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

/**
 * Isolated curator-verified synthetic fixture admission verifier (TG-008).
 * Verifies the pinned manifest bundle digest and every curated fixture file's exact byte size & SHA-256
 * at startup (failing /ready closed if missing, rolled back, or tampered), and optionally loads an
 * external HMAC-signed curator manifest. Never self-signs unverified classpath bytes at runtime.
 */
@Service
public class SyntheticFixtureAdmissionVerifier implements ReadinessIndicator {
    public static final String PINNED_RELEASE_VERSION = "tg-synthetic-fixture-v1";
    public static final String PINNED_BUNDLE_SHA256 =
            "0bfa69bf51e8ef27ea5c39a8eff7a3ae1e1cb1658f18153fdaaa1662bdd57476";

    private static final Set<String> ALLOWED_MEDIA_TYPES = Set.of(
            UploadContentValidator.MEDIA_PDF, UploadContentValidator.MEDIA_DOCX);
    private static final Pattern HEX64 = Pattern.compile("^[0-9a-f]{64}$");

    public record SignedFixtureEntry(
            String releaseVersion,
            String fixtureId,
            String mediaType,
            int byteSize,
            String sha256Hex,
            String macHex) {}

    private final byte[] hmacKey;
    private final ObjectMapper json;
    private final Map<String, SignedFixtureEntry> verifiedCatalog = new ConcurrentHashMap<>();
    private final AtomicBoolean catalogReady = new AtomicBoolean(false);

    public SyntheticFixtureAdmissionVerifier(ObjectMapper json, Environment env) {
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
        String externalManifest = env.getProperty("app.storage.manifest-path");
        if (externalManifest != null && !externalManifest.isBlank()) {
            loadExternalSignedManifest(Path.of(externalManifest));
        } else {
            loadPinnedCuratedBundle();
        }
    }

    @Override
    public String name() {
        return "synthetic_fixture_manifest";
    }

    @Override
    public boolean isReady() {
        return catalogReady.get();
    }

    private void loadPinnedCuratedBundle() {
        try {
            ClassPathResource manifestRes = new ClassPathResource("fixtures/synthetic/manifest.json");
            if (!manifestRes.exists()) {
                catalogReady.set(false);
                return;
            }
            JsonNode root;
            try (InputStream in = manifestRes.getInputStream()) {
                root = json.readTree(in);
            }
            if (!root.isObject()
                    || !PINNED_RELEASE_VERSION.equals(root.path("releaseVersion").textValue())
                    || !HEX64.matcher(root.path("bundleSha256").asText("")).matches()
                    || !root.path("entries").isArray()
                    || root.path("entries").isEmpty()) {
                catalogReady.set(false);
                return;
            }

            List<Map<String, Object>> canonicalList = new ArrayList<>();
            List<SignedFixtureEntry> verifiedEntries = new ArrayList<>();
            for (JsonNode item : root.path("entries")) {
                String relVer = item.path("releaseVersion").textValue();
                String fixtureId = item.path("fixtureId").textValue();
                String resourceName = item.path("resourceName").textValue();
                String mediaType = item.path("mediaType").textValue();
                int byteSize = item.path("byteSize").asInt(-1);
                String declaredSha = item.path("sha256Hex").textValue();

                if (!PINNED_RELEASE_VERSION.equals(relVer)
                        || fixtureId == null || fixtureId.isBlank()
                        || resourceName == null || resourceName.isBlank()
                        || resourceName.contains("..") || resourceName.contains("/") || resourceName.contains("\\")
                        || !ALLOWED_MEDIA_TYPES.contains(mediaType)
                        || byteSize < 1 || byteSize > StorageProperties.ABSOLUTE_MAX_BYTES
                        || declaredSha == null || !HEX64.matcher(declaredSha).matches()) {
                    catalogReady.set(false);
                    return;
                }

                // Verify actual fixture bytes match the pinned manifest length & SHA-256 in constant time.
                ClassPathResource fixtureRes = new ClassPathResource("fixtures/synthetic/" + resourceName);
                if (!fixtureRes.exists()) {
                    catalogReady.set(false);
                    return;
                }
                byte[] bytes;
                try (InputStream fis = fixtureRes.getInputStream()) {
                    bytes = fis.readAllBytes();
                }
                String actualSha = sha256Hex(bytes);
                if (bytes.length != byteSize || !MessageDigest.isEqual(
                        declaredSha.getBytes(StandardCharsets.US_ASCII),
                        actualSha.getBytes(StandardCharsets.US_ASCII))) {
                    catalogReady.set(false);
                    return;
                }

                Map<String, Object> canonicalObj = new LinkedHashMap<>();
                canonicalObj.put("releaseVersion", relVer);
                canonicalObj.put("fixtureId", fixtureId);
                canonicalObj.put("resourceName", resourceName);
                canonicalObj.put("mediaType", mediaType);
                canonicalObj.put("byteSize", byteSize);
                canonicalObj.put("sha256Hex", declaredSha);
                canonicalList.add(canonicalObj);

                verifiedEntries.add(signEntry(relVer, fixtureId, mediaType, byteSize, declaredSha));
            }

            // Verify canonical manifest entries digest against both manifest.bundleSha256 and PINNED_BUNDLE_SHA256!
            String computedBundle = sha256Hex(json.writeValueAsBytes(canonicalList));
            String declaredBundle = root.path("bundleSha256").textValue();
            if (!MessageDigest.isEqual(computedBundle.getBytes(StandardCharsets.US_ASCII),
                    declaredBundle.getBytes(StandardCharsets.US_ASCII))
                    || !MessageDigest.isEqual(computedBundle.getBytes(StandardCharsets.US_ASCII),
                    PINNED_BUNDLE_SHA256.getBytes(StandardCharsets.US_ASCII))) {
                catalogReady.set(false);
                return;
            }

            for (SignedFixtureEntry entry : verifiedEntries) {
                if (!registerVerifiedEntry(entry)) {
                    verifiedCatalog.clear();
                    catalogReady.set(false);
                    return;
                }
            }
            catalogReady.set(!verifiedCatalog.isEmpty());
        } catch (IOException | RuntimeException failure) {
            verifiedCatalog.clear();
            catalogReady.set(false);
        }
    }

    private void loadExternalSignedManifest(Path manifestPath) {
        try {
            if (!Files.isRegularFile(manifestPath)) {
                catalogReady.set(false);
                return;
            }
            JsonNode root = json.readTree(Files.readString(manifestPath, StandardCharsets.UTF_8));
            if (!root.isObject() || !PINNED_RELEASE_VERSION.equals(root.path("releaseVersion").textValue())
                    || !root.path("entries").isArray() || root.path("entries").isEmpty()) {
                catalogReady.set(false);
                return;
            }
            for (JsonNode item : root.path("entries")) {
                SignedFixtureEntry entry = new SignedFixtureEntry(
                        item.path("releaseVersion").textValue(),
                        item.path("fixtureId").textValue(),
                        item.path("mediaType").textValue(),
                        item.path("byteSize").asInt(-1),
                        item.path("sha256Hex").textValue(),
                        item.path("macHex").textValue());
                if (!registerVerifiedEntry(entry)) {
                    verifiedCatalog.clear();
                    catalogReady.set(false);
                    return;
                }
            }
            catalogReady.set(!verifiedCatalog.isEmpty());
        } catch (IOException | RuntimeException failure) {
            verifiedCatalog.clear();
            catalogReady.set(false);
        }
    }

    /**
     * Operator/curator signing helper (never exposed over HTTP).
     */
    public SignedFixtureEntry signEntry(String releaseVersion, String fixtureId, String mediaType,
                                        int byteSize, String sha256Hex) {
        String mac = computeMac(releaseVersion, fixtureId, mediaType, byteSize, sha256Hex);
        return new SignedFixtureEntry(releaseVersion, fixtureId, mediaType, byteSize, sha256Hex, mac);
    }

    /**
     * Validates a signed fixture manifest entry against pinned release version, allowed media types,
     * byte bounds, hex SHA-256 format, and HMAC key before admitting it to the verified catalog.
     */
    public boolean registerVerifiedEntry(SignedFixtureEntry entry) {
        if (entry == null
                || !PINNED_RELEASE_VERSION.equals(entry.releaseVersion())
                || entry.fixtureId() == null || entry.fixtureId().isBlank()
                || entry.mediaType() == null || !ALLOWED_MEDIA_TYPES.contains(entry.mediaType())
                || entry.byteSize() < 1 || entry.byteSize() > StorageProperties.ABSOLUTE_MAX_BYTES
                || entry.sha256Hex() == null || !HEX64.matcher(entry.sha256Hex()).matches()
                || entry.macHex() == null || !HEX64.matcher(entry.macHex()).matches()) {
            return false;
        }
        String expected = computeMac(entry.releaseVersion(), entry.fixtureId(),
                entry.mediaType(), entry.byteSize(), entry.sha256Hex());
        if (!MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.US_ASCII),
                entry.macHex().getBytes(StandardCharsets.US_ASCII))) {
            return false;
        }
        verifiedCatalog.put(catalogKey(entry.mediaType(), entry.byteSize(), entry.sha256Hex()), entry);
        return true;
    }

    /**
     * Verifies uploaded bytes against the verified signed catalog in constant time. Fails closed on unlisted,
     * tampered, rolled-back, or mismatched mediaType/byteSize/digest inputs or unready catalog.
     */
    public void requireVerifiedFixture(String mediaType, int byteSize, String sha256Hex) {
        if (!catalogReady.get()) {
            throw ApiException.invalidField("file");
        }
        SignedFixtureEntry entry = verifiedCatalog.get(catalogKey(mediaType, byteSize, sha256Hex));
        if (entry == null || !PINNED_RELEASE_VERSION.equals(entry.releaseVersion())) {
            throw ApiException.invalidField("file");
        }
        String expectedMac = computeMac(entry.releaseVersion(), entry.fixtureId(),
                mediaType, byteSize, sha256Hex);
        if (!MessageDigest.isEqual(
                expectedMac.getBytes(StandardCharsets.US_ASCII),
                entry.macHex().getBytes(StandardCharsets.US_ASCII))) {
            throw ApiException.invalidField("file");
        }
    }

    private String computeMac(String releaseVersion, String fixtureId, String mediaType,
                              int byteSize, String sha256Hex) {
        try {
            byte[] canonical = json.writeValueAsBytes(Arrays.asList(
                    releaseVersion, fixtureId, mediaType, byteSize, sha256Hex));
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hmacKey, "HmacSHA256"));
            mac.update("tg-fixture-v1:".getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(mac.doFinal(canonical));
        } catch (GeneralSecurityException | com.fasterxml.jackson.core.JsonProcessingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String catalogKey(String mediaType, int byteSize, String sha256Hex) {
        return mediaType + "|" + byteSize + "|" + sha256Hex;
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
