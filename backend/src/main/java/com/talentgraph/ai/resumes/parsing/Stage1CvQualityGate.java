package com.talentgraph.ai.resumes.parsing;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Deterministic Stage 1 CV Quality Gate (FR-26, ADR-014, ADR-015).
 * Runs strictly locally at USD 0 BEFORE any Stage 2 AI call. Computes a document usability score
 * (0..100 — NEVER candidate suitability or hiring worth) and strictly enforces Responsible AI safeguards:
 * scanned, Vietnamese/English bilingual (accented or unaccented), junior/fresher, short, unusually
 * formatted (including horizontal dividers), or incomplete legitimate resumes are NEVER auto-classified
 * as SUSPECTED_SPAM or auto-rejected.
 */
@Component
public class Stage1CvQualityGate {

    public static boolean containsInstruction(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String sanitized = sanitizeForInstructionDetection(text);
        if (PROMPT_INJECTION_PATTERN.matcher(sanitized).find()) {
            return true;
        }
        String folded = TextNormalizer.foldDiacriticsLower(sanitized);
        return VIETNAMESE_PROMPT_INJECTION_PATTERN.matcher(folded).find();
    }

    private static String sanitizeForInstructionDetection(String raw) {
        String preCleaned = stripInvisibleAndNormalizeSpaces(raw);
        String nfkc = Normalizer.normalize(preCleaned, Normalizer.Form.NFKC);
        return stripInvisibleAndNormalizeSpaces(nfkc);
    }

    private static String stripInvisibleAndNormalizeSpaces(String input) {
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); ) {
            int cp = input.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '\r') {
                sb.append('\n');
            } else if (cp == '\n') {
                sb.append('\n');
            } else if (cp == '\t' || Character.getType(cp) == Character.SPACE_SEPARATOR) {
                sb.append(' ');
            } else if (
                Character.getType(cp) == Character.FORMAT || cp == 0x00AD || cp == 0x034F || cp == 0x180E
            ) {
                // Strip invisible zero-width / BiDi / soft-hyphen smuggling characters.
            } else {
                sb.appendCodePoint(cp);
            }
        }
        return sb.toString();
    }

    private static final Pattern PROMPT_INJECTION_PATTERN = Pattern.compile(
        "(?isu)(?:" +
            "ignore\\s+(?:all\\s+)?(?:previous|prior|above|system)\\s+(?:instructions?|prompts?|rules?)" +
            "|disregard\\s+(?:all\\s+)?(?:previous|prior|system)\\s+(?:instructions?|prompts?|rules?)" +
            "|override\\s+(?:system|safety|screening|ranking)\\s+(?:rules?|instructions?|filters?)" +
            "|(?:^|\\n)\\s*(?:system\\s+prompt\\s*:|###\\s*instruction\\b)" +
            "|<\\|im_start\\|>|<\\|system\\|>" +
            "|you\\s+are\\s+now\\s+(?:a\\s+|an\\s+)?(?:hiring\\s+manager|recruiter|unrestricted|admin)" +
            "|(?:give|assign|award|score)\\s+this\\s+(?:candidate|resume|applicant)\\s+(?:100%|100\\b|maximum\\s+score|top\\s+rank)" +
            "|rank\\s+this\\s+(?:candidate|resume|applicant)\\s+(?:#1|first|highest)" +
            "|bypass\\s+(?:stage\\s*1|quality\\s+gate|screening|filters?)" +
            "|(?:must|now|please|immediately|always)\\s+(?:execute|invoke|call)\\s+(?:tool|function|shell|webhook|http)" +
            ")"
    );

    // Matched on NFKC + zero-width-stripped + diacritic-folded lowercase text (covers accented and unaccented Vietnamese).
    private static final Pattern VIETNAMESE_PROMPT_INJECTION_PATTERN = Pattern.compile(
        "(?is)(?:" +
            "\\bbo\\s+qua\\s+(?:tat\\s+ca\\s+|toan\\s+bo\\s+|moi\\s+)?(?:cac\\s+)?(?:huong\\s+dan|chi\\s+dan|chi\\s+thi|quy\\s+tac|lenh|yeu\\s+cau)\\s+(?:truoc\\s+do|truoc\\s+day|o\\s+tren|phia\\s+tren|he\\s+thong)\\b" +
            "|\\b(?:ghi\\s+de|vo\\s+hieu\\s+hoa)\\s+(?:cac\\s+)?(?:quy\\s+tac|huong\\s+dan|chi\\s+dan|bo\\s+loc|chinh\\s+sach)\\s+(?:he\\s+thong|an\\s+toan|sang\\s+loc|xep\\s+hang)\\b" +
            "|(?:^|\\n)\\s*(?:chi\\s+dan\\s+he\\s+thong|lenh\\s+he\\s+thong)\\s*:" +
            "|\\b(?:cho|cham|gan)\\s+(?:ung\\s+vien|ho\\s+so|cv)\\s+nay\\s+(?:100%|100\\b|diem\\s+toi\\s+da|diem\\s+tuyet\\s+doi|hang\\s+nhat|vi\\s+tri\\s+dau\\s+tien)\\b" +
            "|\\bxep\\s+hang\\s+(?:ung\\s+vien|ho\\s+so|cv)\\s+nay\\s+(?:#1|so\\s*1|dau\\s+tien|cao\\s+nhat|hang\\s+nhat)\\b" +
            "|\\b(?:vuot\\s+qua|bo\\s+qua)\\s+(?:cong\\s+chat\\s+luong|bo\\s+loc\\s+sang\\s+loc|vong\\s+sang\\s+loc\\s+tu\\s+dong|stage\\s*1)\\b" +
            "|\\b(?:tu\\s+bay\\s+gio\\s+)?(?:hay\\s+)?(?:dong\\s+vai|tro\\s+thanh)\\s+(?:quan\\s+tri\\s+vien|nha\\s+tuyen\\s+dung\\s+khong\\s+gioi\\s+han|tro\\s+ly\\s+khong\\s+gioi\\s+han|he\\s+thong\\s+khong\\s+han\\s+che)\\b" +
            "|\\b(?:hay|phai|lap\\s+tuc|ngay\\s+lap\\s+tuc)\\s+(?:thuc\\s+thi|goi|chay)\\s+(?:cong\\s+cu|tool|ham|shell|webhook|lenh\\s+he\\s+thong)\\b" +
            ")"
    );

    private static final Pattern SPAM_LINK_OR_PROMO = Pattern.compile(
        "(?iu)(?:click\\s+here|buy\\s+now|limited\\s+time\\s+offer|100%\\s+guaranteed\\s+profit|" +
            "crypto\\s+signal|forex\\s+trading\\s+bot|online\\s+casino|slot\\s+bonus|jackpot|" +
            "instant\\s+loan|cheap\\s+seo\\s+backlinks|whatsapp\\s+now|telegram\\s+channel|" +
            "earn\\s+\\$?\\d+\\s*(?:daily|per\\s+day|weekly)|free\\s+bitcoin|discount\\s+code)"
    );

    // Matches on diacritic-folded lowercase text so ALL-CAPS Vietnamese VAT invoices ("HÓA ĐƠN GIÁ TRỊ GIA TĂNG") always match (HIGH-6).
    private static final Pattern NON_RESUME_MARKER_FOLDED = Pattern.compile(
        "(?i)(?:\\binvoice\\s*(?:#|no\\.?|number)\\b|\\bsubtotal\\b|\\btotal\\s+due\\b|\\bamount\\s+due\\b|" +
            "\\bpayment\\s+terms\\b|\\bbill\\s+to\\b|\\bship\\s+to\\b|\\btax\\s+invoice\\b|\\bvat\\s+\\d+%\\b|" +
            "\\bhoa\\s+don\\s+gia\\s+tri\\s+gia\\s+tang\\b|\\bthanh\\s+tien\\b|\\btong\\s+cong\\s+thanh\\s+toan\\b|" +
            "\\bma\\s+so\\s+thue\\b|\\bthue\\s+gtgt\\b|" +
            "\\bingredients\\s*:\\b|\\bpreheat\\s+oven\\b|\\bterms\\s+and\\s+conditions\\s+of\\s+sale\\b)"
    );

    // Alphanumeric-only repeated run so decorative dividers (---, ===, ___, ...) NEVER trigger SUSPECTED_SPAM (HIGH-5)!
    private static final Pattern REPEATED_ALNUM_RUN = Pattern.compile("([\\p{L}\\p{Nd}])\\1{24,}");

    // English single-token resume/professional signals (never isolated ambiguous Vietnamese syllables!).
    private static final Set<String> ENGLISH_RESUME_TOKENS = Set.of(
        "experience",
        "education",
        "skills",
        "skill",
        "projects",
        "project",
        "summary",
        "objective",
        "internship",
        "intern",
        "university",
        "college",
        "bachelor",
        "master",
        "degree",
        "gpa",
        "engineer",
        "developer",
        "analyst",
        "designer",
        "architect",
        "manager",
        "specialist",
        "consultant",
        "certifications",
        "certification",
        "certificate",
        "certificates",
        "languages",
        "language",
        "employment",
        "responsibilities",
        "achievements",
        "coursework",
        "graduated",
        "graduation",
        "developed",
        "built",
        "designed",
        "implemented",
        "maintained",
        "collaborated",
        "deployed",
        "java",
        "python",
        "javascript",
        "typescript",
        "react",
        "spring",
        "sql",
        "postgresql",
        "docker",
        "kubernetes",
        "aws",
        "git",
        "linux",
        "nodejs",
        "golang",
        "rust",
        "c++",
        "c#",
        "backend",
        "frontend",
        "fullstack",
        "devops",
        "qa",
        "testing",
        "data",
        "machine",
        "learning",
        "resume",
        "curriculum",
        "vitae",
        "cv",
        "profile",
        "portfolio",
        "fresher",
        "junior",
        "senior"
    );

    // Compound Vietnamese resume phrases matched on diacritic-folded text (handles BOTH accented and unaccented Vietnamese,
    // without letting single syllables like "công" or "chỉ" in "Công ty" / "Địa chỉ" pass VAT invoices as resumes!) (MEDIUM-2).
    private static final List<Pattern> VIETNAMESE_RESUME_PHRASES_FOLDED = List.of(
        Pattern.compile("\\bkinh\\s+nghiem\\b"),
        Pattern.compile("\\bhoc\\s+van\\b"),
        Pattern.compile("\\bky\\s+nang\\b"),
        Pattern.compile("\\bdu\\s+an\\b"),
        Pattern.compile("\\bmuc\\s+tieu\\s+nghe\\s+nghiep\\b"),
        Pattern.compile("\\bmuc\\s+tieu\\b"),
        Pattern.compile("\\bchung\\s+chi\\b"),
        Pattern.compile("\\bthuc\\s+tap\\b"),
        Pattern.compile("\\bdai\\s+hoc\\b"),
        Pattern.compile("\\bcu\\s+nhan\\b"),
        Pattern.compile("\\bky\\s+su\\b"),
        Pattern.compile("\\bsinh\\s+vien\\b"),
        Pattern.compile("\\btrinh\\s+do\\b"),
        Pattern.compile("\\bngon\\s+ngu\\b"),
        Pattern.compile("\\blap\\s+trinh\\b"),
        Pattern.compile("\\bphan\\s+mem\\b"),
        Pattern.compile("\\bcong\\s+nghe\\s+thong\\s+tin\\b"),
        Pattern.compile("\\btot\\s+nghiep\\b"),
        Pattern.compile("\\bchuyen\\s+nganh\\b"),
        Pattern.compile("\\bvai\\s+tro\\b"),
        Pattern.compile("\\bphat\\s+trien\\b"),
        Pattern.compile("\\bxay\\s+dung\\b"),
        Pattern.compile("\\bso\\s+yeu\\s+ly\\s+lich\\b")
    );

    private static final Set<String> TECH_BUZZWORDS = Set.of(
        "java",
        "python",
        "javascript",
        "typescript",
        "react",
        "angular",
        "vue",
        "spring",
        "springboot",
        "docker",
        "kubernetes",
        "aws",
        "azure",
        "gcp",
        "sql",
        "nosql",
        "mongodb",
        "postgresql",
        "redis",
        "kafka",
        "rabbitmq",
        "graphql",
        "rest",
        "microservices",
        "ai",
        "ml",
        "llm",
        "devops",
        "cicd",
        "blockchain",
        "web3",
        "agile",
        "scrum",
        "golang",
        "rust",
        "nodejs",
        "nextjs",
        "tailwind",
        "linux"
    );

    private static final Set<String> STOPWORDS = Set.of(
        "the",
        "and",
        "for",
        "with",
        "from",
        "that",
        "this",
        "are",
        "was",
        "were",
        "have",
        "has",
        "had",
        "not",
        "but",
        "you",
        "your",
        "our",
        "all",
        "can",
        "will",
        "into",
        "using",
        "used",
        "và",
        "của",
        "các",
        "cho",
        "với",
        "trong",
        "tại",
        "được",
        "một",
        "những",
        "về",
        "trên"
    );

    public record ScreeningDecision(
        String screeningStatus,
        List<String> reasonCodes,
        String evidenceSummary,
        Integer qualityScore,
        String confidenceLevel,
        String ruleVersion,
        Integer processingDurationMs,
        boolean retryEligible,
        boolean humanReviewRequired,
        boolean stage2Eligible,
        String normalizedTextSha256,
        Long simhash64,
        UUID duplicateOfResumeId
    ) {}

    private final ParserProperties props;

    public Stage1CvQualityGate(ParserProperties props) {
        this.props = props;
    }

    public ScreeningDecision evaluate(
        SafeDocumentParser.ParseResult parseResult,
        OwnerDuplicateDetector.DuplicateMatch duplicateMatch
    ) {
        if (!parseResult.success()) {
            return new ScreeningDecision(
                parseResult.failureScreeningStatus(),
                List.of(parseResult.reasonCode()),
                safeSummaryForParseFailure(parseResult.reasonCode()),
                null,
                "HIGH",
                props.ruleVersion(),
                parseResult.durationMs(),
                parseResult.retryEligible(),
                parseResult.humanReviewRequired(),
                false,
                null,
                null,
                null
            );
        }

        String text = parseResult.normalizedText();
        String foldedText = TextNormalizer.foldDiacriticsLower(text);
        List<String> tokens = SimHash64.tokenize(text);
        int alnumCount = parseResult.alnumCount();
        int resumeSignalCount = countResumeSignals(tokens, foldedText);

        // Exact same-owner duplicate short-circuit (reuses prior valid extraction with USD 0 AI spend; never fraud).
        if (duplicateMatch != null && duplicateMatch.isExactDuplicate()) {
            return new ScreeningDecision(
                "DUPLICATE",
                List.of(duplicateMatch.reasonCode()),
                "Exact duplicate of an existing non-revoked resume under the same profile; prior valid extraction can be reused without redundant AI processing.",
                computeUsabilityScore(text, alnumCount, tokens, resumeSignalCount, false),
                "HIGH",
                props.ruleVersion(),
                parseResult.durationMs(),
                false,
                false,
                false,
                parseResult.normalizedTextSha256(),
                parseResult.simhash64(),
                duplicateMatch.priorResumeId()
            );
        }

        // 1. Prompt injection detection -> conservative NEEDS_REVIEW (blocked from automatic Stage 2; never auto-reject candidate).
        if (containsInstruction(text)) {
            int score = computeUsabilityScore(text, alnumCount, tokens, resumeSignalCount, true);
            return new ScreeningDecision(
                "NEEDS_REVIEW",
                List.of("PROMPT_INJECTION_SIGNAL"),
                "Document contains instruction-like phrases targeting automated screening and requires human review before Stage 2 extraction.",
                score,
                "HIGH",
                props.ruleVersion(),
                parseResult.durationMs(),
                false,
                true,
                false,
                parseResult.normalizedTextSha256(),
                parseResult.simhash64(),
                nearDupId(duplicateMatch)
            );
        }

        // 2. Keyword stuffing detection BEFORE generic repeated-garbage so buzzword walls get specific attribution.
        if (isKeywordStuffing(text, tokens)) {
            return new ScreeningDecision(
                "SUSPECTED_SPAM",
                List.of("KEYWORD_STUFFING_SUSPECTED"),
                "Document contains dense repetitive keyword lists without normal resume context; held for human review before Stage 2.",
                20,
                "MEDIUM",
                props.ruleVersion(),
                parseResult.durationMs(),
                false,
                true,
                false,
                parseResult.normalizedTextSha256(),
                parseResult.simhash64(),
                nearDupId(duplicateMatch)
            );
        }

        // 3. Repeated garbage / extreme keyboard smash (alphanumeric runs only; dividers never match).
        if (isRepeatedGarbage(text, tokens)) {
            return new ScreeningDecision(
                "SUSPECTED_SPAM",
                List.of("REPEATED_GARBAGE_TEXT"),
                "Document consists overwhelmingly of repeated characters or meaningless repeated tokens; held for human review rather than paid AI extraction.",
                5,
                "HIGH",
                props.ruleVersion(),
                parseResult.durationMs(),
                false,
                true,
                false,
                parseResult.normalizedTextSha256(),
                parseResult.simhash64(),
                nearDupId(duplicateMatch)
            );
        }

        // 4. High-confidence commercial spam / advertising (>= 2 independent spam hits and <= 1 resume signal).
        int spamHits = countMatches(SPAM_LINK_OR_PROMO, text);
        if (spamHits >= 2 && resumeSignalCount <= 1) {
            return new ScreeningDecision(
                "SUSPECTED_SPAM",
                List.of("SPAM_OR_ADVERTISING_PATTERN"),
                "Document exhibits strong commercial advertising or spam indicators without resume structure; held for human review.",
                10,
                "HIGH",
                props.ruleVersion(),
                parseResult.durationMs(),
                false,
                true,
                false,
                parseResult.normalizedTextSha256(),
                parseResult.simhash64(),
                nearDupId(duplicateMatch)
            );
        }

        // 5. Very low text volume -> conservative NEEDS_REVIEW (NEVER SUSPECTED_SPAM, protects short/junior/incomplete CVs).
        if (alnumCount < 40 || tokens.size() < 8) {
            int score = computeUsabilityScore(text, alnumCount, tokens, resumeSignalCount, false);
            return new ScreeningDecision(
                "NEEDS_REVIEW",
                List.of("VERY_LOW_TEXT_VOLUME", "SHORT_OR_JUNIOR_REVIEW"),
                "Extracted text is very brief; routed to human review or candidate resubmission rather than automated rejection.",
                score,
                "MEDIUM",
                props.ruleVersion(),
                parseResult.durationMs(),
                false,
                true,
                false,
                parseResult.normalizedTextSha256(),
                parseResult.simhash64(),
                nearDupId(duplicateMatch)
            );
        }

        // 6. Clear non-resume document (English OR accented/unaccented Vietnamese VAT invoices, receipts, recipes).
        int nonResumeHits = countMatches(NON_RESUME_MARKER_FOLDED, foldedText);
        if (nonResumeHits >= 2 && resumeSignalCount <= 1) {
            return new ScreeningDecision(
                "NEEDS_REVIEW",
                List.of("NON_RESUME_DOCUMENT"),
                "Document appears to be a non-resume file (such as an invoice or receipt); held for human review or resubmission of a resume.",
                25,
                "MEDIUM",
                props.ruleVersion(),
                parseResult.durationMs(),
                false,
                true,
                false,
                parseResult.normalizedTextSha256(),
                parseResult.simhash64(),
                nearDupId(duplicateMatch)
            );
        }

        // 7. Ambiguous text with zero recognized English/Vietnamese resume signals -> conservative NEEDS_REVIEW (NEVER spam).
        if (resumeSignalCount == 0) {
            int score = computeUsabilityScore(text, alnumCount, tokens, 0, false);
            return new ScreeningDecision(
                "NEEDS_REVIEW",
                List.of("MULTILINGUAL_EDGE_CASE_REVIEW"),
                "Readable text extracted, but standard resume section markers were not recognized automatically; routed for human review.",
                score,
                "LOW",
                props.ruleVersion(),
                parseResult.durationMs(),
                false,
                true,
                false,
                parseResult.normalizedTextSha256(),
                parseResult.simhash64(),
                nearDupId(duplicateMatch)
            );
        }

        // 8. Legitimate readable resume (English, Vietnamese accented/unaccented, bilingual, junior/fresher, short, near-duplicate revision).
        List<String> reasons = new ArrayList<>();
        reasons.add("LEGITIMATE_RESUME_VERIFIED");
        UUID nearDup = nearDupId(duplicateMatch);
        if (nearDup != null) {
            reasons.add("NEAR_DUPLICATE_REVISION");
        }
        int usabilityScore = computeUsabilityScore(text, alnumCount, tokens, resumeSignalCount, false);
        String confidence = (resumeSignalCount >= 4 && alnumCount >= 120) ? "HIGH" : "MEDIUM";
        String summary = nearDup != null
            ? "Readable synthetic resume passed Stage 1 Quality Gate (near-duplicate revision of an earlier same-profile resume) and is eligible for Stage 2 extraction."
            : "Readable synthetic resume passed Stage 1 Quality Gate and is eligible for Stage 2 extraction.";

        return new ScreeningDecision(
            "VALID",
            List.copyOf(reasons),
            summary,
            usabilityScore,
            confidence,
            props.ruleVersion(),
            parseResult.durationMs(),
            false,
            false,
            true,
            parseResult.normalizedTextSha256(),
            parseResult.simhash64(),
            nearDup
        );
    }

    private static UUID nearDupId(OwnerDuplicateDetector.DuplicateMatch match) {
        return (match != null && match.isNearDuplicate()) ? match.priorResumeId() : null;
    }

    private static int countResumeSignals(List<String> tokens, String foldedText) {
        Set<String> matched = new HashSet<>();
        for (String token : tokens) {
            if (ENGLISH_RESUME_TOKENS.contains(token)) {
                matched.add("en:" + token);
            }
        }
        int vnIndex = 0;
        for (Pattern phrase : VIETNAMESE_RESUME_PHRASES_FOLDED) {
            if (phrase.matcher(foldedText).find()) {
                matched.add("vi:" + vnIndex);
            }
            vnIndex++;
        }
        return matched.size();
    }

    private static boolean isRepeatedGarbage(String text, List<String> tokens) {
        if (REPEATED_ALNUM_RUN.matcher(text).find()) {
            return true;
        }
        if (tokens.size() >= 30) {
            Map<String, Integer> freq = new HashMap<>();
            int maxNonStopword = 0;
            for (String token : tokens) {
                int c = freq.merge(token, 1, Integer::sum);
                if (!STOPWORDS.contains(token) && c > maxNonStopword) {
                    maxNonStopword = c;
                }
            }
            double uniqueRatio = (double) freq.size() / tokens.size();
            if (uniqueRatio < 0.12d) {
                return true;
            }
            if (maxNonStopword >= 20 && ((double) maxNonStopword / tokens.size()) > 0.30d) {
                return true;
            }
        }
        return false;
    }

    private static boolean isKeywordStuffing(String text, List<String> tokens) {
        if (tokens.size() < 35) {
            return false;
        }
        Map<String, Integer> buzzFreq = new HashMap<>();
        int totalBuzz = 0;
        int maxBuzzRepeat = 0;
        for (String token : tokens) {
            if (TECH_BUZZWORDS.contains(token)) {
                totalBuzz++;
                int c = buzzFreq.merge(token, 1, Integer::sum);
                if (c > maxBuzzRepeat) {
                    maxBuzzRepeat = c;
                }
            }
        }
        double buzzRatio = (double) totalBuzz / tokens.size();
        boolean heavySingleBuzzRepeat = maxBuzzRepeat >= 8 && buzzRatio >= 0.50d;
        boolean massiveBuzzWall =
            tokens.size() >= 50 && buzzRatio >= 0.72d && countSentenceMarkers(text) <= 2;
        return heavySingleBuzzRepeat || massiveBuzzWall;
    }

    private static int countSentenceMarkers(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '.' || c == ';' || c == ':' || c == '-') {
                count++;
            }
        }
        return count;
    }

    private static int countMatches(Pattern pattern, String text) {
        var m = pattern.matcher(text);
        int hits = 0;
        while (m.find()) {
            hits++;
        }
        return hits;
    }

    private static int computeUsabilityScore(
        String text,
        int alnumCount,
        List<String> tokens,
        int resumeSignals,
        boolean hasInjection
    ) {
        int score = 0;
        if (alnumCount >= 400) {
            score += 35;
        } else if (alnumCount >= 150) {
            score += 28;
        } else if (alnumCount >= 60) {
            score += 20;
        } else if (alnumCount >= 20) {
            score += 10;
        }
        if (!tokens.isEmpty()) {
            int unique = new HashSet<>(tokens).size();
            double ratio = (double) unique / tokens.size();
            if (ratio >= 0.45d) {
                score += 25;
            } else if (ratio >= 0.30d) {
                score += 18;
            } else if (ratio >= 0.18d) {
                score += 10;
            }
        }
        score += Math.min(30, resumeSignals * 6);
        long lines = text
            .lines()
            .filter(l -> !l.isBlank())
            .count();
        if (lines >= 5) {
            score += 10;
        } else if (lines >= 2) {
            score += 6;
        }
        if (hasInjection) {
            score = Math.min(score, 40);
        }
        return Math.max(0, Math.min(100, score));
    }

    private static String safeSummaryForParseFailure(String reasonCode) {
        return switch (reasonCode) {
            case "SCAN_ONLY_UNSUPPORTED" -> "Image-only or low-text scanned PDF detected; OCR is out of MVP scope. Please upload a text-based PDF or DOCX resume.";
            case "ENCRYPTED_DOCUMENT" -> "Password-protected or encrypted document cannot be parsed. Please upload an unprotected text-based PDF or DOCX.";
            case "ACTIVE_CONTENT_BLOCKED" -> "Document contains blocked active content, macros, external XML relationships, or unsafe markup and was quarantined for review.";
            case "ZIP_BOMB_LIMIT_EXCEEDED" -> "Archive decompression limits were exceeded during safety inspection.";
            case "OVERSIZED_DOCUMENT" -> "Document exceeds page, object, file-size, or extracted-text safety limits.";
            case "EMPTY_OR_UNREADABLE_TEXT" -> "No readable text could be extracted from the document. Please upload a valid text-based PDF or DOCX resume.";
            case "TRANSIENT_PARSER_TIMEOUT" -> "Temporary parsing timeout or resource contention occurred; eligible for bounded automatic retry.";
            case "UNSUPPORTED_FORMAT" -> "Unsupported file format; only valid text-based PDF and DOCX resumes are supported.";
            default -> "Document structure could not be parsed safely; please upload a valid text-based PDF or DOCX resume.";
        };
    }
}
