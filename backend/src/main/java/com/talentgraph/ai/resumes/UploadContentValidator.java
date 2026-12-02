package com.talentgraph.ai.resumes;

import static com.talentgraph.ai.shared.api.ApiErrorCode.UNSUPPORTED_MEDIA;

import com.talentgraph.ai.shared.api.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.springframework.stereotype.Component;

/**
 * Validates resume extension, declared media type, magic bytes, and bounded container structure
 * before admission (TG-006 / TG-008). Never follows symlinks or writes caller filenames to disk.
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

    private static final byte[] PDF_MAGIC = new byte[]{'%', 'P', 'D', 'F', '-'};
    private static final byte[] ZIP_MAGIC = new byte[]{0x50, 0x4B, 0x03, 0x04};

    public String validateExtensionAndMediaType(String originalFilename, String rawContentType) {
        if (originalFilename == null || originalFilename.isBlank() || rawContentType == null || rawContentType.isBlank()) {
            throw new ApiException(UNSUPPORTED_MEDIA, null);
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

    public void validateStagedContent(Path stagedFile, String canonicalMediaType, int byteSize) throws IOException {
        if (MEDIA_PDF.equals(canonicalMediaType)) {
            validatePdfStructure(stagedFile, byteSize);
        } else if (MEDIA_DOCX.equals(canonicalMediaType)) {
            validateDocxStructure(stagedFile, byteSize);
        } else {
            throw new ApiException(UNSUPPORTED_MEDIA, null);
        }
    }

    private void validatePdfStructure(Path file, int byteSize) throws IOException {
        byte[] header = new byte[5];
        try (InputStream in = Files.newInputStream(file)) {
            int read = in.readNBytes(header, 0, 5);
            if (read < 5 || !matchesPrefix(header, PDF_MAGIC)) {
                throw new ApiException(UNSUPPORTED_MEDIA, null);
            }
        }
        // Check tail (up to last 2048 bytes) for %%EOF structural trailer.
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

    private void validateDocxStructure(Path file, int compressedSize) throws IOException {
        byte[] header = new byte[4];
        try (InputStream in = Files.newInputStream(file)) {
            int read = in.readNBytes(header, 0, 4);
            if (read < 4 || !matchesPrefix(header, ZIP_MAGIC)) {
                throw new ApiException(UNSUPPORTED_MEDIA, null);
            }
        }

        Set<String> seenEntries = new HashSet<>();
        boolean hasContentTypes = false;
        boolean hasDocumentXml = false;
        long totalUncompressed = 0L;
        int entryCount = 0;
        byte[] buf = new byte[8192];

        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(file))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > MAX_ZIP_ENTRIES) {
                    throw ApiException.invalidField("file");
                }
                String name = entry.getName();
                if (name == null || name.isBlank()
                        || name.indexOf('\0') >= 0
                        || name.startsWith("/") || name.startsWith("\\")
                        || name.contains("..") || name.contains("\\")
                        || name.contains(":")) {
                    throw ApiException.invalidField("file");
                }
                String lower = name.toLowerCase(Locale.ROOT);
                if (!seenEntries.add(lower)) {
                    throw ApiException.invalidField("file");
                }
                // Reject macro-bearing or active-content OOXML packages.
                if (lower.endsWith("vbaproject.bin") || lower.contains("activex/")) {
                    throw ApiException.invalidField("file");
                }
                if ("[Content_Types].xml".equals(name)) {
                    hasContentTypes = true;
                } else if ("word/document.xml".equals(name)) {
                    hasDocumentXml = true;
                }

                long entryBytes = 0L;
                int r;
                while ((r = zis.read(buf)) != -1) {
                    entryBytes += r;
                    totalUncompressed += r;
                    if (entryBytes > MAX_ZIP_ENTRY_BYTES || totalUncompressed > MAX_ZIP_TOTAL_BYTES) {
                        throw ApiException.invalidField("file");
                    }
                    if (compressedSize > 0 && totalUncompressed > (long) compressedSize * MAX_EXPANSION_RATIO) {
                        throw ApiException.invalidField("file");
                    }
                }
                zis.closeEntry();
            }
        } catch (ApiException e) {
            throw e;
        } catch (IOException | IllegalArgumentException corruptZip) {
            throw ApiException.invalidField("file");
        }

        if (!hasContentTypes || !hasDocumentXml) {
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
