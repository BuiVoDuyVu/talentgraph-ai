package com.talentgraph.ai.resumes.parsing;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel;

/**
 * Shared hardened OOXML ZIP + StAX XML security inspector used by both UploadContentValidator (Level 0)
 * and SafeDocumentParser (Level 1). Enforces Central Directory vs Local File Header entry/size parity,
 * overflow-safe per-entry & aggregate expansion ratios, banned active/macro/OLE content types & parts,
 * DTD/XXE refusal across UTF-8/UTF-16/UTF-32, and StAX-decoded Relationship TargetMode validation.
 */
public final class OoxmlSecurityInspector {
    private static final byte[] ZIP_MAGIC = new byte[]{0x50, 0x4B, 0x03, 0x04};
    private static final Pattern RAW_DTD_OR_ENTITY = Pattern.compile("(?i)<!\\s*(?:DOCTYPE|ENTITY)\\b");
    private static final Set<String> BANNED_CONTENT_TYPE_SUBSTRINGS = Set.of(
            "vbaproject", "vbadata", "macroenabled", "activex", "oleobject",
            "openxmlformats-officedocument.package", "javascript", "ecmascript");

    private OoxmlSecurityInspector() {}

    public record InspectionFailure(
            String screeningStatus,
            String safeReason,
            String reasonCode,
            boolean humanReviewRequired) {}

    public static InspectionFailure inspect(
            byte[] bytes,
            int maxZipEntries,
            long maxZipEntryBytes,
            long maxZipTotalBytes,
            long maxExpansionRatio,
            boolean checkInterrupts) throws InterruptedException {
        if (bytes == null || bytes.length < 4 || !matchesPrefix(bytes, ZIP_MAGIC)) {
            return new InspectionFailure("INVALID_FILE", "CORRUPT_ARCHIVE", "UNSUPPORTED_FORMAT", false);
        }

        // 1. Read Central Directory via commons-compress ZipFile over in-memory channel.
        Map<String, Long> centralCompressedSizes = new HashMap<>();
        try (ZipFile zf = ZipFile.builder()
                .setSeekableByteChannel(new SeekableInMemoryByteChannel(bytes))
                .get()) {
            var entries = zf.getEntries();
            int cdCount = 0;
            while (entries.hasMoreElements()) {
                if (checkInterrupts) {
                    checkInterrupted();
                }
                cdCount++;
                if (cdCount > maxZipEntries) {
                    return new InspectionFailure("INVALID_FILE", "OVERSIZED", "ZIP_BOMB_LIMIT_EXCEEDED", false);
                }
                ZipArchiveEntry zae = entries.nextElement();
                String rawName = zae.getName();
                if (rawName == null || rawName.isBlank()) {
                    return new InspectionFailure("INVALID_FILE", "CORRUPT_ARCHIVE", "CORRUPT_DOCUMENT", false);
                }
                String lower = rawName.toLowerCase(Locale.ROOT);
                long cdComp = zae.getCompressedSize();
                if (cdComp < 0L || centralCompressedSizes.putIfAbsent(lower, cdComp) != null) {
                    return new InspectionFailure("INVALID_FILE", "CORRUPT_ARCHIVE", "CORRUPT_DOCUMENT", false);
                }
            }
        } catch (IOException | RuntimeException corruptZip) {
            return new InspectionFailure("INVALID_FILE", "CORRUPT_ARCHIVE", "CORRUPT_DOCUMENT", false);
        }

        // 2. Stream Local File Headers via ZipInputStream, verify exact LFH/CD parity & overflow-safe ratios.
        Set<String> seenEntries = new HashSet<>();
        Map<String, byte[]> partBytes = new HashMap<>();
        long totalUncompressed = 0L;
        int entryCount = 0;
        byte[] buf = new byte[8192];

        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (checkInterrupts) {
                    checkInterrupted();
                }
                entryCount++;
                if (entryCount > maxZipEntries) {
                    return new InspectionFailure("INVALID_FILE", "OVERSIZED", "ZIP_BOMB_LIMIT_EXCEEDED", false);
                }
                String name = entry.getName();
                if (name == null || name.isBlank()
                        || name.indexOf('\0') >= 0
                        || name.startsWith("/") || name.startsWith("\\")
                        || name.contains("..") || name.contains("\\")
                        || name.contains(":")) {
                    return new InspectionFailure("QUARANTINED", "UNSAFE_CONTENT", "ACTIVE_CONTENT_BLOCKED", true);
                }
                String lower = name.toLowerCase(Locale.ROOT);
                if (!seenEntries.add(lower)) {
                    return new InspectionFailure("INVALID_FILE", "CORRUPT_ARCHIVE", "CORRUPT_DOCUMENT", false);
                }
                if (isBannedEntryPath(lower)) {
                    return new InspectionFailure("QUARANTINED", "UNSAFE_CONTENT", "ACTIVE_CONTENT_BLOCKED", true);
                }

                ByteArrayOutputStream collector = entry.isDirectory() ? null : new ByteArrayOutputStream();
                long entryBytes = 0L;
                int r;
                while ((r = zis.read(buf)) != -1) {
                    if (checkInterrupts) {
                        checkInterrupted();
                    }
                    entryBytes += r;
                    totalUncompressed += r;
                    if (entryBytes > maxZipEntryBytes || totalUncompressed > maxZipTotalBytes) {
                        return new InspectionFailure("INVALID_FILE", "OVERSIZED", "ZIP_BOMB_LIMIT_EXCEEDED", false);
                    }
                    if (exceedsRatio(totalUncompressed, bytes.length, maxExpansionRatio)) {
                        return new InspectionFailure("QUARANTINED", "UNSAFE_CONTENT", "ZIP_BOMB_LIMIT_EXCEEDED", true);
                    }
                    if (collector != null) {
                        collector.write(buf, 0, r);
                    }
                }
                zis.closeEntry();

                // After closeEntry(), ZipInputStream has verified the actual deflated stream compressed size.
                long lfhCompressed = entry.getCompressedSize();
                Long cdCompressed = centralCompressedSizes.get(lower);
                if (cdCompressed == null || lfhCompressed < 0L || cdCompressed.longValue() != lfhCompressed) {
                    return new InspectionFailure("INVALID_FILE", "CORRUPT_ARCHIVE", "CORRUPT_DOCUMENT", false);
                }
                if (exceedsRatio(entryBytes, lfhCompressed, maxExpansionRatio)) {
                    return new InspectionFailure("QUARANTINED", "UNSAFE_CONTENT", "ZIP_BOMB_LIMIT_EXCEEDED", true);
                }
                if (collector != null) {
                    partBytes.put(lower, collector.toByteArray());
                }
            }
        } catch (IOException | IllegalArgumentException corruptZip) {
            return new InspectionFailure("INVALID_FILE", "CORRUPT_ARCHIVE", "CORRUPT_DOCUMENT", false);
        }

        // Exact LFH vs CD entry-set parity + required OOXML parts.
        if (!seenEntries.equals(centralCompressedSizes.keySet())
                || !seenEntries.contains("[content_types].xml")
                || !seenEntries.contains("word/document.xml")) {
            return new InspectionFailure("INVALID_FILE", "CORRUPT_ARCHIVE", "CORRUPT_DOCUMENT", false);
        }

        // 3. Hardened StAX inspection of [Content_Types].xml to discover banned MIME types & all XML/rels parts.
        Set<String> xmlExtensions = new HashSet<>(Set.of("xml", "rels"));
        Set<String> relsExtensions = new HashSet<>(Set.of("rels"));
        Set<String> xmlOverrides = new HashSet<>();
        Set<String> relsOverrides = new HashSet<>();

        byte[] contentTypesRaw = partBytes.get("[content_types].xml");
        if (contentTypesRaw == null) {
            return new InspectionFailure("INVALID_FILE", "CORRUPT_ARCHIVE", "CORRUPT_DOCUMENT", false);
        }
        InspectionFailure ctFail = inspectContentTypes(
                contentTypesRaw, xmlExtensions, relsExtensions, xmlOverrides, relsOverrides);
        if (ctFail != null) {
            return ctFail;
        }

        // 4. Hardened StAX inspection: inspect ALL relationship (.rels) parts BEFORE other XML parts in
        // deterministic sorted order so malformed non-rels XML can never mask an external-relationship quarantine!
        List<String> sortedPartNames = new java.util.ArrayList<>(partBytes.keySet());
        sortedPartNames.sort((a, b) -> {
            boolean aRels = isRelsPart(a, relsOverrides, relsExtensions);
            boolean bRels = isRelsPart(b, relsOverrides, relsExtensions);
            if (aRels != bRels) {
                return aRels ? -1 : 1;
            }
            return a.compareTo(b);
        });
        for (String lower : sortedPartNames) {
            if (checkInterrupts) {
                checkInterrupted();
            }
            if ("[content_types].xml".equals(lower)) {
                continue;
            }
            String ext = extensionOf(lower);
            boolean isRels = isRelsPart(lower, relsOverrides, relsExtensions);
            boolean isXml = isRels || xmlOverrides.contains(lower) || (ext != null && xmlExtensions.contains(ext));
            if (!isXml) {
                continue;
            }
            InspectionFailure xmlFail = inspectXmlPart(partBytes.get(lower), isRels);
            if (xmlFail != null) {
                return xmlFail;
            }
        }
        return null;
    }

    private static boolean isRelsPart(String lower, Set<String> relsOverrides, Set<String> relsExtensions) {
        String ext = extensionOf(lower);
        return relsOverrides.contains(lower) || (ext != null && relsExtensions.contains(ext));
    }

    private static InspectionFailure inspectContentTypes(
            byte[] raw,
            Set<String> xmlExtensions,
            Set<String> relsExtensions,
            Set<String> xmlOverrides,
            Set<String> relsOverrides) {
        InspectionFailure encodingFail = checkUtf32OrRawDtd(raw);
        if (encodingFail != null) {
            return encodingFail;
        }
        XMLInputFactory factory = newHardenedXmlFactory();
        XMLStreamReader reader = null;
        try {
            reader = factory.createXMLStreamReader(new ByteArrayInputStream(raw));
            while (reader.hasNext()) {
                int ev = reader.next();
                if (ev == XMLStreamConstants.DTD || ev == XMLStreamConstants.ENTITY_DECLARATION) {
                    return new InspectionFailure("QUARANTINED", "UNSAFE_CONTENT", "ACTIVE_CONTENT_BLOCKED", true);
                }
                if (ev == XMLStreamConstants.START_ELEMENT) {
                    String local = reader.getLocalName();
                    if ("Default".equals(local)) {
                        String ext = reader.getAttributeValue(null, "Extension");
                        String ctype = reader.getAttributeValue(null, "ContentType");
                        if (isBannedContentType(ctype)) {
                            return new InspectionFailure("QUARANTINED", "UNSAFE_CONTENT", "ACTIVE_CONTENT_BLOCKED", true);
                        }
                        if (ext != null && !ext.isBlank() && ctype != null) {
                            String normExt = ext.strip().toLowerCase(Locale.ROOT);
                            String normCt = ctype.toLowerCase(Locale.ROOT);
                            if (normCt.contains("relationships+xml")) {
                                relsExtensions.add(normExt);
                                xmlExtensions.add(normExt);
                            } else if (normCt.contains("xml")) {
                                xmlExtensions.add(normExt);
                            }
                        }
                    } else if ("Override".equals(local)) {
                        String partName = reader.getAttributeValue(null, "PartName");
                        String ctype = reader.getAttributeValue(null, "ContentType");
                        if (isBannedContentType(ctype)) {
                            return new InspectionFailure("QUARANTINED", "UNSAFE_CONTENT", "ACTIVE_CONTENT_BLOCKED", true);
                        }
                        if (partName != null && !partName.isBlank() && ctype != null) {
                            String normPart = partName.strip().toLowerCase(Locale.ROOT);
                            while (normPart.startsWith("/")) {
                                normPart = normPart.substring(1);
                            }
                            String normCt = ctype.toLowerCase(Locale.ROOT);
                            if (normCt.contains("relationships+xml")) {
                                relsOverrides.add(normPart);
                                xmlOverrides.add(normPart);
                            } else if (normCt.contains("xml")) {
                                xmlOverrides.add(normPart);
                            }
                        }
                    }
                }
            }
            return null;
        } catch (XMLStreamException xmlEx) {
            return classifyXmlException(xmlEx);
        } finally {
            closeQuietly(reader);
        }
    }

    private static InspectionFailure inspectXmlPart(byte[] raw, boolean isRels) {
        InspectionFailure encodingFail = checkUtf32OrRawDtd(raw);
        if (encodingFail != null) {
            return encodingFail;
        }
        XMLInputFactory factory = newHardenedXmlFactory();
        XMLStreamReader reader = null;
        try {
            reader = factory.createXMLStreamReader(new ByteArrayInputStream(raw));
            while (reader.hasNext()) {
                int ev = reader.next();
                if (ev == XMLStreamConstants.DTD
                        || ev == XMLStreamConstants.ENTITY_DECLARATION
                        || ev == XMLStreamConstants.ENTITY_REFERENCE) {
                    return new InspectionFailure("QUARANTINED", "UNSAFE_CONTENT", "ACTIVE_CONTENT_BLOCKED", true);
                }
                if (isRels && ev == XMLStreamConstants.START_ELEMENT && "Relationship".equals(reader.getLocalName())) {
                    // StAX decodes XML character references (e.g., TargetMode="&#69;xternal" -> "External")!
                    String targetMode = reader.getAttributeValue(null, "TargetMode");
                    if (targetMode != null && !targetMode.isBlank()
                            && !"internal".equalsIgnoreCase(targetMode.strip())) {
                        return new InspectionFailure("QUARANTINED", "UNSAFE_CONTENT", "ACTIVE_CONTENT_BLOCKED", true);
                    }
                }
            }
            return null;
        } catch (XMLStreamException xmlEx) {
            return classifyXmlException(xmlEx);
        } finally {
            closeQuietly(reader);
        }
    }

    /**
     * Explicitly catches UTF-32 BOM / BOM-less UTF-32 XML (which JDK StAX does not parse as DTD) and
     * raw DOCTYPE/ENTITY markers across UTF-8, UTF-16, and UTF-32 before invoking StAX.
     */
    private static InspectionFailure checkUtf32OrRawDtd(byte[] raw) {
        if (raw.length >= 4) {
            int b0 = raw[0] & 0xFF, b1 = raw[1] & 0xFF, b2 = raw[2] & 0xFF, b3 = raw[3] & 0xFF;
            boolean utf32Le = (b0 == 0xFF && b1 == 0xFE && b2 == 0x00 && b3 == 0x00)
                    || (b1 == 0x00 && b2 == 0x00 && b3 == 0x00 && (b0 == '<' || b0 == ' ' || b0 == '\n' || b0 == '\r' || b0 == '\t'));
            boolean utf32Be = (b0 == 0x00 && b1 == 0x00 && b2 == 0xFE && b3 == 0xFF)
                    || (b0 == 0x00 && b1 == 0x00 && b2 == 0x00 && (b3 == '<' || b3 == ' ' || b3 == '\n' || b3 == '\r' || b3 == '\t'));
            if (utf32Le || utf32Be) {
                // Valid OOXML uses UTF-8 or UTF-16; UTF-32 XML is rejected/quarantined as active-content evasion.
                return new InspectionFailure("QUARANTINED", "UNSAFE_CONTENT", "ACTIVE_CONTENT_BLOCKED", true);
            }
        }
        String probe = decodeProbeText(raw);
        if (RAW_DTD_OR_ENTITY.matcher(probe).find()) {
            return new InspectionFailure("QUARANTINED", "UNSAFE_CONTENT", "ACTIVE_CONTENT_BLOCKED", true);
        }
        return null;
    }

    private static String decodeProbeText(byte[] raw) {
        if (raw.length >= 2) {
            int b0 = raw[0] & 0xFF;
            int b1 = raw[1] & 0xFF;
            if (b0 == 0xFE && b1 == 0xFF) {
                return new String(raw, StandardCharsets.UTF_16BE);
            }
            if (b0 == 0xFF && b1 == 0xFE) {
                return new String(raw, StandardCharsets.UTF_16LE);
            }
            if (b0 == 0x00 && b1 != 0x00) {
                return new String(raw, StandardCharsets.UTF_16BE);
            }
            if (b0 != 0x00 && b1 == 0x00) {
                return new String(raw, StandardCharsets.UTF_16LE);
            }
        }
        return new String(raw, StandardCharsets.UTF_8);
    }

    private static XMLInputFactory newHardenedXmlFactory() {
        XMLInputFactory f = XMLInputFactory.newFactory();
        f.setProperty(XMLInputFactory.SUPPORT_DTD, Boolean.FALSE);
        f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, Boolean.FALSE);
        f.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, Boolean.FALSE);
        try {
            f.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        } catch (IllegalArgumentException ignored) {
            // Optional on some StAX providers when SUPPORT_DTD=false is already active.
        }
        try {
            f.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        } catch (IllegalArgumentException ignored) {
            // Optional on some StAX providers.
        }
        return f;
    }

    private static InspectionFailure classifyXmlException(XMLStreamException ex) {
        String msg = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase(Locale.ROOT);
        if (msg.contains("dtd") || msg.contains("doctype") || msg.contains("entity")) {
            return new InspectionFailure("QUARANTINED", "UNSAFE_CONTENT", "ACTIVE_CONTENT_BLOCKED", true);
        }
        return new InspectionFailure("INVALID_FILE", "CORRUPT_ARCHIVE", "CORRUPT_DOCUMENT", false);
    }

    private static boolean isBannedEntryPath(String lower) {
        return lower.endsWith("vbaproject.bin")
                || lower.endsWith("vbadata.xml")
                || lower.contains("activex/")
                || lower.contains("word/embeddings/")
                || lower.contains("oleobject")
                || lower.endsWith(".exe") || lower.endsWith(".js") || lower.endsWith(".vbs")
                || lower.endsWith(".bat") || lower.endsWith(".cmd") || lower.endsWith(".ps1")
                || lower.endsWith(".sh") || lower.endsWith(".dll");
    }

    private static boolean isBannedContentType(String contentType) {
        if (contentType == null) {
            return false;
        }
        String lower = contentType.toLowerCase(Locale.ROOT);
        for (String banned : BANNED_CONTENT_TYPE_SUBSTRINGS) {
            if (lower.contains(banned)) {
                return true;
            }
        }
        return false;
    }

    private static String extensionOf(String lowerPath) {
        int slash = lowerPath.lastIndexOf('/');
        int dot = lowerPath.lastIndexOf('.');
        if (dot > slash && dot < lowerPath.length() - 1) {
            return lowerPath.substring(dot + 1);
        }
        return null;
    }

    /**
     * Overflow-safe expansion ratio check: true iff uncompressed > 0 and (compressed <= 0 or uncompressed / compressed > maxRatio).
     */
    static boolean exceedsRatio(long uncompressedBytes, long compressedBytes, long maxExpansionRatio) {
        if (uncompressedBytes <= 0L) {
            return false;
        }
        if (compressedBytes <= 0L) {
            return true;
        }
        return (uncompressedBytes - 1L) / compressedBytes >= maxExpansionRatio;
    }

    private static void closeQuietly(XMLStreamReader reader) {
        if (reader != null) {
            try {
                reader.close();
            } catch (XMLStreamException ignored) {
                // Best-effort close.
            }
        }
    }

    private static void checkInterrupted() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("OOXML security inspection interrupted by deadline");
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
