"""Score authorized split-local evidence with the match-v1 formula."""

from __future__ import annotations

from collections import Counter
from dataclasses import dataclass
import math
import re
from typing import Any, Final, Mapping, Sequence
import unicodedata

from eval.experiments.retrievers import (
    AuthorizedDoc,
    _FastTaxonomyExpander,
    _parse_canonical_uuid,
    sparse_cosine_similarity,
)
from eval.metrics.ranking import VALID_SPLITS, VALID_TASK_TYPES, evaluate_ranking_run
from eval.synthetic.hygiene import validate_synthetic_text
from eval.taxonomy.normalizer import CompiledTaxonomy, is_safe_trimmed_string


Weights = tuple[int, int, int, int]
SkillKey = tuple[str, str]
Components = tuple[int | None, int | None, int | None, int | None]
BASELINE_WEIGHTS: Final[Weights] = (45, 30, 20, 5)
SCALE: Final[int] = 1_000_000
TOTAL_WEIGHT: Final[int] = 100
GRID_STEPS: Final[tuple[int, ...]] = (5, 10, 20)
MAX_LOCATION_CODE_POINTS: Final[int] = 120
_BANDS: Final[dict[str, int]] = {"ENTRY": 0, "MID": 1, "SENIOR": 2}
_ASSESSED: Final[frozenset[str]] = frozenset({"SUPPORTED", "CONFIRMED_MISSING"})
_INVISIBLE_CATEGORIES: Final[frozenset[str]] = frozenset({"Cc", "Cf", "Cs"})
_SPACES = re.compile(r" +")
_VERSION = re.compile(r"[A-Za-z0-9._-]{1,64}")


@dataclass(frozen=True)
class Document:
    doc: AuthorizedDoc
    skills: Mapping[SkillKey, str]
    headline: str | None = None


@dataclass(frozen=True)
class Query:
    query_id: str
    task_type: str
    split: str
    text: str
    skills: frozenset[SkillKey]
    experience_band: str | None
    location: str | None


@dataclass(frozen=True)
class Fit:
    score: int | None
    available_weight: int


@dataclass(frozen=True)
class Ranked:
    doc_id: str
    uuid_unsigned: int
    score: int | None
    available_weight: int

    def sort_key(self) -> tuple[bool, int, int, int]:
        if self.score is None:
            return True, 0, 0, self.uuid_unsigned
        return False, -self.score, -self.available_weight, self.uuid_unsigned


@dataclass(frozen=True)
class PreparedSplit:
    name: str
    queries: tuple[Query, ...]
    qrels: Mapping[str, Mapping[str, int]]
    jobs: tuple[Document, ...]
    profiles: tuple[Document, ...]
    job_index: TfidfIndex
    profile_index: TfidfIndex


@dataclass(frozen=True)
class Ranking:
    metrics: dict[str, Any]
    rankings: dict[str, tuple[Ranked, ...]]


@dataclass(frozen=True)
class CalibrationResult:
    weights: Weights
    metrics: dict[str, Any]
    candidate_count: int


@dataclass(frozen=True)
class HeldOutResult:
    baseline: Ranking
    calibrated: Ranking


class TfidfIndex:
    """Use TG-041 eval-1 term expansion and weighting on one authorized corpus."""

    def __init__(self, docs: Sequence[Document], taxonomy: CompiledTaxonomy) -> None:
        self._expander = _FastTaxonomyExpander(taxonomy)
        frequencies: Counter[str] = Counter()
        for document in docs:
            frequencies.update(set(self._expander.expand(document.doc.authorized_text)))
        self._idf = {
            term: math.log((1.0 + len(docs)) / (1.0 + count)) + 1.0
            for term, count in frequencies.items()
        }

    def vector(self, text: str) -> dict[str, float]:
        counts = Counter(self._expander.expand(text))
        raw = {
            term: (1.0 + math.log(count)) * self._idf[term]
            for term, count in counts.items()
            if term in self._idf
        }
        norm = math.sqrt(sum(value * value for value in raw.values()))
        return {term: value / norm for term, value in raw.items()} if norm > 0 else {}


def _half_up(numerator: int, denominator: int) -> int:
    quotient, remainder = divmod(numerator, denominator)
    return quotient + int(2 * remainder >= denominator)


def skill_component(
    requirements: Sequence[SkillKey] | frozenset[SkillKey], assertions: Mapping[SkillKey, str],
) -> int | None:
    """No owner assertion on an exact versioned requirement means UNKNOWN."""
    assessed = [assertions[key] for key in set(requirements) if assertions.get(key) in _ASSESSED]
    if not assessed:
        return None
    return _half_up(assessed.count("SUPPORTED") * SCALE, len(assessed))


def semantic_component(distance: float | None) -> int | None:
    """A missing vector is UNAVAILABLE. Orthogonal compatible vectors score zero."""
    if distance is None:
        return None
    if type(distance) not in (int, float) or not math.isfinite(distance):
        raise ValueError("Invalid cosine distance")
    if distance <= 0:
        return SCALE
    if distance >= 1:
        return 0
    numerator, denominator = _decimal_ratio(distance)
    return _half_up((denominator - numerator) * SCALE, denominator)


def _decimal_ratio(value: float) -> tuple[int, int]:
    # Match BigDecimal's public decimal input without relying on unapproved modules.
    mantissa, _, exponent = str(value).partition("e")
    whole, _, fraction = mantissa.partition(".")
    digits = int(whole + fraction)
    shift = int(exponent or "0") - len(fraction)
    if shift >= 0:
        return digits * 10**shift, 1
    return digits, 10**-shift


def experience_component(profile_band: str | None, job_band: str | None) -> int | None:
    _require_optional_text(profile_band)
    _require_optional_text(job_band)
    if profile_band not in _BANDS or job_band not in _BANDS:
        return None
    difference = abs(_BANDS[profile_band] - _BANDS[job_band])
    return max(0, SCALE - difference * (SCALE // 2))


def location_component(profile_location: str | None, job_location: str | None) -> int | None:
    profile, job = (_clean_location(value) for value in (profile_location, job_location))
    if not profile or not job:
        return None
    if profile in job or job in profile:
        return SCALE
    return SCALE // 2 if "remote" in profile or "remote" in job else 0


def _clean_location(value: str | None) -> str:
    _require_optional_text(value)
    if value is None:
        return ""
    normalized_lines = value.replace("\r\n", "\n").replace("\r", "\n")
    visible_text = "".join(_projection_character(character) for character in normalized_lines)
    normalized = unicodedata.normalize("NFC", visible_text)
    collapsed = "\n".join(_SPACES.sub(" ", line).strip() for line in normalized.split("\n")).strip()
    return collapsed[:MAX_LOCATION_CODE_POINTS].strip().lower()


def _projection_character(character: str) -> str:
    category = unicodedata.category(character)
    if character == "\t" or category == "Zs":
        return " "
    if character == "\n" or category not in _INVISIBLE_CATEGORIES:
        return character
    return ""


def _require_optional_text(value: str | None) -> None:
    if value is not None and not isinstance(value, str):
        raise ValueError("Expected a string or None")


def validate_text_controls(text: str, *, multiline: bool = False) -> None:
    if not isinstance(text, str):
        raise ValueError("Expected text")
    if any(
        (character != "\n" or not multiline) and unicodedata.category(character) in _INVISIBLE_CATEGORIES
        for character in text
    ):
        raise ValueError("Text contains a disallowed control, format or surrogate character")


def validate_experience_band(value: object) -> str:
    if not isinstance(value, str) or value not in _BANDS:
        raise ValueError("Invalid experience band")
    return value


def validate_weights(weights: Sequence[int]) -> Weights:
    values = _sequence(weights, "weights")
    if len(values) != 4 or any(type(weight) is not int or weight < 0 for weight in values):
        raise ValueError("Weights must be four non-negative integers")
    s, m, e, o = values
    if s + m + e + o != TOTAL_WEIGHT:
        raise ValueError("Weights must sum to 100")
    if s + m == 0:
        raise ValueError("Skill and semantic weights cannot both be zero")
    return s, m, e, o


def _aggregate(values: Components, weights: Weights) -> Fit:
    available_weight = weighted_score = 0
    for score, weight in zip(values, weights):
        if score is not None:
            available_weight += weight
            weighted_score += score * weight
    score = _half_up(weighted_score, available_weight) if available_weight else None
    return Fit(score, available_weight)


def aggregate(values: Components, weights: Sequence[int]) -> Fit:
    """HALF_UP to six fractional digits, with only AVAILABLE weight in the denominator."""
    _sequence(values, "components")
    if len(values) != 4 or any(
        value is not None and (type(value) is not int or not 0 <= value <= SCALE) for value in values
    ):
        raise ValueError("Components must be four scores in millionths or unavailable")
    return _aggregate(values, validate_weights(weights))


def components(
    query: Query,
    document: Document,
    index: TfidfIndex,
    query_vector: Mapping[str, float] | None = None,
    *,
    document_vector: Mapping[str, float] | None = None,
) -> Components:
    qvec = index.vector(query.text) if query_vector is None else query_vector
    dvec = index.vector(document.doc.authorized_text) if document_vector is None else document_vector
    semantic = semantic_component(1.0 - sparse_cosine_similarity(qvec, dvec)) if qvec and dvec else None
    return (
        _skill_for_task(query, document),
        semantic,
        experience_component(query.experience_band, document.doc.experience_band),
        location_component(query.location, document.doc.location),
    )


def _skill_for_task(query: Query, document: Document) -> int | None:
    if query.task_type == "PROFILE_SEARCH":
        return skill_component(query.skills, document.skills)
    # In job search the query's stated skills are the candidate's positive assertions.
    return skill_component(frozenset(document.skills), dict.fromkeys(query.skills, "SUPPORTED"))


def rank_document(document: Document, values: Components, weights: Sequence[int]) -> Ranked:
    return _ranked_document(document, aggregate(values, weights))


def _ranked_document(document: Document, fit: Fit) -> Ranked:
    return Ranked(document.doc.doc_id, document.doc.uuid_unsigned, fit.score, fit.available_weight)


def _grid_tail(skill: int, semantic: int, step: int) -> list[Weights]:
    remainder = TOTAL_WEIGHT - skill - semantic
    return [(skill, semantic, experience, remainder - experience) for experience in range(0, remainder + 1, step)]


def weight_grid(step: int) -> tuple[Weights, ...]:
    if type(step) is not int or step not in GRID_STEPS:
        raise ValueError("Grid step must be 5, 10 or 20")
    grid = {BASELINE_WEIGHTS}
    for skill in range(0, TOTAL_WEIGHT + 1, step):
        for semantic in range(0, TOTAL_WEIGHT - skill + 1, step):
            if skill or semantic:
                grid.update(_grid_tail(skill, semantic, step))
    return tuple(sorted(grid))


def _skill_key(raw_id: Any, version: Any) -> SkillKey:
    skill_id, _ = _parse_canonical_uuid(raw_id, "canonicalSkillId")
    if not isinstance(version, str) or not _VERSION.fullmatch(version):
        raise ValueError("Invalid taxonomyVersion")
    return skill_id, version


def _sequence(value: Any, label: str) -> Sequence[Any]:
    if isinstance(value, (str, bytes, bytearray, Mapping)) or not isinstance(value, Sequence):
        raise ValueError(f"Invalid {label} array")
    return value


def _mapping(value: Any, label: str) -> Mapping[str, Any]:
    if not isinstance(value, Mapping):
        raise ValueError(f"Invalid {label} object")
    return value


def _query_facets(row: Mapping[str, Any]) -> tuple[str | None, str | None]:
    band = row.get("experienceBand")
    if band is not None and (not isinstance(band, str) or band not in _BANDS):
        raise ValueError("Invalid query experienceBand")
    location = row.get("location")
    if location is not None:
        if not is_safe_trimmed_string(location, max_len=200):
            raise ValueError("Invalid query location")
        validate_text_controls(location)
        validate_synthetic_text(location)
    return band, location


def _query(row: Mapping[str, Any], split: str) -> Query:
    qid, task, text = row.get("queryId"), row.get("taskType"), row.get("queryText")
    if row.get("split") != split or not isinstance(task, str) or task not in VALID_TASK_TYPES:
        raise ValueError("Query is outside the prepared split or task types")
    if not is_safe_trimmed_string(qid, max_len=128) or not is_safe_trimmed_string(text, max_len=200):
        raise ValueError("Invalid or missing queryId or queryText")
    validate_text_controls(qid)
    validate_text_controls(text)
    validate_synthetic_text(text)
    band, location = _query_facets(row)
    skills = frozenset(
        _skill_key(sid, row.get("taxonomyVersion"))
        for sid in _sequence(row.get("requiredSkillIds"), "requiredSkillIds")
    )
    return Query(qid, task, split, text, skills, band, location)


def _job_document(doc: AuthorizedDoc, raw: Mapping[str, Any]) -> Document:
    if (
        raw.get("syntheticFixture") is not True
        or raw.get("jobId") != doc.doc_id
        or raw.get("state") != "PUBLISHED"
    ):
        raise ValueError("Invalid synthetic job evidence")
    _verify_document_band(doc, raw)
    for field in ("title", "location", "employmentType"):
        validate_text_controls(raw.get(field))
    for field in ("description", "requirementsText"):
        validate_text_controls(raw.get(field), multiline=True)
    skills: dict[SkillKey, str] = {}
    for value in _sequence(raw.get("requirements"), "requirements"):
        requirement = _mapping(value, "requirement")
        key = _skill_key(requirement.get("canonicalSkillId"), requirement.get("taxonomyVersion"))
        skills[key] = "REQUIRED"
    return Document(doc, skills)


def _profile_document(doc: AuthorizedDoc, raw: Mapping[str, Any]) -> Document:
    if (
        raw.get("syntheticFixture") is not True
        or raw.get("profileId") != doc.doc_id
        or raw.get("discoveryOptIn") is not True
    ):
        raise ValueError("Invalid synthetic profile evidence")
    headline = raw.get("headline")
    if not is_safe_trimmed_string(headline, max_len=200):
        raise ValueError("Invalid profile headline")
    _verify_document_band(doc, raw)
    validate_text_controls(headline)
    validate_text_controls(raw.get("location"))
    return Document(doc, _profile_skills(raw.get("facts")), headline)


def _verify_document_band(doc: AuthorizedDoc, raw: Mapping[str, Any]) -> None:
    if validate_experience_band(raw.get("experienceBand")) != doc.experience_band:
        raise ValueError("Authorized document experience band does not match the source")


def _profile_skills(raw_facts: Any) -> dict[SkillKey, str]:
    skills: dict[SkillKey, str] = {}
    for value in _sequence(raw_facts, "facts"):
        fact = _mapping(value, "fact")
        status = fact.get("assertionStatus")
        if fact.get("factType") != "SKILL" or not isinstance(status, str) or status not in _ASSESSED:
            continue
        key = _skill_key(fact.get("canonicalSkillId"), fact.get("taxonomyVersion"))
        if key in skills:
            raise ValueError("Duplicate versioned owner skill assertion")
        if status == "SUPPORTED":
            validate_text_controls(fact.get("value"))
        skills[key] = status
    return skills


def _documents(
    docs: Sequence[AuthorizedDoc], raw_rows: Mapping[str, Mapping[str, Any]], kind: str,
) -> tuple[Document, ...]:
    if len(docs) != len(raw_rows) or set(raw_rows) != {doc.doc_id for doc in docs}:
        raise ValueError("Raw evidence must match exactly the authorized split documents")
    builder = _job_document if kind == "JOB" else _profile_document
    prepared: list[Document] = []
    for doc in docs:
        _, unsigned = _parse_canonical_uuid(doc.doc_id, "documentId")
        if doc.doc_type != kind or doc.uuid_unsigned != unsigned:
            raise ValueError("Invalid authorized document identity")
        validate_text_controls(doc.authorized_text, multiline=True)
        validate_text_controls(doc.location)
        for line in doc.authorized_text.split("\n"):
            validate_synthetic_text(line)
        validate_synthetic_text(doc.location)
        prepared.append(builder(doc, _mapping(raw_rows[doc.doc_id], "document evidence")))
    return tuple(prepared)


def _verify_qrels(
    queries: tuple[Query, ...],
    qrels: Mapping[str, Mapping[str, int]],
    jobs: Sequence[Document],
    profiles: Sequence[Document],
) -> None:
    _mapping(qrels, "qrels")
    query_ids = {query.query_id for query in queries}
    if not queries or len(queries) != len(query_ids) or query_ids != set(qrels):
        raise ValueError("Queries and qrels do not agree within the selected split")
    allowed = {
        "JOB_SEARCH": {job.doc.doc_id for job in jobs},
        "PROFILE_SEARCH": {profile.doc.doc_id for profile in profiles},
    }
    for query in queries:
        grades = _mapping(qrels[query.query_id], "query qrels")
        if not grades.keys() <= allowed[query.task_type]:
            raise ValueError("Qrel references a document outside the authorized split corpus")


def prepare_split(
    split: str,
    queries: Sequence[Mapping[str, Any]],
    qrels: Mapping[str, Mapping[str, int]],
    job_docs: Sequence[AuthorizedDoc],
    profile_docs: Sequence[AuthorizedDoc],
    jobs: Mapping[str, Mapping[str, Any]],
    profiles: Mapping[str, Mapping[str, Any]],
    taxonomy: CompiledTaxonomy,
) -> PreparedSplit:
    if split not in VALID_SPLITS:
        raise ValueError("Invalid split")
    parsed = tuple(_query(_mapping(row, "query"), split) for row in queries)
    job_features = _documents(job_docs, jobs, "JOB")
    profile_features = _documents(profile_docs, profiles, "PROFILE")
    _verify_qrels(parsed, qrels, job_features, profile_features)
    return PreparedSplit(
        split,
        parsed,
        qrels,
        job_features,
        profile_features,
        TfidfIndex(job_features, taxonomy),
        TfidfIndex(profile_features, taxonomy),
    )


@dataclass(frozen=True)
class _Case:
    document: Document
    values: Components


def _split_cases(split: PreparedSplit) -> dict[str, tuple[_Case, ...]]:
    corpora = {
        "JOB_SEARCH": (split.jobs, split.job_index),
        "PROFILE_SEARCH": (split.profiles, split.profile_index),
    }
    vectors = {
        task: [index.vector(doc.doc.authorized_text) for doc in docs]
        for task, (docs, index) in corpora.items()
    }
    cases: dict[str, tuple[_Case, ...]] = {}
    for query in split.queries:
        docs, index = corpora[query.task_type]
        qvec = index.vector(query.text)
        cases[query.query_id] = tuple(
            _Case(doc, components(query, doc, index, qvec, document_vector=dvec))
            for doc, dvec in zip(docs, vectors[query.task_type])
        )
    return cases


def _rank(cases: Sequence[_Case], weights: Weights) -> tuple[Ranked, ...]:
    ranked = [_ranked_document(case.document, _aggregate(case.values, weights)) for case in cases]
    return tuple(sorted(ranked, key=Ranked.sort_key))


def _evaluate(split: PreparedSplit, cases: Mapping[str, Sequence[_Case]], weights: Weights) -> Ranking:
    ranked = {qid: _rank(rows, weights) for qid, rows in cases.items()}
    metadata = {query.query_id: {"split": query.split, "taskType": query.task_type} for query in split.queries}
    metrics = evaluate_ranking_run(
        split.qrels,
        {qid: [item.doc_id for item in sequence] for qid, sequence in ranked.items()},
        ks=(5, 10),
        min_relevant_grade=2,
        query_metadata=metadata,
    )
    return Ranking(metrics, ranked)


def _selection_key(metrics: Mapping[str, Any], candidate: Weights) -> tuple[float, float, float, int, Weights]:
    macro = metrics["macro"]
    movement = sum(abs(value - base) for value, base in zip(candidate, BASELINE_WEIGHTS))
    return -macro["ndcgAtK"]["10"], -macro["precisionAtK"]["10"], -macro["mrr"], movement, candidate


def calibrate(split: PreparedSplit, step: int = 10) -> CalibrationResult:
    if split.name != "calibration" or any(query.split != "calibration" for query in split.queries):
        raise ValueError("Weight selection requires a calibration-only split")
    candidates = weight_grid(step)
    cases = _split_cases(split)
    best: CalibrationResult | None = None
    for weights in candidates:
        measured = _evaluate(split, cases, weights).metrics
        if best is None or _selection_key(measured, weights) < _selection_key(best.metrics, best.weights):
            best = CalibrationResult(weights, measured, len(candidates))
    if best is None:
        raise RuntimeError("Weight grid must include the baseline")
    return best


def evaluate_held_out(split: PreparedSplit, weights: Weights) -> HeldOutResult:
    if split.name != "held_out" or any(query.split != "held_out" for query in split.queries):
        raise ValueError("One-shot evaluation requires a held-out split")
    calibrated = validate_weights(weights)
    cases = _split_cases(split)
    return HeldOutResult(_evaluate(split, cases, BASELINE_WEIGHTS), _evaluate(split, cases, calibrated))
