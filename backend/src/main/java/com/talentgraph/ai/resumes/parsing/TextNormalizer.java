package com.talentgraph.ai.resumes.parsing;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Deterministic Unicode NFC normalization and code-point indexing utilities conforming to TG-007
 * (AI-PIPELINE-DESIGN.md): CRLF/CR -> LF, TAB and all Unicode Space_Separator chars -> ASCII space,
 * discard control and invisible BiDi/format chars, NFC compose, collapse ASCII space runs per line,
 * trim line ends, strip leading/trailing blank lines, and slice strictly by Unicode code-point indices.
 */
public final class TextNormalizer {
    private TextNormalizer() {}

    public static String normalize(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder cleaned = new StringBuilder(raw.length());
        int len = raw.length();
        for (int i = 0; i < len; ) {
            int cp = raw.codePointAt(i);
            int charCount = Character.charCount(cp);
            if (cp == '\r') {
                if (i + 1 < len && raw.charAt(i + 1) == '\n') {
                    i += 2;
                } else {
                    i += 1;
                }
                cleaned.append('\n');
                continue;
            }
            i += charCount;
            if (cp == '\n') {
                cleaned.append('\n');
            } else if (cp == '\t' || Character.getType(cp) == Character.SPACE_SEPARATOR) {
                // Normalize TAB and all Unicode Zs Space_Separator chars (U+00A0, U+2000..U+200A, U+202F, U+3000) to ASCII space.
                cleaned.append(' ');
            } else if (Character.isISOControl(cp)) {
                // Discard all other ISO control characters (0x00..0x1F, 0x7F..0x9F).
            } else if (Character.getType(cp) == Character.FORMAT) {
                // Discard invisible zero-width / BiDi override smuggling characters.
            } else {
                cleaned.appendCodePoint(cp);
            }
        }

        String nfc = Normalizer.normalize(cleaned.toString(), Normalizer.Form.NFC);

        String[] rawLines = nfc.split("\n", -1);
        List<String> lines = new ArrayList<>(rawLines.length);
        for (String rawLine : rawLines) {
            lines.add(collapseAndTrimAsciiSpaces(rawLine));
        }
        int firstNonEmpty = 0;
        while (firstNonEmpty < lines.size() && lines.get(firstNonEmpty).isEmpty()) {
            firstNonEmpty++;
        }
        int lastNonEmpty = lines.size() - 1;
        while (lastNonEmpty >= firstNonEmpty && lines.get(lastNonEmpty).isEmpty()) {
            lastNonEmpty--;
        }
        if (firstNonEmpty > lastNonEmpty) {
            return "";
        }
        StringBuilder out = new StringBuilder(nfc.length());
        for (int idx = firstNonEmpty; idx <= lastNonEmpty; idx++) {
            if (idx > firstNonEmpty) {
                out.append('\n');
            }
            out.append(lines.get(idx));
        }
        return out.toString();
    }

    /**
     * Produces a lowercase ASCII-folded copy of NFC text (stripping combining diacritics and mapping đ/Đ -> d)
     * strictly for language-agnostic Vietnamese/English phrase matching (never altering stored normalizedText).
     */
    public static String foldDiacriticsLower(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String nfd = Normalizer.normalize(text, Normalizer.Form.NFD);
        StringBuilder sb = new StringBuilder(nfd.length());
        for (int i = 0; i < nfd.length(); ) {
            int cp = nfd.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.getType(cp) == Character.NON_SPACING_MARK) {
                continue;
            }
            if (cp == 'đ' || cp == 'Đ') {
                sb.append('d');
            } else {
                sb.appendCodePoint(cp);
            }
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    private static String collapseAndTrimAsciiSpaces(String line) {
        if (line.isEmpty()) {
            return "";
        }
        int start = 0;
        int end = line.length();
        while (start < end && line.charAt(start) == ' ') {
            start++;
        }
        while (end > start && line.charAt(end - 1) == ' ') {
            end--;
        }
        if (start >= end) {
            return "";
        }
        StringBuilder sb = new StringBuilder(end - start);
        boolean prevSpace = false;
        for (int i = start; i < end; i++) {
            char c = line.charAt(i);
            if (c == ' ') {
                if (!prevSpace) {
                    sb.append(' ');
                    prevSpace = true;
                }
            } else {
                sb.append(c);
                prevSpace = false;
            }
        }
        return sb.toString();
    }

    public static int codePointLength(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        return text.codePointCount(0, text.length());
    }

    /**
     * Counts Unicode letters (general category L*) and decimal digits (Nd) per TG-007 scan-only rule.
     */
    public static int countAlnumCodePoints(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isLetter(cp) || Character.getType(cp) == Character.DECIMAL_DIGIT_NUMBER) {
                count++;
            }
        }
        return count;
    }

    /**
     * Slices text using [startCp, endCp) Unicode code-point indices, converting to UTF-16 only at boundaries.
     */
    public static String sliceByCodePoints(String text, int startCp, int endCp) {
        int total = codePointLength(text);
        if (startCp < 0 || endCp < startCp || endCp > total) {
            throw new IllegalArgumentException(
                    "Invalid code-point slice [" + startCp + "," + endCp + ") for length " + total);
        }
        int utf16Start = text.offsetByCodePoints(0, startCp);
        int utf16End = text.offsetByCodePoints(utf16Start, endCp - startCp);
        return text.substring(utf16Start, utf16End);
    }

    public static String sha256Hex(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
