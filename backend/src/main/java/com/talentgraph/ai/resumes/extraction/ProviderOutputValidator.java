package com.talentgraph.ai.resumes.extraction;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.talentgraph.ai.resumes.Stage2ExtractionHook.Stage2Input;
import com.talentgraph.ai.resumes.extraction.ExtractionView.Suggestion;
import com.talentgraph.ai.resumes.parsing.PiiRedactor;
import com.talentgraph.ai.resumes.parsing.Stage1CvQualityGate;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
final class ProviderOutputValidator {

    static final String SCHEMA = "extract-1",
        PROMPT = "extract-prompt-1";
    private static final int MAX_BYTES = 32_768,
        MAX_ITEMS = 100,
        MAX_TERM = 200;
    private static final Set<String> TYPES = Set.of(
        "SKILL",
        "EXPERIENCE",
        "EDUCATION",
        "PROJECT",
        "CERTIFICATE",
        "LANGUAGE"
    );
    private static final Set<String> FIELDS = Set.of(
        "factType",
        "value",
        "originalTerm",
        "quote",
        "lineIndex"
    );
    private static final Pattern SENSITIVE = Pattern.compile(
        "(?iuU)\\b(?:gender|male|female|nonbinary|transgender|sex|sexual orientation|ethnicity|religion" +
            "|nationality|disability|pregnan(?:t|cy)|race(?=\\h*[:-])|racial|diagnosis|medical condition" +
            "|health\\s+(?:status|condition|issue|problem|record|history)|mental\\s+health" +
            "|age\\h*[:-]\\h*\\d+|aged\\s+\\d+|\\d+\\s+years?\\s+old|marital status|date of birth" +
            "|giới tính|dân tộc|tôn giáo|tuổi|CONFIRMED_MISSING)\\b"
    );
    private final ObjectMapper mapper = JsonMapper.builder()
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .build();
    private final SkillTaxonomyLookup taxonomy;
    private final PiiRedactor pii;

    ProviderOutputValidator(SkillTaxonomyLookup taxonomy, PiiRedactor pii) {
        this.taxonomy = taxonomy;
        this.pii = pii;
    }

    static final class InvalidExtraction extends RuntimeException {}

    String validate(String raw, Stage2Input input, String model) throws JsonProcessingException {
        require(
            validModelVersion(model) &&
                raw != null &&
                raw.length() <= MAX_BYTES &&
                raw.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES
        );
        JsonNode root = mapper.readTree(raw);
        fields(root, Set.of("suggestions", "unknownFields"));
        JsonNode proposed = array(root, "suggestions", MAX_ITEMS);
        Set<String> unknown = new LinkedHashSet<>();
        for (JsonNode item : array(root, "unknownFields", TYPES.size())) require(unknown.add(type(item)));
        List<Suggestion> accepted = new ArrayList<>();
        resolveSuggestions(input, proposed, accepted, unknown);
        return mapper.writeValueAsString(
            new ExtractionView(
                SCHEMA,
                input.jobId(),
                input.sourceRevision(),
                PROMPT,
                model,
                taxonomyVersion(),
                accepted,
                List.copyOf(unknown)
            )
        );
    }

    private void resolveSuggestions(
        Stage2Input input,
        JsonNode proposed,
        List<Suggestion> accepted,
        Set<String> unknown
    ) {
        for (JsonNode item : proposed) {
            fields(item, FIELDS);
            String category = type(item.get("factType"));
            var result = resolve(item, category, input);
            if (result.isPresent()) accepted.add(result.get());
            else unknown.add(category);
        }
        require(proposed.isEmpty() || !accepted.isEmpty());
    }

    private Optional<Suggestion> resolve(JsonNode node, String type, Stage2Input input) {
        String value = safeText(node, "value", false),
            term = safeText(node, "originalTerm", false),
            quote = safeText(node, "quote", true);
        JsonNode index = node.get("lineIndex");
        require(index.isNull() || (index.isIntegralNumber() && index.canConvertToInt()));
        if (
            !bounded(value) || !bounded(term) || !supports(quote, value) || !supports(quote, term)
        ) return Optional.empty();
        var parsed = input.parseResult();
        var span = EvidenceOffsetResolver.resolve(
            parsed.normalizedText(),
            parsed.redactedWindow(),
            quote,
            index.isNull() ? null : index.intValue()
        );
        if (span.isEmpty()) return Optional.empty();
        if (!"SKILL".equals(type)) {
            return Optional.of(new Suggestion(type, value, term, null, null, null, List.of(span.get())));
        }
        var mapping = checkedMapping(term);
        if (!sameSkill(value, term, mapping)) return Optional.empty();
        return Optional.of(skillSuggestion(term, span.get(), mapping));
    }

    private static Suggestion skillSuggestion(
        String term,
        EvidenceOffsetResolver.Span span,
        SkillTaxonomyLookup.Mapping mapping
    ) {
        UUID id = mappedId(mapping);
        return new Suggestion(
            "SKILL",
            id == null ? term : mapping.displayName(),
            term,
            id,
            mapping.taxonomyVersion(),
            mapping.ambiguityStatus(),
            List.of(span)
        );
    }

    private boolean sameSkill(String value, String term, SkillTaxonomyLookup.Mapping mapping) {
        if (SkillTaxonomyLookup.normalize(value).equals(SkillTaxonomyLookup.normalize(term))) return true;
        UUID id = mappedId(mapping);
        return id != null && id.equals(mappedId(checkedMapping(value)));
    }

    private SkillTaxonomyLookup.Mapping checkedMapping(String term) {
        var mapping = taxonomy.lookup(term);
        require(
            mapping != null && SkillTaxonomyLookup.areCompatible(taxonomyVersion(), mapping.taxonomyVersion())
        );
        return mapping;
    }

    private static UUID mappedId(SkillTaxonomyLookup.Mapping mapping) {
        return "MAPPED".equals(mapping.ambiguityStatus()) ? mapping.canonicalSkillId() : null;
    }

    String taxonomyVersion() {
        return taxonomy.version();
    }

    static boolean validModelVersion(String model) {
        return (
            model != null &&
            !model.isBlank() &&
            model.equals(model.strip()) &&
            model.codePointCount(0, model.length()) <= MAX_TERM &&
            hasSafeCharacters(model, false)
        );
    }

    private static boolean hasSafeCharacters(String text, boolean allowLineFeed) {
        return text
            .codePoints()
            .noneMatch(
                cp ->
                    (Character.isISOControl(cp) && !(allowLineFeed && cp == '\n')) ||
                    Character.getType(cp) == Character.FORMAT ||
                    Character.getType(cp) == Character.SURROGATE
            );
    }

    private String safeText(JsonNode node, String field, boolean quote) {
        JsonNode item = node.get(field);
        require(item.isTextual());
        String text = item.textValue();
        require(
            (quote || text.equals(text.strip())) &&
                hasSafeCharacters(text, quote) &&
                !SENSITIVE.matcher(text).find() &&
                !Stage1CvQualityGate.containsInstruction(text) &&
                pii.redactAndWindow(text, 512).mergedMasks().isEmpty()
        );
        return text;
    }

    private static boolean supports(String quote, String term) {
        for (int start = quote.indexOf(term); start >= 0; start = quote.indexOf(term, start + 1)) {
            if (EvidenceOffsetResolver.cleanTokenBoundaries(quote, start, start + term.length())) return true;
        }
        return false;
    }

    private static boolean bounded(String value) {
        return (
            !value.isBlank() && !value.contains("█") && value.codePointCount(0, value.length()) <= MAX_TERM
        );
    }

    private static String type(JsonNode node) {
        require(node != null && node.isTextual() && TYPES.contains(node.textValue()));
        return node.textValue();
    }

    private static void fields(JsonNode node, Set<String> expected) {
        require(
            node != null &&
                node.isObject() &&
                node.size() == expected.size() &&
                expected.stream().allMatch(node::has)
        );
    }

    private static JsonNode array(JsonNode root, String key, int bound) {
        JsonNode values = root.get(key);
        require(values.isArray() && values.size() <= bound);
        return values;
    }

    private static void require(boolean valid) {
        if (!valid) throw new InvalidExtraction();
    }
}
