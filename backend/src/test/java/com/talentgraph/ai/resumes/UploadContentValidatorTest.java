package com.talentgraph.ai.resumes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

class UploadContentValidatorTest {

    private final UploadContentValidator validator = new UploadContentValidator();

    @Test
    void acceptsCuratedSyntheticPdfAndDocxFixtures(@TempDir Path tempDir) throws Exception {
        byte[] pdf = new ClassPathResource(
            "fixtures/synthetic/synthetic-candidate-backend-intern.pdf"
        ).getContentAsByteArray();
        Path pdfPath = tempDir.resolve("a.part");
        Files.write(pdfPath, pdf);
        assertThat(
            validator.validateExtensionAndMediaType("resume.pdf", UploadContentValidator.MEDIA_PDF)
        ).isEqualTo(UploadContentValidator.MEDIA_PDF);
        validator.validateStagedContent(pdfPath, UploadContentValidator.MEDIA_PDF, pdf.length);

        byte[] docx = new ClassPathResource(
            "fixtures/synthetic/synthetic-candidate-fullstack-intern.docx"
        ).getContentAsByteArray();
        Path docxPath = tempDir.resolve("b.part");
        Files.write(docxPath, docx);
        assertThat(
            validator.validateExtensionAndMediaType("cv.DOCX", UploadContentValidator.MEDIA_DOCX)
        ).isEqualTo(UploadContentValidator.MEDIA_DOCX);
        validator.validateStagedContent(docxPath, UploadContentValidator.MEDIA_DOCX, docx.length);
    }

    @Test
    void rejectsExtensionMimeAndMagicMismatches(@TempDir Path tempDir) throws Exception {
        var wrongExt = assertThrows(ApiException.class, () ->
            validator.validateExtensionAndMediaType("notes.txt", "text/plain")
        );
        assertThat(wrongExt.code()).isEqualTo(ApiErrorCode.UNSUPPORTED_MEDIA);

        var mismatched = assertThrows(ApiException.class, () ->
            validator.validateExtensionAndMediaType("cv.pdf", UploadContentValidator.MEDIA_DOCX)
        );
        assertThat(mismatched.code()).isEqualTo(ApiErrorCode.UNSUPPORTED_MEDIA);

        for (String unsafeName : new String[] {
            "../../etc/passwd.docx",
            "..\\evil.pdf",
            "nested/resume.pdf",
            "nested\\resume.docx",
            "resume..backup.pdf",
            "cv\u0000.pdf",
            "cv\r\n.pdf",
            "cv\u200B.docx",
        }) {
            String media = unsafeName.endsWith(".docx")
                ? UploadContentValidator.MEDIA_DOCX
                : UploadContentValidator.MEDIA_PDF;
            var unsafe = assertThrows(ApiException.class, () ->
                validator.validateExtensionAndMediaType(unsafeName, media)
            );
            assertThat(unsafe.code()).isEqualTo(ApiErrorCode.INVALID_VALUE);
        }
        assertThat(
            validator.validateExtensionAndMediaType(
                "resume_2026-v1.final.pdf",
                UploadContentValidator.MEDIA_PDF
            )
        ).isEqualTo(UploadContentValidator.MEDIA_PDF);

        Path fakePdf = tempDir.resolve("fake.part");
        Files.writeString(fakePdf, "NOT A PDF FILE");
        var badMagic = assertThrows(ApiException.class, () ->
            validator.validateStagedContent(fakePdf, UploadContentValidator.MEDIA_PDF, 14)
        );
        assertThat(badMagic.code()).isEqualTo(ApiErrorCode.UNSUPPORTED_MEDIA);

        Path truncatedPdf = tempDir.resolve("trunc.part");
        Files.writeString(truncatedPdf, "%PDF-1.4\n1 0 obj\n<<>>\nendobj\n");
        var missingEof = assertThrows(ApiException.class, () ->
            validator.validateStagedContent(truncatedPdf, UploadContentValidator.MEDIA_PDF, 29)
        );
        assertThat(missingEof.code()).isEqualTo(ApiErrorCode.INVALID_VALUE);
    }

    @Test
    void rejectsZipBombsTraversalMacrosAndNonOoxmlDocx(@TempDir Path tempDir) throws Exception {
        // 1. Zip bomb (>100:1 expansion ratio).
        Path bomb = tempDir.resolve("bomb.part");
        byte[] zeros = new byte[500_000];
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("[Content_Types].xml"));
            zos.write("<Types/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("word/document.xml"));
            zos.write(zeros);
            zos.closeEntry();
        }
        byte[] bombBytes = baos.toByteArray();
        Files.write(bomb, bombBytes);
        var bombErr = assertThrows(ApiException.class, () ->
            validator.validateStagedContent(bomb, UploadContentValidator.MEDIA_DOCX, bombBytes.length)
        );
        assertThat(bombErr.code()).isEqualTo(ApiErrorCode.INVALID_VALUE);

        // 2. Path traversal entry.
        Path traversal = tempDir.resolve("trav.part");
        writeZip(
            traversal,
            new String[][] {
                { "[Content_Types].xml", "<Types/>" },
                { "word/document.xml", "<doc/>" },
                { "../escape.txt", "boom" },
            }
        );
        var travErr = assertThrows(ApiException.class, () ->
            validator.validateStagedContent(
                traversal,
                UploadContentValidator.MEDIA_DOCX,
                (int) Files.size(traversal)
            )
        );
        assertThat(travErr.code()).isEqualTo(ApiErrorCode.INVALID_VALUE);

        // 3. Macro-enabled vbaProject.bin.
        Path macro = tempDir.resolve("macro.part");
        writeZip(
            macro,
            new String[][] {
                { "[Content_Types].xml", "<Types/>" },
                { "word/document.xml", "<doc/>" },
                { "word/vbaProject.bin", "macro" },
            }
        );
        var macroErr = assertThrows(ApiException.class, () ->
            validator.validateStagedContent(macro, UploadContentValidator.MEDIA_DOCX, (int) Files.size(macro))
        );
        assertThat(macroErr.code()).isEqualTo(ApiErrorCode.INVALID_VALUE);

        // 4. Plain ZIP missing word/document.xml.
        Path missingDoc = tempDir.resolve("plain.part");
        writeZip(missingDoc, new String[][] { { "[Content_Types].xml", "<Types/>" } });
        var missingErr = assertThrows(ApiException.class, () ->
            validator.validateStagedContent(
                missingDoc,
                UploadContentValidator.MEDIA_DOCX,
                (int) Files.size(missingDoc)
            )
        );
        assertThat(missingErr.code()).isEqualTo(ApiErrorCode.INVALID_VALUE);

        // 5. Case-colliding duplicate entry (LOW-4).
        Path caseDup = tempDir.resolve("casedup.part");
        writeZip(
            caseDup,
            new String[][] {
                { "[Content_Types].xml", "<Types/>" },
                { "word/document.xml", "<doc/>" },
                { "WORD/DOCUMENT.XML", "<evil/>" },
            }
        );
        var dupErr = assertThrows(ApiException.class, () ->
            validator.validateStagedContent(
                caseDup,
                UploadContentValidator.MEDIA_DOCX,
                (int) Files.size(caseDup)
            )
        );
        assertThat(dupErr.code()).isEqualTo(ApiErrorCode.INVALID_VALUE);
    }

    @Test
    void signedManifestFailsClosedOnTamperedUnlistedUnknownSignerAndRollback() throws Exception {
        MockEnvironment env = new MockEnvironment().withProperty(
            "app.synthetic.manifest-hmac-key",
            "test-key-v1"
        );
        env.setActiveProfiles("test");
        var verifier = new SyntheticFixtureAdmissionVerifier(new ObjectMapper(), env);
        assertThat(verifier.isReady()).isTrue();

        byte[] curated = new ClassPathResource(
            "fixtures/synthetic/synthetic-candidate-backend-intern.pdf"
        ).getContentAsByteArray();
        String curatedDigest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(curated));
        verifier.requireVerifiedFixture(UploadContentValidator.MEDIA_PDF, curated.length, curatedDigest);

        // Tampered 1 byte fails closed.
        byte[] tampered = curated.clone();
        tampered[tampered.length - 2] ^= 0x01;
        String tamperedDigest = HexFormat.of().formatHex(
            MessageDigest.getInstance("SHA-256").digest(tampered)
        );
        assertThrows(ApiException.class, () ->
            verifier.requireVerifiedFixture(UploadContentValidator.MEDIA_PDF, tampered.length, tamperedDigest)
        );

        // Rolled-back version, disallowed mediaType, oversized byteSize, malformed hex rejected at registration.
        var rolledBack = verifier.signEntry(
            "tg-synthetic-fixture-v0",
            "old-1",
            UploadContentValidator.MEDIA_PDF,
            tampered.length,
            tamperedDigest
        );
        assertThat(verifier.registerVerifiedEntry(rolledBack)).isFalse();
        var badMime = verifier.signEntry(
            SyntheticFixtureAdmissionVerifier.PINNED_RELEASE_VERSION,
            "bad-mime",
            "text/plain",
            10,
            tamperedDigest
        );
        assertThat(verifier.registerVerifiedEntry(badMime)).isFalse();
        var badSize = verifier.signEntry(
            SyntheticFixtureAdmissionVerifier.PINNED_RELEASE_VERSION,
            "oversize",
            UploadContentValidator.MEDIA_PDF,
            StorageProperties.ABSOLUTE_MAX_BYTES + 1,
            tamperedDigest
        );
        assertThat(verifier.registerVerifiedEntry(badSize)).isFalse();
        var badHex = verifier.signEntry(
            SyntheticFixtureAdmissionVerifier.PINNED_RELEASE_VERSION,
            "bad-hex",
            UploadContentValidator.MEDIA_PDF,
            10,
            "NOT-HEX"
        );
        assertThat(verifier.registerVerifiedEntry(badHex)).isFalse();

        // Unknown signer MAC rejected at registration.
        var badMac = new SyntheticFixtureAdmissionVerifier.SignedFixtureEntry(
            SyntheticFixtureAdmissionVerifier.PINNED_RELEASE_VERSION,
            "evil-1",
            UploadContentValidator.MEDIA_PDF,
            tampered.length,
            tamperedDigest,
            "0".repeat(64)
        );
        assertThat(verifier.registerVerifiedEntry(badMac)).isFalse();
    }

    private static void writeZip(Path path, String[][] entries) throws IOException {
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(path))) {
            for (String[] pair : entries) {
                zos.putNextEntry(new ZipEntry(pair[0]));
                zos.write(pair[1].getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
    }
}
