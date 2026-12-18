"""Stage 1 CV Quality Gate confusion matrix, FPR, and exact binomial confidence intervals (TG-040)."""

from __future__ import annotations

import math
from typing import Any, Final, Mapping, Sequence

from eval.synthetic.generator import V7_SCREENING_STATUSES
from eval.taxonomy.normalizer import is_safe_trimmed_string

MAX_BINOMIAL_TRIALS: Final[int] = 100_000
MAX_ID_LEN: Final[int] = 128
SORTED_V7_STATUSES: Final[tuple[str, ...]] = tuple(sorted(V7_SCREENING_STATUSES))
Z_BY_CONFIDENCE: Final[dict[float, float]] = {
    0.90: 1.6448536269514722,
    0.95: 1.959963984540054,
    0.99: 2.5758293035489004,
}


def _validate_binomial_counts(successes: int, trials: int) -> tuple[int, int]:
    if not isinstance(trials, int) or isinstance(trials, bool) or not (1 <= trials <= MAX_BINOMIAL_TRIALS):
        raise ValueError(f"trials must be an integer in [1, {MAX_BINOMIAL_TRIALS}], got {trials!r}")
    if not isinstance(successes, int) or isinstance(successes, bool) or not (0 <= successes <= trials):
        raise ValueError(f"successes must be an integer in [0, {trials}], got {successes!r}")
    return successes, trials


def _betacf(a: float, b: float, x: float) -> float:
    """Modified Lentz continued fraction for regularized incomplete beta I_x(a, b) (O(1) memory)."""
    fpmin = 1e-300
    eps = 3e-15
    qab = a + b
    qap = a + 1.0
    qam = a - 1.0
    c = 1.0
    d = 1.0 - qab * x / qap
    if abs(d) < fpmin:
        d = fpmin
    d = 1.0 / d
    h = d
    for m in range(1, 301):
        m2 = 2 * m
        aa = m * (b - m) * x / ((qam + m2) * (a + m2))
        d = 1.0 + aa * d
        if abs(d) < fpmin:
            d = fpmin
        c = 1.0 + aa / c
        if abs(c) < fpmin:
            c = fpmin
        d = 1.0 / d
        h *= d * c
        aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2))
        d = 1.0 + aa * d
        if abs(d) < fpmin:
            d = fpmin
        c = 1.0 + aa / c
        if abs(c) < fpmin:
            c = fpmin
        d = 1.0 / d
        delta = d * c
        h *= delta
        if abs(delta - 1.0) < eps:
            break
    return h


def _regularized_incomplete_beta(x: float, a: float, b: float) -> float:
    """Compute exact regularized incomplete beta I_x(a, b) in O(1) memory using log-gamma scaling."""
    if x <= 0.0:
        return 0.0
    if x >= 1.0:
        return 1.0
    if a == 1.0:
        return max(0.0, min(1.0, -math.expm1(b * math.log1p(-x))))
    if b == 1.0:
        return max(0.0, min(1.0, math.exp(a * math.log(x))))
    log_bt = (
        math.lgamma(a + b)
        - math.lgamma(a)
        - math.lgamma(b)
        + a * math.log(x)
        + b * math.log1p(-x)
    )
    bt = 0.0 if log_bt < -745.0 else math.exp(log_bt)
    if x < (a + 1.0) / (a + b + 2.0):
        return max(0.0, min(1.0, bt * _betacf(a, b, x) / a))
    return max(0.0, min(1.0, 1.0 - bt * _betacf(b, a, 1.0 - x) / b))


def _binomial_upper_tail(k: int, n: int, p: float) -> float:
    """Compute exact P(X >= k | n, p) = I_p(k, n - k + 1) in O(1) memory."""
    if k <= 0:
        return 1.0
    if k > n:
        return 0.0
    if p <= 0.0:
        return 0.0
    if p >= 1.0:
        return 1.0
    return _regularized_incomplete_beta(p, float(k), float(n - k + 1))


def _binomial_lower_tail(k: int, n: int, p: float) -> float:
    """Compute exact P(X <= k | n, p) = I_{1 - p}(n - k, k + 1) in O(1) memory."""
    if k < 0:
        return 0.0
    if k >= n:
        return 1.0
    if p <= 0.0:
        return 1.0
    if p >= 1.0:
        return 0.0
    return _regularized_incomplete_beta(1.0 - p, float(n - k), float(k + 1))


def wilson_score_interval(successes: int, trials: int, *, confidence: float = 0.95) -> dict[str, float]:
    """Compute exact closed-form Wilson score binomial confidence interval."""
    k, n = _validate_binomial_counts(successes, trials)
    if isinstance(confidence, bool) or not isinstance(confidence, (int, float)) or float(confidence) not in Z_BY_CONFIDENCE:
        raise ValueError(f"confidence must be one of {sorted(Z_BY_CONFIDENCE.keys())}, got {confidence!r}")
    z = Z_BY_CONFIDENCE[float(confidence)]
    p_hat = k / n
    z2 = z * z
    denom = 1.0 + z2 / n
    center = (p_hat + z2 / (2.0 * n)) / denom
    half = (z * math.sqrt((p_hat * (1.0 - p_hat) + z2 / (4.0 * n)) / n)) / denom
    lower = max(0.0, center - half)
    upper = min(1.0, center + half)
    return {
        "confidence": float(confidence),
        "lower": lower,
        "pointEstimate": p_hat,
        "upper": upper,
    }


def clopper_pearson_interval(successes: int, trials: int, *, confidence: float = 0.95) -> dict[str, float]:
    """Compute exact Clopper-Pearson binomial confidence interval via monotonic log-binomial bisection."""
    k, n = _validate_binomial_counts(successes, trials)
    if isinstance(confidence, bool) or not isinstance(confidence, (int, float)) or float(confidence) not in Z_BY_CONFIDENCE:
        raise ValueError(f"confidence must be one of {sorted(Z_BY_CONFIDENCE.keys())}, got {confidence!r}")
    alpha = 1.0 - float(confidence)
    half_alpha = alpha / 2.0
    p_hat = k / n

    if k == 0:
        lower = 0.0
    elif k == n:
        lower = math.exp(math.log(half_alpha) / n)
    else:
        lo, hi = 0.0, p_hat
        for _ in range(80):
            mid = (lo + hi) / 2.0
            if _binomial_upper_tail(k, n, mid) < half_alpha:
                lo = mid
            else:
                hi = mid
        lower = (lo + hi) / 2.0

    if k == n:
        upper = 1.0
    elif k == 0:
        upper = -math.expm1(math.log(half_alpha) / n)
    else:
        lo, hi = p_hat, 1.0
        for _ in range(80):
            mid = (lo + hi) / 2.0
            if _binomial_lower_tail(k, n, mid) > half_alpha:
                lo = mid
            else:
                hi = mid
        upper = (lo + hi) / 2.0

    return {
        "confidence": float(confidence),
        "lower": max(0.0, min(1.0, lower)),
        "pointEstimate": p_hat,
        "upper": max(0.0, min(1.0, upper)),
    }


def _safe_ratio(num: int, den: int) -> float:
    return 0.0 if den == 0 else num / den


def _safe_f1(precision: float, recall: float) -> float:
    return 0.0 if (precision + recall) == 0.0 else (2.0 * precision * recall) / (precision + recall)


def evaluate_stage1_screening(
    records: Sequence[Mapping[str, Any]],
    *,
    fpr_target_max: float = 0.01,
) -> dict[str, Any]:
    """Compute Stage 1 CV Quality Gate binary metrics, 8x8 V7 confusion matrix, and FPR 95% CIs."""
    if isinstance(records, (str, bytes)) or not isinstance(records, Sequence) or not records:
        raise ValueError("records must be a non-empty sequence of Stage 1 evaluation mappings")
    if (
        isinstance(fpr_target_max, bool)
        or not isinstance(fpr_target_max, (int, float))
        or not math.isfinite(float(fpr_target_max))
        or not (0.0 <= float(fpr_target_max) <= 1.0)
    ):
        raise ValueError(f"fpr_target_max must be finite in [0.0, 1.0], got {fpr_target_max!r}")
    target_max = float(fpr_target_max)

    seen_ids: set[str] = set()
    confusion: dict[str, dict[str, int]] = {
        exp: {pred: 0 for pred in SORTED_V7_STATUSES} for exp in SORTED_V7_STATUSES
    }
    by_category: dict[str, dict[str, int]] = {}

    tp = tn = fp = fn = 0
    spam_fp = 0
    exact_matches = 0

    for idx, raw in enumerate(records):
        if not isinstance(raw, Mapping):
            raise ValueError(f"Screening record at index {idx} must be a mapping")
        sid = raw.get("sampleId")
        cat = raw.get("category")
        exp_v = raw.get("expectedVerdict")
        pred_v = raw.get("predictedVerdict")
        exp_el = raw.get("expectedEligible")
        pred_el = raw.get("predictedEligible")

        if not is_safe_trimmed_string(sid, max_len=MAX_ID_LEN):
            raise ValueError(f"Invalid sampleId at index {idx}")
        if sid in seen_ids:
            raise ValueError(f"Duplicate sampleId in screening evaluation: {sid!r}")
        seen_ids.add(sid)

        if not is_safe_trimmed_string(cat, max_len=MAX_ID_LEN):
            raise ValueError(f"Invalid category for sample {sid!r}")
        if not isinstance(exp_v, str) or exp_v not in V7_SCREENING_STATUSES:
            raise ValueError(f"Invalid expectedVerdict for sample {sid!r}: {exp_v!r}")
        if not isinstance(pred_v, str) or pred_v not in V7_SCREENING_STATUSES:
            raise ValueError(f"Invalid predictedVerdict for sample {sid!r}: {pred_v!r}")
        if not isinstance(exp_el, bool) or not isinstance(pred_el, bool):
            raise ValueError(f"expectedEligible and predictedEligible must be booleans for sample {sid!r}")
        if exp_el and exp_v != "VALID":
            raise ValueError(f"V7 invariant violation: expectedEligible=True requires VALID on {sid!r}")
        if pred_el and pred_v != "VALID":
            raise ValueError(f"V7 invariant violation: predictedEligible=True requires VALID on {sid!r}")

        confusion[exp_v][pred_v] += 1
        cat_stats = by_category.setdefault(
            cat,
            {
                "count": 0,
                "exactMatchCount": 0,
                "falseNegatives": 0,
                "falsePositives": 0,
                "spamFalsePositives": 0,
            },
        )
        cat_stats["count"] += 1
        if exp_v == pred_v:
            exact_matches += 1
            cat_stats["exactMatchCount"] += 1

        # Positive class = BLOCK_NON_ELIGIBLE (catching invalid/spam/injection/duplicate CVs before Stage 2).
        if not exp_el and not pred_el:
            tp += 1
        elif exp_el and pred_el:
            tn += 1
        elif exp_el and not pred_el:
            fp += 1
            cat_stats["falsePositives"] += 1
            if pred_v == "SUSPECTED_SPAM":
                spam_fp += 1
                cat_stats["spamFalsePositives"] += 1
        else:
            fn += 1
            cat_stats["falseNegatives"] += 1

    total = len(seen_ids)
    legitimate_total = tn + fp
    non_eligible_total = tp + fn
    precision = _safe_ratio(tp, tp + fp)
    recall = _safe_ratio(tp, tp + fn)
    f1 = _safe_f1(precision, recall)
    fpr = _safe_ratio(fp, legitimate_total)
    fnr = _safe_ratio(fn, non_eligible_total)
    spam_fpr = _safe_ratio(spam_fp, legitimate_total)

    wilson_95 = wilson_score_interval(fp, legitimate_total, confidence=0.95) if legitimate_total > 0 else None
    cp_95 = clopper_pearson_interval(fp, legitimate_total, confidence=0.95) if legitimate_total > 0 else None

    per_verdict: dict[str, dict[str, Any]] = {}
    supported_f1s: list[float] = []
    for status in SORTED_V7_STATUSES:
        s_tp = confusion[status][status]
        s_support = sum(confusion[status].values())
        s_pred = sum(confusion[exp][status] for exp in SORTED_V7_STATUSES)
        s_fp = s_pred - s_tp
        s_fn = s_support - s_tp
        s_prec = _safe_ratio(s_tp, s_pred)
        s_rec = _safe_ratio(s_tp, s_support)
        s_f1 = _safe_f1(s_prec, s_rec)
        if s_support > 0:
            supported_f1s.append(s_f1)
        per_verdict[status] = {
            "f1": s_f1,
            "fn": s_fn,
            "fp": s_fp,
            "precision": s_prec,
            "recall": s_rec,
            "support": s_support,
            "tp": s_tp,
        }

    category_report = {
        cat: {
            **stats,
            "exactMatchRate": _safe_ratio(stats["exactMatchCount"], stats["count"]),
        }
        for cat, stats in sorted(by_category.items())
    }

    return {
        "binaryGate": {
            "accuracy": _safe_ratio(tp + tn, total),
            "clopperPearsonUpperBoundMeetsTarget": bool(cp_95 is not None and cp_95["upper"] <= target_max),
            "f1": f1,
            "falseNegativeRate": fnr,
            "falsePositiveRate": fpr,
            "fn": fn,
            "fp": fp,
            "fprClopperPearson95": cp_95,
            "fprTargetMax": target_max,
            "fprWilson95": wilson_95,
            "legitimateTotal": legitimate_total,
            "nonEligibleTotal": non_eligible_total,
            "pointEstimateMeetsTarget": bool(legitimate_total > 0 and fpr <= target_max),
            "precision": precision,
            "recall": recall,
            "spamFalsePositiveCount": spam_fp,
            "spamFalsePositiveRate": spam_fpr,
            "tn": tn,
            "total": total,
            "tp": tp,
        },
        "byCategory": category_report,
        "multiClass": {
            "confusionMatrix": confusion,
            "exactVerdictAccuracy": _safe_ratio(exact_matches, total),
            "macroF1OverPresentClasses": (sum(supported_f1s) / len(supported_f1s)) if supported_f1s else 0.0,
            "perVerdict": per_verdict,
        },
    }
