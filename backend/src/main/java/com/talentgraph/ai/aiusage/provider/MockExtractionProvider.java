package com.talentgraph.ai.aiusage.provider;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.talentgraph.ai.aiusage.config.AiProviderProperties;
import com.talentgraph.ai.shared.ports.AiExecutionTier;
import com.talentgraph.ai.shared.ports.ExtractionProviderPort.ExtractionRequest;
import com.talentgraph.ai.shared.ports.ExtractionProviderPort.ExtractionResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Package-private deterministic zero-cost local mock extraction provider conforming to TG-007.
 * Invoked exclusively via {@link TieredAiProviderGateway} after {@link AiDispatchGate} approval.
 */
@Component
class MockExtractionProvider {

    static final String PROVIDER_ID = "mock";
    static final String MODEL_VERSION = "mock:extract-v1";
    private static final char MASK_CHAR = '\u2588';
    private static final int MAX_SUGGESTIONS = 100;
    private static final int MAX_VALUE_CODE_POINTS = 200;
    private static final int MAX_QUOTE_CODE_POINTS = 512;

    private static final List<String> ALL_FACT_TYPES = List.of(
        "SKILL",
        "EXPERIENCE",
        "EDUCATION",
        "PROJECT",
        "CERTIFICATE",
        "LANGUAGE"
    );

    private record SkillAlias(String literal, boolean caseSensitive) {}

    /**
     * Checked-in literal skill aliases sorted longest-first at initialization so multi-word and
     * superset names consume their span before shorter aliases. "Go" is matched case-sensitively
     * to avoid false positives on lowercase English prose ("go-to-market", "ready to go live").
     */
    private static final List<SkillAlias> SKILL_ALIASES_LONGEST_FIRST = buildSortedAliases(
        List.of(
            ci("Spring Framework"),
            ci("Spring Boot"),
            ci("springboot"),
            ci("PostgreSQL"),
            ci("postgres"),
            ci("JavaScript"),
            ci("TypeScript"),
            ci("Tailwind CSS"),
            ci("REST APIs"),
            ci("REST API"),
            ci("Kubernetes"),
            ci("Prometheus"),
            ci("RabbitMQ"),
            ci("GraphQL"),
            ci("FastAPI"),
            ci("Angular"),
            ci("Terraform"),
            ci("Grafana"),
            ci("Node.js"),
            ci("Next.js"),
            ci("Golang"),
            ci("Flyway"),
            ci("Docker"),
            ci("Python"),
            ci("Gradle"),
            ci("MySQL"),
            ci("Redis"),
            ci("React"),
            ci("Maven"),
            ci("JUnit"),
            ci("Linux"),
            ci("Kafka"),
            ci("Django"),
            ci("Nginx"),
            ci("HTML5"),
            ci("CSS3"),
            ci("CI/CD"),
            ci("Java"),
            ci("HTML"),
            ci("Vite"),
            ci("Rust"),
            ci("WCAG"),
            ci("SQL"),
            ci("Git"),
            ci("AWS"),
            ci("CSS"),
            ci("Vue"),
            ci("C++"),
            ci("C#"),
            new SkillAlias("Go", true),
            ci("js")
        )
    );

    private static final Pattern SECTION_LINE_PATTERN = Pattern.compile(
        "(?i)^\\s*(?:[-*•]\\s*)?(work\\s+experience|professional\\s+experience|experience|projects?|education|certifications?|certificates?|languages?)\\s*:\\s*(.+)$"
    );

    private final ObjectMapper objectMapper;
    private final AiProviderProperties providerProps;

    MockExtractionProvider(ObjectMapper objectMapper, AiProviderProperties providerProps) {
        this.objectMapper = objectMapper;
        this.providerProps = providerProps;
    }

    ExtractionResponse extract(ExtractionRequest request, AiExecutionTier executionTier) {
        String window = request.redactedWindowText();
        String[] lines = window.split("\n", -1);

        List<CandidateSuggestion> suggestions = new ArrayList<>();
        Set<String> seenKeys = new LinkedHashSet<>();

        for (
            int lineIndex = 0;
            lineIndex < lines.length && suggestions.size() < MAX_SUGGESTIONS;
            lineIndex++
        ) {
            String line = lines[lineIndex];
            if (line.isBlank()) {
                continue;
            }
            List<LocatedSuggestion> lineSuggestions = new ArrayList<>();
            extractSectionFact(line, lineIndex, seenKeys, lineSuggestions);
            extractSkillFacts(line, lineIndex, seenKeys, lineSuggestions);

            lineSuggestions.sort(Comparator.comparingInt(LocatedSuggestion::startUtf16));
            for (LocatedSuggestion item : lineSuggestions) {
                if (suggestions.size() >= MAX_SUGGESTIONS) {
                    break;
                }
                suggestions.add(item.suggestion());
            }
        }

        int effectiveMaxOutputTokens = Math.min(request.maxOutputTokens(), providerProps.maxOutputTokens());
        int maxAllowedBytes = Math.min(providerProps.maxResponseBytes(), effectiveMaxOutputTokens * 4);
        String json = serializeWithinLimit(suggestions, maxAllowedBytes);
        int jsonBytes = json.getBytes(StandardCharsets.UTF_8).length;
        int approxInputTokens = Math.max(1, (window.getBytes(StandardCharsets.UTF_8).length + 3) / 4);
        int outTokens = Math.min(effectiveMaxOutputTokens, Math.max(1, (jsonBytes + 3) / 4));

        return ExtractionResponse.success(
            json,
            executionTier,
            PROVIDER_ID,
            MODEL_VERSION,
            approxInputTokens,
            outTokens,
            AiCostEstimator.ZERO_USD,
            AiCostEstimator.ZERO_USD,
            false,
            null
        );
    }

    private void extractSectionFact(
        String line,
        int lineIndex,
        Set<String> seenKeys,
        List<LocatedSuggestion> out
    ) {
        Matcher matcher = SECTION_LINE_PATTERN.matcher(line);
        if (!matcher.matches()) {
            return;
        }
        String label = matcher.group(1).toLowerCase(Locale.ROOT);
        String factType = mapSectionLabel(label);
        if (factType == null) {
            return;
        }
        int rawStart = matcher.start(2);
        int rawEnd = matcher.end(2);
        String body = line.substring(rawStart, rawEnd).trim();
        if (body.isEmpty() || body.indexOf(MASK_CHAR) >= 0) {
            return;
        }
        String boundedBody = truncateVerbatim(body, MAX_VALUE_CODE_POINTS);
        if (boundedBody.isEmpty()) {
            return;
        }
        int bodyOffset = line.indexOf(boundedBody, rawStart);
        if (bodyOffset < 0) {
            return;
        }
        String quote = resolveUniqueUnmaskedQuote(line, bodyOffset, bodyOffset + boundedBody.length());
        if (quote == null) {
            return;
        }
        String dedupKey = factType + "|" + boundedBody.toLowerCase(Locale.ROOT);
        if (seenKeys.add(dedupKey)) {
            out.add(
                new LocatedSuggestion(
                    bodyOffset,
                    new CandidateSuggestion(factType, boundedBody, boundedBody, quote, lineIndex)
                )
            );
        }
    }

    private void extractSkillFacts(
        String line,
        int lineIndex,
        Set<String> seenKeys,
        List<LocatedSuggestion> out
    ) {
        boolean[] consumed = new boolean[line.length()];

        for (SkillAlias alias : SKILL_ALIASES_LONGEST_FIRST) {
            String literal = alias.literal();
            int aliasLen = literal.length();
            if (aliasLen == 0 || aliasLen > line.length()) {
                continue;
            }
            for (int idx = 0; idx <= line.length() - aliasLen; idx++) {
                if (!line.regionMatches(!alias.caseSensitive(), idx, literal, 0, aliasLen)) {
                    continue;
                }
                int end = idx + aliasLen;
                if (isAnyConsumed(consumed, idx, end)) {
                    continue;
                }
                if (!hasCleanTokenBoundaries(line, idx, end)) {
                    continue;
                }
                String matchedLiteral = line.substring(idx, end);
                if (matchedLiteral.indexOf(MASK_CHAR) >= 0) {
                    continue;
                }
                markConsumed(consumed, idx, end);

                String quote = resolveUniqueUnmaskedQuote(line, idx, end);
                if (quote == null) {
                    continue;
                }
                String dedupKey = "SKILL|" + matchedLiteral.toLowerCase(Locale.ROOT);
                if (seenKeys.add(dedupKey)) {
                    out.add(
                        new LocatedSuggestion(
                            idx,
                            new CandidateSuggestion("SKILL", matchedLiteral, matchedLiteral, quote, lineIndex)
                        )
                    );
                }
            }
        }
    }

    private String resolveUniqueUnmaskedQuote(String line, int matchStart, int matchEnd) {
        String literal = line.substring(matchStart, matchEnd);
        if (isValidUniqueQuote(line, literal)) {
            return literal;
        }

        int segStart = matchStart;
        while (segStart > 0 && line.charAt(segStart - 1) != MASK_CHAR) {
            segStart--;
        }
        int segEnd = matchEnd;
        while (segEnd < line.length() && line.charAt(segEnd) != MASK_CHAR) {
            segEnd++;
        }

        int right = matchEnd;
        for (int step = 0; step < 8 && right < segEnd; step++) {
            right = advanceToNextTokenEnd(line, right, segEnd);
            String candidate = line.substring(matchStart, right).trim();
            if (candidate.contains(literal) && isValidUniqueQuote(line, candidate)) {
                return candidate;
            }
        }

        int left = matchStart;
        right = matchEnd;
        for (int step = 0; step < 8 && (left > segStart || right < segEnd); step++) {
            if (left > segStart) {
                left = retreatToPrevTokenStart(line, left, segStart);
            }
            String candidateLeft = line.substring(left, matchEnd).trim();
            if (candidateLeft.contains(literal) && isValidUniqueQuote(line, candidateLeft)) {
                return candidateLeft;
            }
            if (right < segEnd) {
                right = advanceToNextTokenEnd(line, right, segEnd);
            }
            String candidateBoth = line.substring(left, right).trim();
            if (candidateBoth.contains(literal) && isValidUniqueQuote(line, candidateBoth)) {
                return candidateBoth;
            }
        }

        String fullSegment = line.substring(segStart, segEnd).trim();
        if (fullSegment.contains(literal) && isValidUniqueQuote(line, fullSegment)) {
            return fullSegment;
        }
        return null;
    }

    private boolean isValidUniqueQuote(String line, String quote) {
        if (quote == null || quote.isEmpty() || quote.indexOf(MASK_CHAR) >= 0) {
            return false;
        }
        int cpLen = quote.codePointCount(0, quote.length());
        if (cpLen < 1 || cpLen > MAX_QUOTE_CODE_POINTS) {
            return false;
        }
        return countLiteralOccurrences(line, quote) == 1;
    }

    private int countLiteralOccurrences(String haystack, String needle) {
        int count = 0;
        int idx = 0;
        while ((idx = haystack.indexOf(needle, idx)) >= 0) {
            count++;
            if (count > 1) {
                return count;
            }
            idx = haystack.offsetByCodePoints(idx, 1);
        }
        return count;
    }

    private int advanceToNextTokenEnd(String line, int pos, int limit) {
        int i = pos;
        while (i < limit && !Character.isLetterOrDigit(line.codePointAt(i))) {
            i += Character.charCount(line.codePointAt(i));
        }
        while (i < limit && !Character.isWhitespace(line.codePointAt(i))) {
            i += Character.charCount(line.codePointAt(i));
        }
        while (i > pos && isTrailingDelimiter(line.charAt(i - 1))) {
            i--;
        }
        return Math.max(pos + 1, Math.min(i, limit));
    }

    private int retreatToPrevTokenStart(String line, int pos, int minPos) {
        int i = pos;
        while (i > minPos && !Character.isLetterOrDigit(line.codePointBefore(i))) {
            i -= Character.charCount(line.codePointBefore(i));
        }
        while (i > minPos && !Character.isWhitespace(line.codePointBefore(i))) {
            i -= Character.charCount(line.codePointBefore(i));
        }
        return Math.max(minPos, i);
    }

    private boolean isTrailingDelimiter(char c) {
        return c == ',' || c == ';' || c == ':' || c == '.';
    }

    private boolean hasCleanTokenBoundaries(String line, int start, int end) {
        if (start > 0) {
            int before = line.codePointBefore(start);
            if (isTokenInteriorCodePoint(before)) {
                return false;
            }
            int beforeIdx = start - Character.charCount(before);
            if (
                before == '.' && beforeIdx > 0 && Character.isLetterOrDigit(line.codePointBefore(beforeIdx))
            ) {
                return false;
            }
        }
        if (end < line.length()) {
            int after = line.codePointAt(end);
            if (isTokenInteriorCodePoint(after)) {
                return false;
            }
            if (
                after == '.' &&
                end + 1 < line.length() &&
                Character.isLetterOrDigit(line.codePointAt(end + 1))
            ) {
                return false;
            }
        }
        return true;
    }

    private boolean isTokenInteriorCodePoint(int cp) {
        return Character.isLetterOrDigit(cp) || cp == '_' || cp == '+' || cp == '#' || cp == MASK_CHAR;
    }

    private boolean isAnyConsumed(boolean[] consumed, int start, int end) {
        for (int i = start; i < end; i++) {
            if (consumed[i]) {
                return true;
            }
        }
        return false;
    }

    private void markConsumed(boolean[] consumed, int start, int end) {
        for (int i = start; i < end; i++) {
            consumed[i] = true;
        }
    }

    private String truncateVerbatim(String text, int maxCodePoints) {
        int totalCp = text.codePointCount(0, text.length());
        if (totalCp <= maxCodePoints) {
            return text;
        }
        int utf16Limit = text.offsetByCodePoints(0, maxCodePoints);
        int cut = utf16Limit;
        while (cut > 0 && !Character.isWhitespace(text.codePointBefore(cut))) {
            cut -= Character.charCount(text.codePointBefore(cut));
        }
        return (cut > 0 ? text.substring(0, cut) : text.substring(0, utf16Limit)).trim();
    }

    private String mapSectionLabel(String lowerLabel) {
        if (lowerLabel.contains("experience")) {
            return "EXPERIENCE";
        }
        if (lowerLabel.startsWith("project")) {
            return "PROJECT";
        }
        if (lowerLabel.equals("education")) {
            return "EDUCATION";
        }
        if (lowerLabel.startsWith("certificat")) {
            return "CERTIFICATE";
        }
        if (lowerLabel.startsWith("language")) {
            return "LANGUAGE";
        }
        return null;
    }

    private String serializeWithinLimit(List<CandidateSuggestion> allSuggestions, int maxBytes) {
        int count = allSuggestions.size();
        while (count >= 0) {
            List<CandidateSuggestion> slice = allSuggestions.subList(0, count);
            String json = toProviderSchemaJson(slice);
            if (json.getBytes(StandardCharsets.UTF_8).length <= maxBytes || count == 0) {
                return json;
            }
            count--;
        }
        return toProviderSchemaJson(List.of());
    }

    private String toProviderSchemaJson(List<CandidateSuggestion> suggestions) {
        ObjectNode root = objectMapper.createObjectNode();
        ArrayNode suggestionArray = root.putArray("suggestions");
        Set<String> presentTypes = new LinkedHashSet<>();

        for (CandidateSuggestion s : suggestions) {
            ObjectNode node = suggestionArray.addObject();
            node.put("factType", s.factType());
            node.put("value", s.value());
            node.put("originalTerm", s.originalTerm());
            node.put("quote", s.quote());
            node.put("lineIndex", s.lineIndex());
            presentTypes.add(s.factType());
        }

        ArrayNode unknownArray = root.putArray("unknownFields");
        for (String factType : ALL_FACT_TYPES) {
            if (!presentTypes.contains(factType)) {
                unknownArray.add(factType);
            }
        }
        try {
            return objectMapper.writeValueAsString(root);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize mock extraction JSON", ex);
        }
    }

    private static SkillAlias ci(String literal) {
        return new SkillAlias(literal, false);
    }

    private static List<SkillAlias> buildSortedAliases(List<SkillAlias> raw) {
        Map<String, SkillAlias> unique = new LinkedHashMap<>();
        for (SkillAlias alias : raw) {
            unique.putIfAbsent(alias.literal().toLowerCase(Locale.ROOT), alias);
        }
        List<SkillAlias> sorted = new ArrayList<>(unique.values());
        sorted.sort(
            Comparator.comparingInt((SkillAlias a) -> a.literal().codePointCount(0, a.literal().length()))
                .reversed()
                .thenComparing(SkillAlias::literal)
        );
        return List.copyOf(sorted);
    }

    private record CandidateSuggestion(
        String factType,
        String value,
        String originalTerm,
        String quote,
        int lineIndex
    ) {}

    private record LocatedSuggestion(int startUtf16, CandidateSuggestion suggestion) {}
}
