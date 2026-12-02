package com.talentgraph.ai.resumes.parsing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Deterministic code-point PII & secret redactor conforming to TG-007 (AI-PIPELINE-DESIGN.md):
 * unions overlapping sensitive intervals, replaces each masked code point (except LF) with one
 * block character U+2588 preserving exact code-point offsets and line structure, and builds a
 * bounded professional window <= maxRedactedWindowCodePoints.
 */
@Component
public class PiiRedactor {
    public static final int MASK_CODE_POINT = '\u2588';

    // Bounded quantifiers prevent O(N^2) catastrophic backtracking on adversarial 100k-char inputs (MEDIUM-1).
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("(?<![A-Za-z0-9._%+-])[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9.-]{1,253}\\.[A-Za-z]{2,24}");
    private static final Pattern URL_PATTERN =
            Pattern.compile("(?i)(?:https?://|www\\.)[^\\s<>()]{1,512}|(?:linkedin\\.com|github\\.com|gitlab\\.com|facebook\\.com|t\\.me)/[^\\s<>()]{1,256}");
    private static final Pattern PHONE_PATTERN =
            Pattern.compile("(?<![\\p{L}\\d])(?:\\+\\d{8,15}|(?:\\+?\\d{1,3}[\\s.-]?)?(?:\\(\\d{2,4}\\)[\\s.-]?|\\d{2,4}[\\s.-])\\d{3,4}[\\s.-]?\\d{3,4})(?!\\d)");
    private static final Pattern ID_NUMBER_PATTERN =
            Pattern.compile("(?<![\\p{L}\\d])(?:\\d{3}-\\d{2}-\\d{4}|\\d{9,12})(?!\\d)");
    private static final Pattern HANDLE_PATTERN =
            Pattern.compile("(?<![\\p{L}\\d._%+-])@[A-Za-z0-9_]{3,32}\\b");
    private static final Pattern SECRET_PATTERN =
            Pattern.compile("\\bsk-[A-Za-z0-9_-]{16,128}\\b|\\bgh[pousr]_[A-Za-z0-9]{20,128}\\b|\\b(?:AKIA|ASIA)[A-Z0-9]{16}\\b|(?i)\\bBearer\\s+[A-Za-z0-9._-]{16,256}");
    // (?imu) enables UNICODE_CASE so Vietnamese Title Case ("Địa chỉ:") and ALL-CAPS ("HỌ VÀ TÊN:") always redact (HIGH-6).
    private static final Pattern LABELED_ADDRESS_PATTERN =
            Pattern.compile("(?imu)^(?:address|street\\s+address|postal\\s+code|zip\\s+code|địa\\s+chỉ|dia\\s+chi|chỗ\\s+ở|cho\\s+o)\\s*[:\\-]\\s*(.+)$");
    private static final Pattern LABELED_NAME_PATTERN =
            Pattern.compile("(?imu)^(?:full\\s+name|candidate\\s+name|họ\\s+và\\s+tên|ho\\s+va\\s+ten|họ\\s+tên|ho\\s+ten)\\s*[:\\-]\\s*(.+)$");

    public record MaskSpan(int startCp, int endCp, String category) {
        public MaskSpan {
            if (startCp < 0 || endCp <= startCp) {
                throw new IllegalArgumentException("Invalid mask span [" + startCp + "," + endCp + ")");
            }
        }
    }

    public record RedactedWindow(
            String redactedFullText,
            String windowText,
            int baseOffsetCp,
            int windowCodePointCount,
            boolean truncated,
            List<MaskSpan> mergedMasks) {

        public boolean intersectsMask(int absoluteStartCp, int absoluteEndCp) {
            for (MaskSpan span : mergedMasks) {
                if (absoluteStartCp < span.endCp() && absoluteEndCp > span.startCp()) {
                    return true;
                }
            }
            return false;
        }
    }

    public RedactedWindow redactAndWindow(String normalizedText, int maxWindowCodePoints) {
        return redactAndWindow(normalizedText, maxWindowCodePoints, List.of());
    }

    public RedactedWindow redactAndWindow(
            String normalizedText,
            int maxWindowCodePoints,
            List<MaskSpan> extraSensitiveSpans) {
        if (normalizedText == null || normalizedText.isEmpty()) {
            return new RedactedWindow("", "", 0, 0, false, List.of());
        }
        int totalCp = TextNormalizer.codePointLength(normalizedText);
        List<MaskSpan> rawSpans = new ArrayList<>();
        if (extraSensitiveSpans != null) {
            for (MaskSpan extra : extraSensitiveSpans) {
                int s = Math.max(0, Math.min(extra.startCp(), totalCp));
                int e = Math.max(s, Math.min(extra.endCp(), totalCp));
                if (e > s) {
                    rawSpans.add(new MaskSpan(s, e, extra.category()));
                }
            }
        }

        collectPatternSpans(normalizedText, EMAIL_PATTERN, 0, "EMAIL", rawSpans, false);
        collectPatternSpans(normalizedText, URL_PATTERN, 0, "URL", rawSpans, false);
        collectPatternSpans(normalizedText, PHONE_PATTERN, 0, "PHONE", rawSpans, true);
        collectPatternSpans(normalizedText, ID_NUMBER_PATTERN, 0, "ID_NUMBER", rawSpans, false);
        collectPatternSpans(normalizedText, HANDLE_PATTERN, 0, "HANDLE", rawSpans, false);
        collectPatternSpans(normalizedText, SECRET_PATTERN, 0, "SECRET", rawSpans, false);
        collectPatternSpans(normalizedText, LABELED_ADDRESS_PATTERN, 1, "ADDRESS", rawSpans, false);
        collectPatternSpans(normalizedText, LABELED_NAME_PATTERN, 1, "NAME", rawSpans, false);

        List<MaskSpan> merged = unionAndSplitAroundNewlines(normalizedText, rawSpans);
        String redactedFull = applyMasks(normalizedText, merged);

        return buildBoundedWindow(redactedFull, totalCp, maxWindowCodePoints, merged);
    }

    private void collectPatternSpans(
            String text,
            Pattern pattern,
            int group,
            String category,
            List<MaskSpan> out,
            boolean requireAtLeastEightDigits) {
        Matcher m = pattern.matcher(text);
        // Running O(N) cursor avoids O(M*N) repeated codePointCount(0, utf16Start) rescans (MEDIUM-1).
        int lastUtf16 = 0;
        int lastCp = 0;
        while (m.find()) {
            int utf16Start = m.start(group);
            int utf16End = m.end(group);
            if (utf16Start < 0 || utf16End <= utf16Start) {
                continue;
            }
            if (requireAtLeastEightDigits && countAsciiDigits(text, utf16Start, utf16End) < 8) {
                continue;
            }
            int cpStart = lastCp + text.codePointCount(lastUtf16, utf16Start);
            int cpEnd = cpStart + text.codePointCount(utf16Start, utf16End);
            lastUtf16 = utf16End;
            lastCp = cpEnd;
            if (cpEnd > cpStart) {
                out.add(new MaskSpan(cpStart, cpEnd, category));
            }
        }
    }

    private static int countAsciiDigits(String text, int start, int end) {
        int digits = 0;
        for (int i = start; i < end; i++) {
            char c = text.charAt(i);
            if (c >= '0' && c <= '9') {
                digits++;
            }
        }
        return digits;
    }

    private static List<MaskSpan> unionAndSplitAroundNewlines(String text, List<MaskSpan> rawSpans) {
        if (rawSpans.isEmpty()) {
            return List.of();
        }
        List<MaskSpan> sorted = new ArrayList<>(rawSpans);
        sorted.sort(Comparator.comparingInt(MaskSpan::startCp).thenComparingInt(MaskSpan::endCp));

        List<MaskSpan> unioned = new ArrayList<>();
        int curStart = sorted.getFirst().startCp();
        int curEnd = sorted.getFirst().endCp();
        String curCat = sorted.getFirst().category();
        for (int i = 1; i < sorted.size(); i++) {
            MaskSpan next = sorted.get(i);
            if (next.startCp() <= curEnd) {
                if (next.endCp() > curEnd) {
                    curEnd = next.endCp();
                }
                if (!curCat.equals(next.category())) {
                    curCat = "MIXED";
                }
            } else {
                unioned.add(new MaskSpan(curStart, curEnd, curCat));
                curStart = next.startCp();
                curEnd = next.endCp();
                curCat = next.category();
            }
        }
        unioned.add(new MaskSpan(curStart, curEnd, curCat));

        int[] codePoints = text.codePoints().toArray();
        List<MaskSpan> finalSpans = new ArrayList<>(unioned.size());
        for (MaskSpan span : unioned) {
            int segStart = span.startCp();
            for (int cpIdx = span.startCp(); cpIdx < span.endCp(); cpIdx++) {
                if (codePoints[cpIdx] == '\n') {
                    if (cpIdx > segStart) {
                        finalSpans.add(new MaskSpan(segStart, cpIdx, span.category()));
                    }
                    segStart = cpIdx + 1;
                }
            }
            if (span.endCp() > segStart) {
                finalSpans.add(new MaskSpan(segStart, span.endCp(), span.category()));
            }
        }
        return List.copyOf(finalSpans);
    }

    private static String applyMasks(String text, List<MaskSpan> spans) {
        if (spans.isEmpty()) {
            return text;
        }
        int[] cps = text.codePoints().toArray();
        for (MaskSpan span : spans) {
            for (int idx = span.startCp(); idx < span.endCp(); idx++) {
                if (cps[idx] != '\n') {
                    cps[idx] = MASK_CODE_POINT;
                }
            }
        }
        return new String(cps, 0, cps.length);
    }

    private static RedactedWindow buildBoundedWindow(
            String redactedFull,
            int totalCp,
            int maxWindowCp,
            List<MaskSpan> mergedMasks) {
        int[] cps = redactedFull.codePoints().toArray();
        int baseOffsetCp = findFirstProfessionalLineOffset(cps);
        if (baseOffsetCp >= totalCp) {
            baseOffsetCp = 0;
        }
        boolean skippedOversized = false;

        // Loop past ANY number of consecutive unsplittable oversized tokens per AI-PIPELINE-DESIGN.md:37 (MEDIUM-1).
        while (baseOffsetCp < totalCp) {
            int remaining = totalCp - baseOffsetCp;
            if (remaining <= maxWindowCp) {
                String window = TextNormalizer.sliceByCodePoints(redactedFull, baseOffsetCp, totalCp);
                return new RedactedWindow(redactedFull, window, baseOffsetCp, remaining, skippedOversized, mergedMasks);
            }
            int limitEnd = baseOffsetCp + maxWindowCp;
            int cutEnd = limitEnd;
            if (!Character.isWhitespace(cps[cutEnd]) && !Character.isWhitespace(cps[cutEnd - 1])) {
                int back = cutEnd - 1;
                while (back > baseOffsetCp && !Character.isWhitespace(cps[back])) {
                    back--;
                }
                if (back > baseOffsetCp) {
                    cutEnd = back;
                } else {
                    // Entire [baseOffsetCp, limitEnd] lies inside one unsplittable oversized token: skip past it!
                    skippedOversized = true;
                    int nextStart = limitEnd;
                    while (nextStart < totalCp && !Character.isWhitespace(cps[nextStart])) {
                        nextStart++;
                    }
                    while (nextStart < totalCp && Character.isWhitespace(cps[nextStart])) {
                        nextStart++;
                    }
                    baseOffsetCp = nextStart;
                    continue;
                }
            }
            String window = TextNormalizer.sliceByCodePoints(redactedFull, baseOffsetCp, cutEnd);
            int windowCp = cutEnd - baseOffsetCp;
            return new RedactedWindow(redactedFull, window, baseOffsetCp, windowCp, true, mergedMasks);
        }
        return new RedactedWindow(redactedFull, "", totalCp, 0, true, mergedMasks);
    }

    private static int findFirstProfessionalLineOffset(int[] cps) {
        int lineStart = 0;
        for (int i = 0; i <= cps.length; i++) {
            if (i == cps.length || cps[i] == '\n') {
                if (lineHasUnmaskedAlnum(cps, lineStart, i)) {
                    return lineStart;
                }
                lineStart = i + 1;
            }
        }
        return 0;
    }

    private static boolean lineHasUnmaskedAlnum(int[] cps, int start, int end) {
        for (int i = start; i < end; i++) {
            int cp = cps[i];
            if (cp != MASK_CODE_POINT
                    && (Character.isLetter(cp) || Character.getType(cp) == Character.DECIMAL_DIGIT_NUMBER)) {
                return true;
            }
        }
        return false;
    }
}
