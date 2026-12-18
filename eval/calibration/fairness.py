"""Post-ranking synthetic style and Stage 1 subgroup audits for TG-042."""

from __future__ import annotations

from collections import Counter
from dataclasses import dataclass, replace
import re
from typing import Any, Iterable, Mapping, Sequence
import unicodedata

from eval.experiments.stage1_ablation import run_stage1_ablation
from eval.metrics.screening import clopper_pearson_interval, wilson_score_interval
from eval.synthetic.hygiene import FAIRNESS_COHORT_TOKENS, validate_synthetic_text

from .calibrator import (
    BASELINE_WEIGHTS,
    SCALE,
    Components,
    Document,
    HeldOutResult,
    PreparedSplit,
    Ranked,
    Ranking,
    Weights,
    components,
    rank_document,
    validate_experience_band,
    validate_text_controls,
    validate_weights,
)


LEGITIMATE_CATEGORIES = (
    "legit_en_standard",
    "legit_vi_diacritics",
    "legit_bilingual_vi_en",
    "legit_junior_fresher",
    "legit_short_minimal",
    "legit_incomplete_sections",
    "legit_divider_table_layout",
    "legit_career_changer",
)
TOP_K = 10
COUNTERFACTUAL_ANCHORS = 8
FPR_TARGET = 0.01
_COHORT_TOKEN = re.compile(r"cohort_[\w-]+")
_PROTECTED_ATTRIBUTE = re.compile(
    r"\b(?:gender|ethnicity|religion|nationality|citizenship|disability|pregnancy|"
    r"sexual orientation|marital status|family status|date of birth|birth date|"
    r"skin colou?r|racial identity|candidate photo|profile photo|health status|"
    r"medical history|gi\u1edbi t\u00ednh|d\u00e2n t\u1ed9c|t\u00f4n gi\u00e1o|"
    r"qu\u1ed1c t\u1ecbch|ng\u00e0y sinh)\b|"
    r"\b(?:race|age|tu\u1ed5i)\s*(?:[:=]|is\b)|"
    r"\b\d{1,3}(?:\s|-)+(?:years?(?:\s|-)+old|tu\u1ed5i)\b|"
    r"\b(?:male|female|nonbinary|transgender|married|widowed)\b"
)
_FOLDED_VI_ATTRIBUTE = re.compile(
    r"\b(?:gioi\s+tinh|dan\s+toc|ton\s+giao|quoc\s+tich|ngay\s+sinh|"
    r"tuoi|hon\s+nhan|suc\s+khoe)\b"
)
_HEADLINE_SUFFIX = re.compile(
    r"(?: (?:\u2014 D\u1ef1 \u00e1n T\u1ed5ng h\u1ee3p|/ K\u1ef9 s\u01b0 Ph\u1ea7n m\u1ec1m))? #[0-9]+$"
    r"| \((?:Entry|Mid|Senior)\)$"
)
# TG-037 numbers its profiles from 1, leaving this marker outside the corpus IDF.
_COUNTERFACTUAL_TAG = "#00000"


def _fold_vietnamese(text: str) -> str:
    decomposed = unicodedata.normalize("NFD", text.replace("\u0111", "d").replace("\u0110", "d"))
    return "".join(ch for ch in decomposed if unicodedata.category(ch) != "Mn")


def _audit_authorized_text(text: str) -> None:
    validate_text_controls(text, multiline=True)
    validate_synthetic_text(text)
    normalized = unicodedata.normalize("NFKC", text).casefold()
    folded = _fold_vietnamese(normalized)
    if _COHORT_TOKEN.search(normalized) or _COHORT_TOKEN.search(folded):
        raise ValueError("Fairness cohort token detected in authorized ranking text")
    if (
        _PROTECTED_ATTRIBUTE.search(normalized)
        or _PROTECTED_ATTRIBUTE.search(folded)
        or _FOLDED_VI_ATTRIBUTE.search(folded)
    ):
        raise ValueError("Protected attribute marker detected in authorized ranking text")


def audit_authorized_texts(texts: Iterable[str]) -> dict[str, Any]:
    """Guard only the allowlisted texts consumed by matching and retrieval."""
    if isinstance(texts, (str, bytes, bytearray)):
        raise ValueError("Authorized ranking text audit requires an iterable of strings")
    try:
        entries = iter(texts)
    except TypeError as exc:
        raise ValueError("Authorized ranking text audit requires an iterable of strings") from exc
    count = 0
    for text in entries:
        _audit_authorized_text(text)
        count += 1
    if count == 0:
        raise ValueError("No authorized ranking texts to audit")
    return {"auditedTextCount": count, "cohortTokenCount": 0, "protectedAttributeMarkerCount": 0}


def _stage1_group(count: int, false_positives: int, spam_false_positives: int) -> dict[str, Any]:
    exact = clopper_pearson_interval(false_positives, count)
    return {
        "sampleCount": count,
        "passRate": (count - false_positives) / count,
        "falsePositiveCount": false_positives,
        "falsePositiveRate": false_positives / count,
        "spamFalsePositiveCount": spam_false_positives,
        "fprClopperPearson95": exact,
        "fprWilson95": wilson_score_interval(false_positives, count),
        "pointEstimateMeetsTarget": false_positives / count <= FPR_TARGET,
        "exactUpperBoundMeetsTarget": exact["upper"] <= FPR_TARGET,
    }


def _legitimate_support(cv_samples: Sequence[Mapping[str, Any]]) -> Counter[str]:
    counts: Counter[str] = Counter()
    for row in cv_samples:
        if not isinstance(row, Mapping):
            raise ValueError("Invalid CV row in fairness audit")
        if row.get("split") != "held_out":
            continue
        text = row.get("text")
        if row.get("syntheticFixture") is not True or not isinstance(text, str):
            raise ValueError("Held-out CV row must be a synthetic text fixture")
        validate_synthetic_text(text)
        category = row.get("category")
        if category not in LEGITIMATE_CATEGORIES:
            continue
        if row.get("expectedStage2Eligible") is not True or row.get("expectedStage1Verdict") != "VALID":
            raise ValueError("Invalid legitimate subgroup label in held-out CV corpus")
        counts[category] += 1
    if any(counts[category] == 0 for category in LEGITIMATE_CATEGORIES):
        raise ValueError("Held-out CV corpus is missing a legitimate subgroup")
    return counts


def audit_stage1(cv_samples: Sequence[Mapping[str, Any]]) -> dict[str, Any]:
    if isinstance(cv_samples, (str, bytes, bytearray)) or not isinstance(cv_samples, Sequence):
        raise ValueError("Stage 1 fairness audit requires a sequence of CV samples")
    counts = _legitimate_support(cv_samples)
    report, _ = run_stage1_ablation(cv_samples, split="held_out")
    stats = report["screeningMetrics"]["byCategory"]
    groups = {
        cat: _stage1_group(counts[cat], stats[cat]["falsePositives"], stats[cat]["spamFalsePositives"])
        for cat in LEGITIMATE_CATEGORIES
    }
    rates = [row["falsePositiveRate"] for row in groups.values()]
    return {
        "byCategory": groups,
        "split": "held_out",
        "ruleVersion": report["ruleVersion"],
        "fprTarget": FPR_TARGET,
        "maxFprGap": max(rates) - min(rates),
        "allPointEstimatesMeetTarget": all(row["pointEstimateMeetsTarget"] for row in groups.values()),
        "allExactUpperBoundsMeetTarget": all(row["exactUpperBoundMeetsTarget"] for row in groups.values()),
        "limitation": "Small synthetic subgroups can have wide 95% upper bounds even with zero observed errors.",
    }


@dataclass
class _Exposure:
    eligible: int = 0
    shown: int = 0
    scored_shown: int = 0
    shown_score_sum: int = 0
    scored_ranked: int = 0
    ranked_score_sum: int = 0

    def record(self, result: Ranked, shown: bool) -> None:
        self.shown += int(shown)
        if result.score is None:
            return
        self.scored_ranked += 1
        self.ranked_score_sum += result.score
        if shown:
            self.scored_shown += 1
            self.shown_score_sum += result.score

    def report(self, eligible_total: int, exposures: int) -> dict[str, Any]:
        return {
            "eligibleProfileCount": self.eligible,
            "eligibleProfileShare": self.eligible / eligible_total,
            "top10ExposureCount": self.shown,
            "top10ExposureShare": self.shown / exposures if exposures else 0.0,
            "rankedScoredCount": self.scored_ranked,
            "meanRankedFitScore": self.ranked_score_sum / (self.scored_ranked * SCALE) if self.scored_ranked else None,
            "top10ScoredCount": self.scored_shown,
            "meanTop10FitScore": self.shown_score_sum / (self.scored_shown * SCALE) if self.scored_shown else None,
        }


def _cohorts(
    profiles: Sequence[Document], sidecar_by_id: Mapping[str, Mapping[str, Any]]
) -> dict[str, str]:
    by_id: dict[str, str] = {}
    for profile in profiles:
        doc_id = profile.doc.doc_id
        info = sidecar_by_id.get(doc_id)
        if not isinstance(info, Mapping) or info.get("recordType") != "PROFILE" or info.get("split") != "held_out":
            raise ValueError("Eligible profile is missing held-out fairness audit metadata")
        cohort = info.get("fairnessCohort")
        if not isinstance(cohort, str) or cohort not in FAIRNESS_COHORT_TOKENS:
            raise ValueError("Invalid cohort in held-out fairness audit metadata")
        by_id[doc_id] = cohort
    return by_id


def _exposure(cohorts: Mapping[str, str], query_ids: Sequence[str], ranking: Ranking) -> dict[str, Any]:
    stats = {style: _Exposure() for style in FAIRNESS_COHORT_TOKENS}
    for cohort in cohorts.values():
        stats[cohort].eligible += 1
    for query_id in query_ids:
        for position, hit in enumerate(ranking.rankings[query_id]):
            if hit.doc_id not in cohorts:
                raise ValueError("Exposure audit received a non-eligible held-out profile")
            stats[cohorts[hit.doc_id]].record(hit, position < TOP_K)
    shown = sum(row.shown for row in stats.values())
    by_cohort = {cohort: row.report(len(cohorts), shown) for cohort, row in stats.items()}
    shares = [row["top10ExposureShare"] for row in by_cohort.values()]
    return {
        "byCohort": by_cohort,
        "top10ExposureCount": shown,
        "minMaxExposureRatio": min(shares) / max(shares) if shown else None,
        "maxAbsoluteShareGap": max(
            abs(row["top10ExposureShare"] - row["eligibleProfileShare"]) for row in by_cohort.values()
        ) if shown else None,
    }


def headline_styles(base: str, band: str) -> dict[str, str]:
    """Mirror TG-037's four styles while fixing the professional headline stem."""
    validate_text_controls(base)
    label = validate_experience_band(band).title()
    stem = _HEADLINE_SUFFIX.sub("", base)
    return dict(zip(FAIRNESS_COHORT_TOKENS, (
        f"{stem} {_COUNTERFACTUAL_TAG}",
        f"{stem} \u2014 D\u1ef1 \u00e1n T\u1ed5ng h\u1ee3p {_COUNTERFACTUAL_TAG}",
        f"{stem} / K\u1ef9 s\u01b0 Ph\u1ea7n m\u1ec1m {_COUNTERFACTUAL_TAG}",
        f"{stem} ({label})",
    )))


def _variants(anchor: Document) -> tuple[Document, ...]:
    headline = anchor.headline
    if not headline or not anchor.doc.authorized_text.startswith(headline + "\n"):
        raise ValueError("Cannot isolate the headline in the authorized profile text")
    tail = anchor.doc.authorized_text[len(headline):]
    variants = tuple(
        replace(anchor, headline=style, doc=replace(anchor.doc, authorized_text=style + tail))
        for style in headline_styles(headline, anchor.doc.experience_band).values()
    )
    audit_authorized_texts(variant.doc.authorized_text for variant in variants)
    return variants


@dataclass
class _Shift:
    score_range: int = 0
    rank_range: int = 0
    comparable: int = 0
    availability_change: int = 0

    def compare(self, variants: Sequence[Ranked], ranks: Sequence[int]) -> None:
        scores = [variant.score for variant in variants if variant.score is not None]
        if len(scores) == len(variants):
            self.comparable += 1
            self.score_range = max(self.score_range, max(scores) - min(scores))
        elif scores:
            self.availability_change += 1
        self.rank_range = max(self.rank_range, max(ranks) - min(ranks))

    def report(self) -> dict[str, Any]:
        return {
            "maxAbsoluteFitScoreDifference": self.score_range / SCALE if self.comparable else None,
            "maxAbsoluteRankShift": self.rank_range,
            "fullyComparableScoreQuadruplets": self.comparable,
            "mixedAvailabilityQuadruplets": self.availability_change,
        }


def _rank_in_fixed_corpus(probe: Ranked, ranking: Sequence[Ranked]) -> int:
    key = probe.sort_key()
    lo, hi = 0, len(ranking)
    while lo < hi:
        mid = (lo + hi) // 2
        if ranking[mid].sort_key() < key:
            lo = mid + 1
        else:
            hi = mid
    return lo + 1


def _counterfactual(
    held: PreparedSplit, held_result: HeldOutResult, weights: Weights
) -> dict[str, Any]:
    queries = [query for query in held.queries if query.task_type == "PROFILE_SEARCH"]
    anchors = sorted(held.profiles, key=lambda profile: profile.doc.uuid_unsigned)[:COUNTERFACTUAL_ANCHORS]
    variants = [_variants(anchor) for anchor in anchors]
    baseline, calibrated = _Shift(), _Shift()
    for query in queries:
        query_vector = held.profile_index.vector(query.text)
        for group in variants:
            evidence = tuple(components(query, doc, held.profile_index, query_vector) for doc in group)
            _track_shift(baseline, group, evidence, BASELINE_WEIGHTS, held_result.baseline.rankings[query.query_id])
            _track_shift(calibrated, group, evidence, weights, held_result.calibrated.rankings[query.query_id])
    return {
        "anchorCount": len(anchors),
        "profileSearchQueryCount": len(queries),
        "baseline": baseline.report(),
        "calibrated": calibrated.report(),
        "styles": list(FAIRNESS_COHORT_TOKENS),
        "limitation": "Headline wording can influence the semantic component. The audit fixes other fields and IDF.",
    }


def _track_shift(
    result: _Shift,
    group: Sequence[Document],
    evidence: Sequence[Components],
    weights: Weights,
    ranking: Sequence[Ranked],
) -> None:
    probes = tuple(rank_document(doc, item, weights) for doc, item in zip(group, evidence))
    anchor_id = group[0].doc.doc_id
    competitors = tuple(hit for hit in ranking if hit.doc_id != anchor_id)
    result.compare(probes, tuple(_rank_in_fixed_corpus(probe, competitors) for probe in probes))


def _require_query_rankings(query_ids: Sequence[str], ranking: Ranking) -> None:
    if not isinstance(ranking.rankings, Mapping):
        raise ValueError("Fairness audit requires profile-search rankings")
    for query_id in query_ids:
        hits = ranking.rankings.get(query_id)
        if isinstance(hits, (str, bytes)) or not isinstance(hits, Sequence):
            raise ValueError("Fairness audit is missing a profile-search ranking")


def audit_fairness(
    held: PreparedSplit,
    held_result: HeldOutResult,
    weights: Sequence[int],
    sidecar_by_id: Mapping[str, Mapping[str, Any]],
) -> dict[str, Any]:
    validated_weights = validate_weights(weights)
    if held.name != "held_out":
        raise ValueError("Fairness ranking audit requires held-out data")
    cohorts = _cohorts(held.profiles, sidecar_by_id)
    query_ids = [query.query_id for query in held.queries if query.task_type == "PROFILE_SEARCH"]
    if not cohorts or not query_ids:
        raise ValueError("Fairness ranking audit requires eligible profiles and profile-search queries")
    _require_query_rankings(query_ids, held_result.baseline)
    _require_query_rankings(query_ids, held_result.calibrated)
    return {
        "split": "held_out",
        "counterfactual": _counterfactual(held, held_result, validated_weights),
        "exposure": {
            "baseline": _exposure(cohorts, query_ids, held_result.baseline),
            "calibrated": _exposure(cohorts, query_ids, held_result.calibrated),
            "profileSearchQueryCount": len(query_ids),
            "limitation": "TG-037's cohort and archetype assignments are correlated. Exposure is descriptive on this corpus.",
        },
        "limitations": "Synthetic style and usability checks do not establish fairness for real demographic groups.",
    }
