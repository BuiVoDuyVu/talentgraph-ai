package com.talentgraph.ai.resumes;

import static com.talentgraph.ai.shared.api.ApiErrorCode.UNSUPPORTED_MEDIA;

import com.talentgraph.ai.resumes.parsing.OoxmlSecurityInspector;
import com.talentgraph.ai.shared.api.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Validates resume extension, declared media type, magic bytes, and bounded container structure
 * before admission (TG-006 / TG-008 / TG-024). Delegates DOCX ZIP + StAX XML security inspection
 * to OoxmlSecurityInspector so Level 0 admission and Level 1 parsing enforce identical defenses.
 */
@Component
public class UploadContentValidator {

    public static final String MEDIA_PDF = "application/pdf";
    public static final String MEDIA_DOCX =
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    static final int MAX_ZIP_ENTRIES = 256;
    static final long MAX_ZIP_ENTRY_BYTES = 8L * 1024 * 1024;
    static final long MAX_ZIP_TOTAL_BYTES = 32L * 1024 * 1024;
    static final long MAX_EXPANSION_RATIO = 100L;
    private static final int MAX_FILE_BYTES = 10 * 1024 * 1024;

    private static final byte[] PDF_MAGIC = new byte[] { '%', 'P', 'D', 'F', '-' };
    private static final byte[] ZIP_MAGIC = new byte[] { 0x50, 0x4B, 0x03, 0x04 };

    public String validateExtensionAndMediaType(String originalFilename, String rawContentType) {
        if (
            originalFilename == null ||
            originalFilename.isBlank() ||
            rawContentType == null ||
            rawContentType.isBlank()
        ) {
            throw new ApiException(UNSUPPORTED_MEDIA, null);
        }
        if (hasUnsafeFilename(originalFilename)) {
            throw ApiException.invalidField("file");
        }
        String normalizedType = rawContentType.split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
        int dot = originalFilename.lastIndexOf('.');
        if (dot <= 0 || dot == originalFilename.length() - 1) {
            throw new ApiException(UNSUPPORTED_MEDIA, null);
        }
        String ext = originalFilename.substring(dot + 1).toLowerCase(Locale.ROOT);
        if ("pdf".equals(ext) && MEDIA_PDF.equals(normalizedType)) {
            return MEDIA_PDF;
        }
        if ("docx".equals(ext) && MEDIA_DOCX.equals(normalizedType)) {
            return MEDIA_DOCX;
        }
        throw new ApiException(UNSUPPORTED_MEDIA, null);
    }

    private static boolean hasUnsafeFilename(String filename) {
        if (filename.contains("/") || filename.contains("\\") || filename.contains("..")) {
            return true;
        }
        for (int i = 0; i < filename.length(); ) {
            int cp = filename.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == 0 || Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT) {
                return true;
            }
        }
        return false;
    }

    public void validateStagedContent(Path stagedFile, String canonicalMediaType, int byteSize)
        throws IOException {
        if (stagedFile == null || !Files.isRegularFile(stagedFile, LinkOption.NOFOLLOW_LINKS)) {
            throw ApiException.invalidField("file");
        }
        if (MEDIA_PDF.equals(canonicalMediaType)) {
            validatePdfStructure(stagedFile, byteSize);
        } else if (MEDIA_DOCX.equals(canonicalMediaType)) {
            validateDocxStructure(stagedFile);
        } else {
            throw new ApiException(UNSUPPORTED_MEDIA, null);
        }
    }

    private void validatePdfStructure(Path file, int byteSize) throws IOException {
        byte[] header = new byte[5];
        try (InputStream in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            int read = in.readNBytes(header, 0, 5);
            if (read < 5 || !matchesPrefix(header, PDF_MAGIC)) {
                throw new ApiException(UNSUPPORTED_MEDIA, null);
            }
        }
        int tailLen = Math.min(byteSize, 2048);
        byte[] tail = new byte[tailLen];
        try (var ch = Files.newByteChannel(file)) {
            ch.position(byteSize - tailLen);
            int offset = 0;
            while (offset < tailLen) {
                int r = ch.read(java.nio.ByteBuffer.wrap(tail, offset, tailLen - offset));
                if (r <= 0) {
                    break;
                }
                offset += r;
            }
        }
        String tailStr = new String(tail, StandardCharsets.ISO_8859_1);
        if (!tailStr.contains("%%EOF")) {
            throw ApiException.invalidField("file");
        }
    }

    private void validateDocxStructure(Path file) throws IOException {
        byte[] bytes;
        try (InputStream in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            bytes = in.readNBytes(MAX_FILE_BYTES + 1);
        }
        if (bytes.length > MAX_FILE_BYTES) {
            throw ApiException.invalidField("file");
        }
        if (bytes.length < 4 || !matchesPrefix(bytes, ZIP_MAGIC)) {
            throw new ApiException(UNSUPPORTED_MEDIA, null);
        }
        try {
            OoxmlSecurityInspector.InspectionFailure failure = OoxmlSecurityInspector.inspect(
                bytes,
                MAX_ZIP_ENTRIES,
                MAX_ZIP_ENTRY_BYTES,
                MAX_ZIP_TOTAL_BYTES,
                MAX_EXPANSION_RATIO,
                false
            );
            if (failure != null) {
                throw ApiException.invalidField("file");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ApiException.invalidField("file");
        }
    }

    private static boolean matchesPrefix(byte[] actual, byte[] expected) {
        if (actual.length < expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if (actual[i] != expected[i]) {
                return false;
            }
        }
        return true;
    }
}
