package com.talentgraph.ai.discovery;

import java.text.Normalizer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

final class ProjectionText {

    private static final Pattern SPACES = Pattern.compile(" +");
    private static final String INTERNATIONAL_PHONE =
        "\\+(?:[1-9]\\d{7,14}|[1-9]\\d{0,2}[ .-](?:\\(\\d{2,4}\\)|\\d{2,4})[ .-]" + "\\d{3,4}[ .-]\\d{3,4})";
    private static final String LOCAL_PHONE =
        "(?:(?:\\(\\d{3}\\) *|\\d{3}[ -])\\d{3}[ -]\\d{4}|0\\d{3}[ .-]\\d{3}[ .-]\\d{3})";
    private static final Pattern DIRECT_CONTACT = Pattern.compile(
        "(?iu)\\b(?:https?://|www\\.|(?:linkedin\\.com|github\\.com|gitlab\\.com|t\\.me)/)[^\\s<>\"']+" +
            "|(?<![\\p{L}\\p{N}._%+-])[\\p{L}\\p{N}._%+-]{1,64}@[\\p{L}\\p{N}.-]{1,253}\\.[\\p{L}]{2,24}" +
            "|\\b(?:social(?: handle)?|instagram|telegram|linkedin|github) *[:=] *" +
            "@[\\p{L}\\p{N}_][\\p{L}\\p{N}_.-]{0,63}(?![\\p{L}\\p{N}_./-])" +
            "|\\b(?:phone|tel|mobile|fax) *[:=] *(?:" +
            INTERNATIONAL_PHONE +
            "|" +
            LOCAL_PHONE +
            "|\\d{7,15})(?!\\d)" +
            "|(?<![\\p{L}\\p{N}+.])(?:" +
            INTERNATIONAL_PHONE +
            "|" +
            LOCAL_PHONE +
            ")(?!\\d)"
    );

    private ProjectionText() {}

    static String searchable(String raw) {
        String normalized = normalize(raw);
        if (normalized == null) return null;
        String safe = collapse(DIRECT_CONTACT.matcher(normalized).replaceAll(" "));
        return safe.isBlank() ? null : safe;
    }

    static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        StringBuilder clean = new StringBuilder(raw.length());
        raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .codePoints()
            .forEach(cp -> {
                if (cp == '\t' || Character.getType(cp) == Character.SPACE_SEPARATOR) {
                    clean.append(' ');
                } else if (cp == '\n' || visible(cp)) {
                    clean.appendCodePoint(cp);
                }
            });
        return collapse(Normalizer.normalize(clean, Normalizer.Form.NFC));
    }

    private static boolean visible(int cp) {
        int type = Character.getType(cp);
        return !Character.isISOControl(cp) && type != Character.FORMAT && type != Character.SURROGATE;
    }

    private static String collapse(String text) {
        return text
            .lines()
            .map(line -> SPACES.matcher(line).replaceAll(" ").strip())
            .collect(Collectors.joining("\n"))
            .strip();
    }
}
