package com.talentgraph.ai.resumes.extraction;

import com.talentgraph.ai.resumes.parsing.PiiRedactor;
import com.talentgraph.ai.resumes.parsing.PiiRedactor.RedactedWindow;
import java.util.Optional;
import java.util.regex.Pattern;

final class EvidenceOffsetResolver {

    private static final int MAX_QUOTE = 512;
    private static final int MAX_SOURCE = 100_000;
    private static final Pattern CLAUSE_BOUNDARY = Pattern.compile("[,;!?\\n]|\\.(?![\\p{L}\\p{N}])");
    private static final Pattern NEGATION = Pattern.compile(
        "(?iuU)\\b(?:no(?!\\h+(?:downtime|data loss)\\b|\\.\\h*\\d)" +
            "|not(?!\\h+(?:limited to|only)\\b)|without(?!\\h+(?:external frameworks|downtime|data loss)\\b)" +
            "|never|none|lacks?|không|chưa|(?:do|does|have|did|ca)n['’]t|cannot|unfamiliar\\s+with" +
            "|(?:0|zero)\\s+years?(?:\\s+of)?\\s+experience)\\b"
    );

    record Span(String path, int start, int end) {}

    private record Range(int start, int end) {}

    static Optional<Span> resolve(String source, RedactedWindow window, String quote, Integer line) {
        if (
            quote.isBlank() || quote.codePointCount(0, quote.length()) > MAX_QUOTE || quote.contains("█")
        ) return Optional.empty();
        String text = window.windowText();
        Range range = lineRange(text, line);
        if (range == null) return Optional.empty();
        String allowed = text.substring(range.start(), range.end());
        int hit = allowed.indexOf(quote);
        if (hit < 0 || allowed.indexOf(quote, hit + 1) >= 0) return Optional.empty();
        int from = range.start() + hit;
        int signedStart = window.baseOffsetCp() + text.codePointCount(0, from);
        int signedEnd = signedStart + quote.codePointCount(0, quote.length());
        if (
            signedStart < 0 ||
            signedEnd > Math.min(MAX_SOURCE, source.codePointCount(0, source.length())) ||
            window.intersectsMask(signedStart, signedEnd)
        ) return Optional.empty();
        int begin = source.offsetByCodePoints(0, signedStart);
        int end = source.offsetByCodePoints(begin, signedEnd - signedStart);
        if (
            !source.substring(begin, end).equals(quote) ||
            !cleanTokenBoundaries(source, begin, end) ||
            negated(source, begin, end)
        ) return Optional.empty();
        return Optional.of(new Span("/text", signedStart, signedEnd));
    }

    static boolean cleanTokenBoundaries(String text, int begin, int end) {
        return cleanBefore(text, begin) && cleanAfter(text, end);
    }

    private static boolean cleanBefore(String text, int begin) {
        if (begin == 0) return true;
        int previous = text.codePointBefore(begin);
        return (
            !tokenInterior(previous) &&
            !(previous == '.' && begin > 1 && Character.isLetterOrDigit(text.codePointBefore(begin - 1)))
        );
    }

    private static boolean cleanAfter(String text, int end) {
        if (end == text.length()) return true;
        int next = text.codePointAt(end);
        return (
            !tokenInterior(next) &&
            !(next == '.' && end + 1 < text.length() && Character.isLetterOrDigit(text.codePointAt(end + 1)))
        );
    }

    private static boolean tokenInterior(int cp) {
        return (
            Character.isLetterOrDigit(cp) ||
            cp == '_' ||
            cp == '+' ||
            cp == '#' ||
            cp == PiiRedactor.MASK_CODE_POINT ||
            Character.getType(cp) == Character.NON_SPACING_MARK ||
            Character.getType(cp) == Character.COMBINING_SPACING_MARK ||
            Character.getType(cp) == Character.ENCLOSING_MARK ||
            Character.getType(cp) == Character.FORMAT
        );
    }

    private static Range lineRange(String text, Integer line) {
        if (line == null) return new Range(0, text.length());
        if (line < 0) return null;
        int start = 0;
        for (int i = 0; i < line; i++) {
            int lf = text.indexOf('\n', start);
            if (lf < 0) return null;
            start = lf + 1;
        }
        int lf = text.indexOf('\n', start);
        return new Range(start, lf < 0 ? text.length() : lf);
    }

    private static boolean negated(String source, int begin, int end) {
        int first = begin == 0 ? 0 : source.lastIndexOf('\n', begin - 1) + 1;
        int last = source.length();
        var boundaries = CLAUSE_BOUNDARY.matcher(source).region(first, last).useTransparentBounds(true);
        while (boundaries.find()) {
            if (boundaries.start() < begin) first = boundaries.end();
            if (boundaries.start() >= end) {
                last = boundaries.start();
                break;
            }
        }
        // Lookahead through a period keeps a certificate number such as No. 123 exempt.
        return NEGATION.matcher(source).region(first, last).useTransparentBounds(true).find();
    }
}
