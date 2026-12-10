package com.talentgraph.ai.resumes.extraction;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

interface SkillTaxonomyLookup {
    int MAX_TERM_CODE_POINTS = 200;
    Pattern WHITESPACE = Pattern.compile("(?U)\\s+");
    Pattern OUTER_WHITESPACE = Pattern.compile("(?U)\\A\\s|\\s\\z");

    record Mapping(
        UUID canonicalSkillId,
        String displayName,
        String taxonomyVersion,
        String ambiguityStatus
    ) {
        private static final Set<String> STATUSES = Set.of("MAPPED", "AMBIGUOUS", "UNMAPPED");

        public Mapping {
            if (
                !isSafeTrimmedTerm(taxonomyVersion) ||
                ambiguityStatus == null ||
                !STATUSES.contains(ambiguityStatus)
            ) {
                throw new IllegalArgumentException("Invalid skill taxonomy mapping metadata");
            }
            boolean mapped = "MAPPED".equals(ambiguityStatus);
            boolean validIdentity = mapped
                ? canonicalSkillId != null && isSafeTrimmedTerm(displayName)
                : canonicalSkillId == null && displayName == null;
            if (!validIdentity) {
                throw new IllegalArgumentException("Invalid skill taxonomy mapping identity");
            }
        }
    }

    String version();

    Mapping lookup(String term);

    static boolean areCompatible(String versionA, String versionB) {
        return isSafeTrimmedTerm(versionA) && versionA.equals(versionB);
    }

    static boolean isSafeTrimmedTerm(String term) {
        return isSafeTerm(term) && !OUTER_WHITESPACE.matcher(term).find();
    }

    static boolean isSafeTerm(String term) {
        return (
            term != null &&
            !term.isBlank() &&
            term.codePointCount(0, term.length()) <= MAX_TERM_CODE_POINTS &&
            !WHITESPACE.matcher(term).matches() &&
            term.codePoints().noneMatch(SkillTaxonomyLookup::isUnsafeCodePoint)
        );
    }

    static String normalize(String term) {
        String lowercase = Normalizer.normalize(term, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        String normalized = Normalizer.normalize(lowercase, Normalizer.Form.NFC);
        return WHITESPACE.matcher(normalized).replaceAll(" ").strip();
    }

    private static boolean isUnsafeCodePoint(int codePoint) {
        int type = Character.getType(codePoint);
        return (
            Character.isISOControl(codePoint) ||
            type == Character.FORMAT ||
            type == Character.SURROGATE ||
            codePoint == '\u2588'
        );
    }
}
