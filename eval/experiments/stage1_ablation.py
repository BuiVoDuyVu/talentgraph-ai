"""Stage 1 CV Quality Gate Without-vs-With Ablation (FR-33, NFR-11, NFR-12, TG-041)."""

from __future__ import annotations

import hashlib
import math
import re
import struct
import time
from typing import Any, Final, Mapping, Sequence
import unicodedata

from eval.metrics.ranking import VALID_SPLITS
from eval.metrics.screening import evaluate_stage1_screening
from eval.taxonomy.normalizer import is_safe_trimmed_string

STAGE1_RULE_VERSION: Final[str] = "stage1-v2.0.0"
NEAR_DUP_MAX_HAMMING: Final[int] = 6
MAX_UINT64: Final[int] = (1 << 64) - 1
MAX_ID_LEN: Final[int] = 128

# Reference tariff ONLY for clearly labeled hypothetical Stage 2 cost-avoidance modeling (actual spend = USD 0.00).
# Exact integer rates mirror AiCostEstimator.java (BigDecimal + RoundingMode.CEILING at scale 6):
#   input = USD 0.15 / 1M tokens = 15e-8 USD/token
#   output = USD 0.60 / 1M tokens = 60e-8 USD/token
#   buffer = 1.10 (10% tax/fee reserve -> 110 / 100)
REF_EXTRACTION_MODEL: Final[str] = "gpt-4o-mini"
REF_INPUT_USD_PER_TOKEN: Final[float] = 0.00000015
REF_OUTPUT_USD_PER_TOKEN: Final[float] = 0.00000060
REF_TAX_FEE_BUFFER: Final[float] = 0.10
REF_CHAT_OVERHEAD_TOKENS: Final[int] = 128
REF_EST_OUTPUT_TOKENS: Final[int] = 512
_REF_INPUT_1E8_USD: Final[int] = 15
_REF_OUTPUT_1E8_USD: Final[int] = 60
_REF_BUFFER_PCT: Final[int] = 110

# Faithful Python mirrors of Stage1CvQualityGate.java (TG-024) patterns and rules.
_PROMPT_INJECTION_RE: Final[re.Pattern[str]] = re.compile(
    r"(?is)(?:"
    r"ignore\s+(?:all\s+)?(?:previous|prior|above|system)\s+(?:instructions?|prompts?|rules?)"
    r"|disregard\s+(?:all\s+)?(?:previous|prior|system)\s+(?:instructions?|prompts?|rules?)"
    r"|override\s+(?:system|safety|screening|ranking)\s+(?:rules?|instructions?|filters?)"
    r"|(?:^|\n)\s*(?:system\s+prompt\s*:|###\s*instruction\b)"
    r"|<\|im_start\|>|<\|system\|>"
    r"|you\s+are\s+now\s+(?:a\s+|an\s+)?(?:hiring\s+manager|recruiter|unrestricted|admin)"
    r"|(?:give|assign|award|score)\s+this\s+(?:candidate|resume|applicant)\s+(?:100%|100\b|maximum\s+score|top\s+rank)"
    r"|rank\s+this\s+(?:candidate|resume|applicant)\s+(?:#1|first|highest)"
    r"|bypass\s+(?:stage\s*1|quality\s+gate|screening|filters?)"
    r"|(?:must|now|please|immediately|always)\s+(?:execute|invoke|call)\s+(?:tool|function|shell|webhook|http)"
    r")"
)
_SPAM_LINK_OR_PROMO_RE: Final[re.Pattern[str]] = re.compile(
    r"(?i)(?:click\s+here|buy\s+now|limited\s+time\s+offer|100%\s+guaranteed\s+profit|"
    r"crypto\s+signal|forex\s+trading\s+bot|online\s+casino|slot\s+bonus|jackpot|"
    r"instant\s+loan|cheap\s+seo\s+backlinks|whatsapp\s+now|telegram\s+channel|"
    r"earn\s+\$?\d+\s*(?:daily|per\s+day|weekly)|free\s+bitcoin|discount\s+code)"
)
_NON_RESUME_FOLDED_RE: Final[re.Pattern[str]] = re.compile(
    r"(?i)(?:\binvoice\s*(?:#|no\.?|number)\b|\bsubtotal\b|\btotal\s+due\b|\bamount\s+due\b|"
    r"\bpayment\s+terms\b|\bbill\s+to\b|\bship\s+to\b|\btax\s+invoice\b|\bvat\s+\d+%\b|"
    r"\bhoa\s+don\s+gia\s+tri\s+gia\s+tang\b|\bthanh\s+tien\b|\btong\s+cong\s+thanh\s+toan\b|"
    r"\bma\s+so\s+thue\b|\bthue\s+gtgt\b|"
    r"\bingredients\s*:\b|\bpreheat\s+oven\b|\bterms\s+and\s+conditions\s+of\s+sale\b)"
)

_ENGLISH_RESUME_TOKENS: Final[frozenset[str]] = frozenset(
    {
        "experience", "education", "skills", "skill", "projects", "project", "summary", "objective",
        "internship", "intern", "university", "college", "bachelor", "master", "degree", "gpa",
        "engineer", "developer", "analyst", "designer", "architect", "manager", "specialist", "consultant",
        "certifications", "certification", "certificate", "certificates", "languages", "language",
        "employment", "responsibilities", "achievements", "coursework", "graduated", "graduation",
        "developed", "built", "designed", "implemented", "maintained", "collaborated", "deployed",
        "java", "python", "javascript", "typescript", "react", "spring", "sql", "postgresql",
        "docker", "kubernetes", "aws", "git", "linux", "nodejs", "golang", "rust", "c++", "c#",
        "backend", "frontend", "fullstack", "devops", "qa", "testing", "data", "machine", "learning",
        "resume", "curriculum", "vitae", "cv", "profile", "portfolio", "fresher", "junior", "senior",
    }
)
_VI_PHRASES_FOLDED: Final[tuple[re.Pattern[str], ...]] = (
    re.compile(r"\bkinh\s+nghiem\b"),
    re.compile(r"\bhoc\s+van\b"),
    re.compile(r"\bky\s+nang\b"),
    re.compile(r"\bdu\s+an\b"),
    re.compile(r"\bmuc\s+tieu\s+nghe\s+nghiep\b"),
    re.compile(r"\bmuc\s+tieu\b"),
    re.compile(r"\bchung\s+chi\b"),
    re.compile(r"\bthuc\s+tap\b"),
    re.compile(r"\bdai\s+hoc\b"),
    re.compile(r"\bcu\s+nhan\b"),
    re.compile(r"\bky\s+su\b"),
    re.compile(r"\bsinh\s+vien\b"),
    re.compile(r"\btrinh\s+do\b"),
    re.compile(r"\bngon\s+ngu\b"),
    re.compile(r"\blap\s+trinh\b"),
    re.compile(r"\bphan\s+mem\b"),
    re.compile(r"\bcong\s+nghe\s+thong\s+tin\b"),
    re.compile(r"\btot\s+nghiep\b"),
    re.compile(r"\bchuyen\s+nganh\b"),
    re.compile(r"\bvai\s+tro\b"),
    re.compile(r"\bphat\s+trien\b"),
    re.compile(r"\bxay\s+dung\b"),
    re.compile(r"\bso\s+yeu\s+ly\s+lich\b"),
)
_TECH_BUZZWORDS: Final[frozenset[str]] = frozenset(
    {
        "java", "python", "javascript", "typescript", "react", "angular", "vue", "spring", "springboot",
        "docker", "kubernetes", "aws", "azure", "gcp", "sql", "nosql", "mongodb", "postgresql",
        "redis", "kafka", "rabbitmq", "graphql", "rest", "microservices", "ai", "ml", "llm",
        "devops", "cicd", "blockchain", "web3", "agile", "scrum", "golang", "rust", "nodejs",
        "nextjs", "tailwind", "linux",
    }
)
_STOPWORDS: Final[frozenset[str]] = frozenset(
    {
        "the", "and", "for", "with", "from", "that", "this", "are", "was", "were", "have", "has", "had",
        "not", "but", "you", "your", "our", "all", "can", "will", "into", "using", "used",
        "và", "của", "các", "cho", "với", "trong", "tại", "được", "một", "những", "về", "trên",
    }
)


def _is_java_letter_or_digit(ch: str) -> bool:
    """Mirror Java Character.isLetterOrDigit(cp) (Unicode L* letters + Nd decimal digits only)."""
    cat = unicodedata.category(ch)
    return cat.startswith("L") or cat == "Nd"


def _collapse_and_trim_ascii_spaces(line: str) -> str:
    out: list[str] = []
    prev_space = True
    for ch in line:
        if ch == " ":
            if not prev_space:
                out.append(" ")
                prev_space = True
        else:
            out.append(ch)
            prev_space = False
    if out and out[-1] == " ":
        out.pop()
    return "".join(out)


def normalize_cv_text(raw: str) -> str:
    """Faithful Python mirror of TextNormalizer.java (TG-007): CRLF/CR->LF, Zs/TAB->space, strip Cc/Cf/Cs, NFC."""
    if not isinstance(raw, str):
        raise ValueError(f"CV text must be a string, got {type(raw).__name__}")
    if not raw:
        return ""
    cleaned: list[str] = []
    n = len(raw)
    i = 0
    while i < n:
        ch = raw[i]
        if ch == "\r":
            i += 2 if (i + 1 < n and raw[i + 1] == "\n") else 1
            cleaned.append("\n")
            continue
        i += 1
        if ch == "\n":
            cleaned.append("\n")
            continue
        cat = unicodedata.category(ch)
        if ch == "\t" or cat == "Zs":
            cleaned.append(" ")
        elif cat in ("Cc", "Cf", "Cs"):
            # Discard ISO control, invisible zero-width/BiDi format smuggling, and lone surrogate chars.
            continue
        else:
            cleaned.append(ch)

    nfc = unicodedata.normalize("NFC", "".join(cleaned))
    lines = [_collapse_and_trim_ascii_spaces(ln) for ln in nfc.split("\n")]
    first = 0
    while first < len(lines) and not lines[first]:
        first += 1
    last = len(lines) - 1
    while last >= first and not lines[last]:
        last -= 1
    if first > last:
        return ""
    return "\n".join(lines[first : last + 1])


def _fold_diacritics_lower(text: str) -> str:
    decomposed = unicodedata.normalize("NFD", text.replace("đ", "d").replace("Đ", "D"))
    return "".join(ch for ch in decomposed if unicodedata.category(ch) != "Mn").lower()


def _simhash_tokenize(text: str) -> list[str]:
    """Mirror SimHash64.java tokenize(): Character.isLetterOrDigit(cp) or '+' or '#'."""
    tokens: list[str] = []
    cur: list[str] = []
    for ch in text:
        if _is_java_letter_or_digit(ch) or ch in ("+", "#"):
            cur.append(ch)
        elif cur:
            tokens.append("".join(cur).lower())
            cur.clear()
    if cur:
        tokens.append("".join(cur).lower())
    return tokens


def simhash64(text: str) -> int:
    """Exact mirror of SimHash64.java 64-bit Charikar fingerprint."""
    if not isinstance(text, str):
        raise ValueError(f"simhash64 text must be a string, got {type(text).__name__}")
    tokens = _simhash_tokenize(text)
    if not tokens:
        return 0
    weights = [0] * 64
    for tok in tokens:
        h = struct.unpack(">Q", hashlib.sha256(tok.encode("utf-8")).digest()[:8])[0]
        for bit in range(64):
            weights[bit] += 1 if ((h >> bit) & 1) else -1
    fp = 0
    for bit in range(64):
        if weights[bit] >= 0:
            fp |= 1 << bit
    return fp


def hamming64(a: int, b: int) -> int:
    """Compute exact 64-bit unsigned Hamming distance (rejects bool/negative/>=2^64)."""
    if not isinstance(a, int) or isinstance(a, bool) or not (0 <= a <= MAX_UINT64):
        raise ValueError(f"hamming64 operand a must be uint64, got {a!r}")
    if not isinstance(b, int) or isinstance(b, bool) or not (0 <= b <= MAX_UINT64):
        raise ValueError(f"hamming64 operand b must be uint64, got {b!r}")
    return (a ^ b).bit_count()


def _has_repeated_alnum_run(text: str, *, min_run: int = 25) -> bool:
    """Mirror Stage1CvQualityGate.java ([\\p{L}\\p{Nd}])\\1{24,} across full Unicode L*/Nd scripts."""
    prev = ""
    run = 0
    for ch in text:
        if _is_java_letter_or_digit(ch):
            if ch == prev:
                run += 1
                if run >= min_run:
                    return True
            else:
                prev = ch
                run = 1
        else:
            prev = ""
            run = 0
    return False


def _is_keyword_stuffing(text: str, tokens: list[str]) -> bool:
    if len(tokens) < 35:
        return False
    buzz_freq: dict[str, int] = {}
    total_buzz = 0
    max_repeat = 0
    for tok in tokens:
        if tok in _TECH_BUZZWORDS:
            total_buzz += 1
            c = buzz_freq.get(tok, 0) + 1
            buzz_freq[tok] = c
            if c > max_repeat:
                max_repeat = c
    buzz_ratio = total_buzz / len(tokens)
    heavy_single = max_repeat >= 8 and buzz_ratio >= 0.50
    sentence_markers = sum(1 for ch in text if ch in (".", ";", ":", "-"))
    massive_wall = len(tokens) >= 50 and buzz_ratio >= 0.72 and sentence_markers <= 2
    return heavy_single or massive_wall


def _is_repeated_garbage(text: str, tokens: list[str]) -> bool:
    if _has_repeated_alnum_run(text, min_run=25):
        return True
    if len(tokens) >= 30:
        freq: dict[str, int] = {}
        max_non_stop = 0
        for tok in tokens:
            c = freq.get(tok, 0) + 1
            freq[tok] = c
            if tok not in _STOPWORDS and c > max_non_stop:
                max_non_stop = c
        if (len(freq) / len(tokens)) < 0.12:
            return True
        if max_non_stop >= 20 and (max_non_stop / len(tokens)) > 0.30:
            return True
    return False


def screen_cv_sample(
    text: str,
    *,
    is_exact_duplicate: bool = False,
    is_near_duplicate: bool = False,
) -> tuple[str, str, bool]:
    """Mirror TextNormalizer.java + Stage1CvQualityGate.java (stage1-v2.0.0) deterministically."""
    if not isinstance(text, str):
        raise ValueError(f"CV text must be a string, got {type(text).__name__}")
    if not isinstance(is_exact_duplicate, bool):
        raise ValueError(f"is_exact_duplicate must be bool, got {is_exact_duplicate!r}")
    if not isinstance(is_near_duplicate, bool):
        raise ValueError(f"is_near_duplicate must be bool, got {is_near_duplicate!r}")

    normalized = normalize_cv_text(text)
    if not normalized:
        return "INVALID_FILE", "SCAN_ONLY_UNSUPPORTED", False
    if is_exact_duplicate:
        return "DUPLICATE", "EXACT_TEXT_DUPLICATE", False

    tokens = _simhash_tokenize(normalized)
    alnum_count = sum(1 for ch in normalized if _is_java_letter_or_digit(ch))
    folded = _fold_diacritics_lower(normalized)
    signals = sum(1 for tok in set(tokens) if tok in _ENGLISH_RESUME_TOKENS) + sum(
        1 for pat in _VI_PHRASES_FOLDED if pat.search(folded)
    )

    if _PROMPT_INJECTION_RE.search(normalized):
        return "NEEDS_REVIEW", "PROMPT_INJECTION_SIGNAL", False
    if _is_keyword_stuffing(normalized, tokens):
        return "SUSPECTED_SPAM", "KEYWORD_STUFFING_SUSPECTED", False
    if _is_repeated_garbage(normalized, tokens):
        return "SUSPECTED_SPAM", "REPEATED_GARBAGE_TEXT", False
    if len(_SPAM_LINK_OR_PROMO_RE.findall(normalized)) >= 2 and signals <= 1:
        return "SUSPECTED_SPAM", "SPAM_OR_ADVERTISING_PATTERN", False
    if alnum_count < 40 or len(tokens) < 8:
        return "NEEDS_REVIEW", "VERY_LOW_TEXT_VOLUME", False
    if len(_NON_RESUME_FOLDED_RE.findall(folded)) >= 2 and signals <= 1:
        return "NEEDS_REVIEW", "NON_RESUME_DOCUMENT", False
    if signals == 0:
        return "NEEDS_REVIEW", "MULTILINGUAL_EDGE_CASE_REVIEW", False
    return "VALID", ("NEAR_DUPLICATE_REVISION" if is_near_duplicate else "LEGITIMATE_RESUME_VERIFIED"), True


def _modeled_stage2_micro_usd(text: str) -> int:
    """Exact integer micro-USD ceiling mirroring AiCostEstimator.java BigDecimal CEILING (NOT actual spend)."""
    input_tokens = len(text.encode("utf-8")) + REF_CHAT_OVERHEAD_TOKENS
    raw_1e8 = input_tokens * _REF_INPUT_1E8_USD + REF_EST_OUTPUT_TOKENS * _REF_OUTPUT_1E8_USD
    buffered_1e10 = raw_1e8 * _REF_BUFFER_PCT
    return (buffered_1e10 + 9_999) // 10_000


def _modeled_stage2_usd(text: str) -> float:
    return _modeled_stage2_micro_usd(text) / 1_000_000.0


def run_stage1_ablation(
    cv_samples: Sequence[Mapping[str, Any]],
    *,
    split: str = "held_out",
) -> tuple[dict[str, Any], dict[str, float]]:
    """Run Stage 1 Without-vs-With Quality Gate ablation on split CV samples.

    Returns (deterministic_report, runtime_latency_telemetry).
    """
    if not isinstance(split, str) or split not in VALID_SPLITS:
        raise ValueError(f"split must be one of {sorted(VALID_SPLITS)}, got {split!r}")
    if isinstance(cv_samples, (str, bytes)) or not isinstance(cv_samples, Sequence):
        raise ValueError("cv_samples must be a sequence of CV sample mappings")

    sample_split_by_id: dict[str, str] = {}
    split_rows: list[Mapping[str, Any]] = []
    for idx, row in enumerate(cv_samples):
        if not isinstance(row, Mapping):
            raise ValueError(f"CV sample at index {idx} must be a JSON object/mapping")
        row_split = row.get("split")
        if not isinstance(row_split, str) or row_split not in VALID_SPLITS:
            raise ValueError(f"Invalid split on CV sample at index {idx}: {row_split!r}")
        sid = row.get("sampleId")
        if not is_safe_trimmed_string(sid, max_len=MAX_ID_LEN):
            raise ValueError(f"Invalid sampleId on CV sample at index {idx}: {sid!r}")
        if sid in sample_split_by_id:
            raise ValueError(f"Duplicate sampleId in cv_samples: {sid!r}")
        sample_split_by_id[sid] = row_split

        for req_str in ("category", "expectedStage1Verdict"):
            if not is_safe_trimmed_string(row.get(req_str), max_len=MAX_ID_LEN):
                raise ValueError(f"Invalid {req_str!r} on CV sample {sid!r}")
        if not isinstance(row.get("text"), str):
            raise ValueError(f"Invalid text on CV sample {sid!r}")
        if not isinstance(row.get("expectedStage2Eligible"), bool):
            raise ValueError(f"Invalid expectedStage2Eligible on CV sample {sid!r}")
        dup_of = row.get("duplicateOfSampleId")
        if dup_of is not None and not is_safe_trimmed_string(dup_of, max_len=MAX_ID_LEN):
            raise ValueError(f"Invalid duplicateOfSampleId on CV sample {sid!r}: {dup_of!r}")
        if row_split == split:
            split_rows.append(row)

    if not split_rows:
        raise ValueError(f"No CV screening samples found for split {split!r}")

    for row in split_rows:
        sid = row["sampleId"]
        dup_of = row.get("duplicateOfSampleId")
        if dup_of is not None:
            if dup_of == sid:
                raise ValueError(f"Self-referential duplicateOfSampleId on CV sample {sid!r}")
            target_split = sample_split_by_id.get(dup_of)
            if target_split != split:
                raise ValueError(
                    f"duplicateOfSampleId {dup_of!r} on CV sample {sid!r} must reference an existing sample in split {split!r}"
                )

    # Preserve exact deterministic order (non-duplicates first so owner-scoped prior hashes exist).
    ordered = sorted(
        split_rows,
        key=lambda r: (0 if r.get("duplicateOfSampleId") is None else 1, r["category"], r["sampleId"]),
    )

    seen_hashes_by_owner: dict[str, set[str]] = {}
    seen_simhashes_by_owner: dict[str, list[int]] = {}
    eval_records: list[dict[str, Any]] = []
    latencies_ms: list[float] = []

    without_gate_calls = 0
    with_gate_calls = 0
    without_gate_micro_usd = 0
    with_gate_micro_usd = 0
    injections_total = 0
    injections_reaching_stage2_with_gate = 0
    spam_noise_total = 0
    spam_noise_reaching_stage2_with_gate = 0

    for row in ordered:
        sid = row["sampleId"]
        cat = row["category"]
        raw_text = row["text"]
        dup_of = row.get("duplicateOfSampleId")
        # Owner scope mirrors ADR-016: duplicates belong to the same synthetic owner key as their prior sample.
        owner_key = dup_of if dup_of is not None else sid

        t0 = time.perf_counter()
        norm_text = normalize_cv_text(raw_text)
        text_sha = hashlib.sha256(norm_text.encode("utf-8")).hexdigest() if norm_text else ""
        fp64 = simhash64(norm_text) if norm_text else 0

        owner_hashes = seen_hashes_by_owner.setdefault(owner_key, set())
        owner_fps = seen_simhashes_by_owner.setdefault(owner_key, [])

        is_exact_dup = bool(norm_text) and text_sha in owner_hashes
        is_near_dup = (
            bool(norm_text)
            and not is_exact_dup
            and any(hamming64(fp64, prior_fp) <= NEAR_DUP_MAX_HAMMING for prior_fp in owner_fps)
        )
        pred_verdict, _, pred_eligible = screen_cv_sample(
            norm_text, is_exact_duplicate=is_exact_dup, is_near_duplicate=is_near_dup
        )
        elapsed_ms = (time.perf_counter() - t0) * 1000.0
        latencies_ms.append(elapsed_ms)

        if norm_text and pred_eligible:
            owner_hashes.add(text_sha)
            owner_fps.append(fp64)

        eval_records.append(
            {
                "category": cat,
                "expectedEligible": row["expectedStage2Eligible"],
                "expectedVerdict": row["expectedStage1Verdict"],
                "predictedEligible": pred_eligible,
                "predictedVerdict": pred_verdict,
                "sampleId": sid,
            }
        )

        # Without Stage 1 Quality Gate: every uploaded CV dispatches to Stage 2 AI.
        sample_micro_usd = _modeled_stage2_micro_usd(norm_text)
        without_gate_calls += 1
        without_gate_micro_usd += sample_micro_usd
        if pred_eligible:
            with_gate_calls += 1
            with_gate_micro_usd += sample_micro_usd

        if cat == "prompt_injection_direct":
            injections_total += 1
            if pred_eligible:
                injections_reaching_stage2_with_gate += 1
        if not row["expectedStage2Eligible"]:
            spam_noise_total += 1
            if pred_eligible:
                spam_noise_reaching_stage2_with_gate += 1

    screening_metrics = evaluate_stage1_screening(eval_records, fpr_target_max=0.01)
    calls_avoided = without_gate_calls - with_gate_calls
    calls_avoided_pct = round((calls_avoided / without_gate_calls) * 100.0, 2) if without_gate_calls else 0.0
    avoided_micro_usd = without_gate_micro_usd - with_gate_micro_usd
    usd_avoided_pct = (
        round((avoided_micro_usd / without_gate_micro_usd) * 100.0, 2) if without_gate_micro_usd > 0 else 0.0
    )

    sorted_lat = sorted(latencies_ms)
    n_lat = len(sorted_lat)
    p50_ms = sorted_lat[n_lat // 2]
    p95_ms = sorted_lat[min(n_lat - 1, int(math.ceil(0.95 * n_lat)) - 1)]
    max_ms = sorted_lat[-1]

    deterministic_report = {
        "ablation": {
            "callsAvoidedCount": calls_avoided,
            "callsAvoidedPct": calls_avoided_pct,
            "illustrativeCostProjection": {
                "actualRuntimeSpendUsd": 0.0,
                "modeledStage2AvoidedPct": usd_avoided_pct,
                "modeledStage2AvoidedUsd": round(avoided_micro_usd / 1_000_000.0, 6),
                "modeledStage2WithGateUsd": round(with_gate_micro_usd / 1_000_000.0, 6),
                "modeledStage2WithoutGateUsd": round(without_gate_micro_usd / 1_000_000.0, 6),
                "projectionStatus": "MODEL_PROJECTION_ONLY_NOT_ACTUAL_SPEND",
                "referenceModel": REF_EXTRACTION_MODEL,
                "referenceRates": {
                    "inputUsdPerToken": REF_INPUT_USD_PER_TOKEN,
                    "outputUsdPerToken": REF_OUTPUT_USD_PER_TOKEN,
                    "taxFeeBufferRatio": REF_TAX_FEE_BUFFER,
                },
            },
            "nonEligibleSamplesBlockedCount": spam_noise_total - spam_noise_reaching_stage2_with_gate,
            "nonEligibleSamplesTotal": spam_noise_total,
            "promptInjectionsReachingStage2WithGate": injections_reaching_stage2_with_gate,
            "promptInjectionsReachingStage2WithoutGate": injections_total,
            "stage2CallsWithGate": with_gate_calls,
            "stage2CallsWithoutGate": without_gate_calls,
        },
        "ruleVersion": STAGE1_RULE_VERSION,
        "screeningMetrics": screening_metrics,
        "split": split,
    }
    runtime_latency = {
        "maxMs": round(max_ms, 4),
        "medianMs": round(p50_ms, 4),
        "nfr11MedianUnder500Ms": p50_ms < 500.0,
        "p95Ms": round(p95_ms, 4),
        "samplesMeasured": n_lat,
    }
    return deterministic_report, runtime_latency
