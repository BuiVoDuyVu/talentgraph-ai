"""Comparable offline Keyword, Semantic, and Hybrid RRF retrievers with zero split leakage (TG-041)."""

from __future__ import annotations

from collections import Counter
from dataclasses import dataclass
import hashlib
import math
import re
import struct
from typing import Any, Final, Mapping, Sequence
import unicodedata
import uuid

from eval.metrics.ranking import VALID_SPLITS, VALID_TASK_TYPES, evaluate_ranking_run
from eval.taxonomy.normalizer import STATUS_MAPPED, CompiledTaxonomy, is_safe_trimmed_string

TECH_TOKEN_RE: Final[re.Pattern[str]] = re.compile(r"[a-z0-9][a-z0-9+#._/-]*|\.[a-z0-9]+")
SIMPLE_FTS_TOKEN_RE: Final[re.Pattern[str]] = re.compile(r"[a-z0-9]+")
HASH1536_DIMS: Final[int] = 1536
BM25_K1: Final[float] = 1.2
BM25_B: Final[float] = 0.75
RRF_ABLATION_KS: Final[tuple[int, ...]] = (20, 40, 60, 80, 100)
DEFAULT_POOL_SIZE: Final[int] = 100
PRD_HYBRID_P10_TARGET: Final[float] = 0.80

_JAVA_CTRL_WHITESPACE: Final[frozenset[int]] = frozenset(
    {0x0009, 0x000A, 0x000B, 0x000C, 0x000D, 0x001C, 0x001D, 0x001E, 0x001F}
)
_JAVA_NON_BREAKING_SPACES: Final[frozenset[int]] = frozenset({0x00A0, 0x2007, 0x202F})


@dataclass(frozen=True)
class AuthorizedDoc:
    doc_id: str
    uuid_unsigned: int
    doc_type: str  # "JOB" | "PROFILE"
    authorized_text: str
    location: str
    experience_band: str
    supported_skill_ids: frozenset[str]


def _parse_canonical_uuid(raw: Any, label: str = "UUID") -> tuple[str, int]:
    """Require canonical lowercase 36-char hyphenated UUID string (reject uppercase/braced/32-hex)."""
    if not is_safe_trimmed_string(raw, max_len=36) or len(raw) != 36:
        raise ValueError(f"Invalid canonical {label}: {raw!r}")
    try:
        parsed = uuid.UUID(raw)
    except ValueError as exc:
        raise ValueError(f"Invalid canonical {label}: {raw!r}") from exc
    if str(parsed) != raw:
        raise ValueError(f"Non-canonical {label} (expected lowercase hyphenated UUID): {raw!r}")
    return raw, parsed.int


def _uuid_unsigned(doc_id: str) -> int:
    return _parse_canonical_uuid(doc_id, "documentId")[1]


def _is_java_whitespace(ch: str) -> bool:
    """Exact mirror of Java Character.isWhitespace(int codePoint) for MockEmbeddingProvider parity."""
    cp = ord(ch)
    if cp in _JAVA_CTRL_WHITESPACE:
        return True
    if cp in _JAVA_NON_BREAKING_SPACES:
        return False
    return unicodedata.category(ch) in ("Zs", "Zl", "Zp")


def _tokenize_java_whitespace(text: str) -> list[str]:
    tokens: list[str] = []
    n = len(text)
    i = 0
    while i < n:
        while i < n and _is_java_whitespace(text[i]):
            i += 1
        start = i
        while i < n and not _is_java_whitespace(text[i]):
            i += 1
        if i > start:
            tokens.append(text[start:i])
    return tokens


def _tokenize_simple_fts(text: str) -> list[str]:
    """Mirror PostgreSQL plainto_tsquery('simple', ...) ASCII/alnum lower tokens."""
    return SIMPLE_FTS_TOKEN_RE.findall(text.lower())


def _tokenize_tech_lexical(text: str) -> list[str]:
    """Tokenize lowercase technical terms while preserving c++, c#, .net, node.js, ci/cd, pg_vector."""
    raw = TECH_TOKEN_RE.findall(text.lower())
    out: list[str] = []
    for tok in raw:
        cleaned = tok.strip(".-/")
        if not cleaned and tok in (".net",):
            cleaned = tok
        elif tok.startswith(".net"):
            cleaned = tok.rstrip(".-/")
        if cleaned:
            out.append(cleaned)
    return out


class _FastTaxonomyExpander:
    """Pre-indexed unambiguous eval-1 phrase matcher (O(1) first-token gate across all mapped keys)."""

    def __init__(self, taxonomy: CompiledTaxonomy) -> None:
        self._unigram: dict[str, str] = {}
        self._ngrams_by_len: dict[int, dict[tuple[str, ...], str]] = {}
        self._ngram_first_by_len: dict[int, set[str]] = {}
        for key in taxonomy.term_targets.keys():
            res = taxonomy.lookup(key)
            if res.status != STATUS_MAPPED or res.canonical_skill_id is None:
                continue
            parts = _tokenize_tech_lexical(key)
            if not parts:
                continue
            concept = f"__skill__:{res.canonical_skill_id}"
            plen = len(parts)
            if plen == 1:
                self._unigram[parts[0]] = concept
            else:
                self._ngrams_by_len.setdefault(plen, {})[tuple(parts)] = concept
                self._ngram_first_by_len.setdefault(plen, set()).add(parts[0])
        self._multi_lens = tuple(sorted(self._ngrams_by_len.keys()))

    def expand(self, text: str) -> list[str]:
        base = _tokenize_tech_lexical(text)
        expanded = list(base)
        n = len(base)
        uni = self._unigram
        for i, tok in enumerate(base):
            c1 = uni.get(tok)
            if c1 is not None:
                expanded.append(c1)
                expanded.append(c1)
            for plen in self._multi_lens:
                if i + plen <= n and tok in self._ngram_first_by_len[plen]:
                    c_n = self._ngrams_by_len[plen].get(tuple(base[i : i + plen]))
                    if c_n is not None:
                        expanded.append(c_n)
                        expanded.append(c_n)
        return expanded


def mock_hash1536_sparse(text: str, *, dimensions: int = HASH1536_DIMS) -> dict[int, float]:
    """Exact Python mirror of MockEmbeddingProvider.java (mock:hash-1536:v1:1536) in sparse L2 form."""
    if not isinstance(text, str):
        raise ValueError(f"text must be a string, got {type(text).__name__}")
    if not isinstance(dimensions, int) or isinstance(dimensions, bool) or dimensions < 1:
        raise ValueError(f"dimensions must be positive int, got {dimensions!r}")
    tokens = _tokenize_java_whitespace(text)
    if not tokens:
        return {}
    accum: dict[int, float] = {}
    for token in tokens:
        digest = hashlib.sha256(token.encode("utf-8")).digest()
        unsigned32 = struct.unpack(">I", digest[:4])[0]
        bucket = unsigned32 % dimensions
        accum[bucket] = accum.get(bucket, 0.0) + 1.0
    norm = math.sqrt(sum(v * v for v in accum.values()))
    if not math.isfinite(norm) or norm <= 0.0:
        return {}
    # Mirror MockEmbeddingProvider.java float32 cast (float)(accum[i] / norm) for exact parity.
    vec: dict[int, float] = {}
    for bucket, val in accum.items():
        f32 = struct.unpack(">f", struct.pack(">f", val / norm))[0]
        if math.isfinite(f32) and f32 != 0.0:
            vec[bucket] = f32
    return vec


def _validate_sparse_vector(vec: Mapping[Any, float], label: str) -> None:
    if not isinstance(vec, Mapping):
        raise ValueError(f"{label} must be a mapping")
    for val in vec.values():
        if isinstance(val, bool) or not isinstance(val, (int, float)) or not math.isfinite(val):
            raise ValueError(f"Non-finite vector component in {label}: {val!r}")


def sparse_cosine_similarity(vec_a: Mapping[Any, float], vec_b: Mapping[Any, float]) -> float:
    """Compute exact cosine similarity between two pre-L2-normalized sparse vectors (rejects NaN/Inf)."""
    _validate_sparse_vector(vec_a, "vec_a")
    _validate_sparse_vector(vec_b, "vec_b")
    if not vec_a or not vec_b:
        return 0.0
    if len(vec_a) > len(vec_b):
        vec_a, vec_b = vec_b, vec_a
    dot = 0.0
    for key, val in vec_a.items():
        other = vec_b.get(key)
        if other is not None:
            dot += val * other
    if not math.isfinite(dot):
        raise ValueError(f"Non-finite cosine dot product: {dot!r}")
    return max(0.0, min(1.0, dot))


def _require_mapping(value: Any, label: str) -> Mapping[str, Any]:
    if not isinstance(value, Mapping):
        raise ValueError(f"Expected mapping for {label}, got {type(value).__name__}")
    return value


def _require_nonempty_str(mapping: Mapping[str, Any], field: str, label: str) -> str:
    val = mapping.get(field)
    if not isinstance(val, str) or not val.strip():
        raise ValueError(f"Invalid or missing string field {field!r} on {label}")
    return val


def build_authorized_split_corpus(
    jobs: Sequence[Mapping[str, Any]],
    profiles: Sequence[Mapping[str, Any]],
    sidecar_by_id: Mapping[str, Mapping[str, Any]],
    taxonomy_by_id: Mapping[str, Any],
    *,
    split: str,
) -> tuple[list[AuthorizedDoc], list[AuthorizedDoc]]:
    """Build split-isolated authorized JOB and OPTED-IN PROFILE documents (zero sidecar feature leakage)."""
    if not isinstance(split, str) or split not in VALID_SPLITS:
        raise ValueError(f"Invalid split: {split!r}")
    if isinstance(jobs, (str, bytes)) or not isinstance(jobs, Sequence):
        raise ValueError("jobs must be a sequence of job mappings")
    if isinstance(profiles, (str, bytes)) or not isinstance(profiles, Sequence):
        raise ValueError("profiles must be a sequence of profile mappings")
    if not isinstance(sidecar_by_id, Mapping):
        raise ValueError("sidecar_by_id must be a mapping")
    if not isinstance(taxonomy_by_id, Mapping):
        raise ValueError("taxonomy_by_id must be a mapping")

    seen_job_ids: set[str] = set()
    split_jobs: list[AuthorizedDoc] = []
    for idx, raw_job in enumerate(jobs):
        job = _require_mapping(raw_job, f"jobs[{idx}]")
        jid, j_unsigned = _parse_canonical_uuid(job.get("jobId"), f"jobs[{idx}].jobId")
        if jid in seen_job_ids:
            raise ValueError(f"Duplicate jobId in corpus: {jid!r}")
        seen_job_ids.add(jid)

        sc = sidecar_by_id.get(jid)
        if not isinstance(sc, Mapping) or sc.get("recordType") != "JOB":
            raise ValueError(f"Missing or invalid JOB sidecar entry for jobId {jid!r}")
        sc_split = sc.get("split")
        if not isinstance(sc_split, str) or sc_split not in VALID_SPLITS:
            raise ValueError(f"Invalid sidecar split for jobId {jid!r}: {sc_split!r}")
        state = _require_nonempty_str(job, "state", f"jobs[{idx}]")
        if sc_split != split or state != "PUBLISHED":
            continue

        title = _require_nonempty_str(job, "title", f"jobs[{idx}]")
        location = _require_nonempty_str(job, "location", f"jobs[{idx}]")
        description = _require_nonempty_str(job, "description", f"jobs[{idx}]")
        req_text = _require_nonempty_str(job, "requirementsText", f"jobs[{idx}]")
        emp_type = _require_nonempty_str(job, "employmentType", f"jobs[{idx}]")
        exp_band = _require_nonempty_str(job, "experienceBand", f"jobs[{idx}]")

        raw_reqs = job.get("requirements")
        if isinstance(raw_reqs, (str, bytes)) or not isinstance(raw_reqs, Sequence):
            raise ValueError(f"Invalid requirements sequence on jobId {jid!r}")
        req_ids: set[str] = set()
        req_names: list[str] = []
        for r_idx, raw_req in enumerate(raw_reqs):
            req = _require_mapping(raw_req, f"jobs[{idx}].requirements[{r_idx}]")
            cid, _ = _parse_canonical_uuid(req.get("canonicalSkillId"), f"jobs[{idx}].requirements[{r_idx}].canonicalSkillId")
            req_ids.add(cid)
            entry = taxonomy_by_id.get(cid)
            if entry is not None:
                req_names.append(entry.display_name)
        auth_parts = [title, location, description, req_text, emp_type, exp_band, " ".join(sorted(set(req_names)))]
        split_jobs.append(
            AuthorizedDoc(
                doc_id=jid,
                uuid_unsigned=j_unsigned,
                doc_type="JOB",
                authorized_text="\n".join(p for p in auth_parts if p),
                location=location,
                experience_band=exp_band,
                supported_skill_ids=frozenset(req_ids),
            )
        )

    seen_profile_ids: set[str] = set()
    split_profiles: list[AuthorizedDoc] = []
    for idx, raw_prof in enumerate(profiles):
        prof = _require_mapping(raw_prof, f"profiles[{idx}]")
        pid, p_unsigned = _parse_canonical_uuid(prof.get("profileId"), f"profiles[{idx}].profileId")
        if pid in seen_profile_ids:
            raise ValueError(f"Duplicate profileId in corpus: {pid!r}")
        seen_profile_ids.add(pid)

        sc = sidecar_by_id.get(pid)
        if not isinstance(sc, Mapping) or sc.get("recordType") != "PROFILE":
            raise ValueError(f"Missing or invalid PROFILE sidecar entry for profileId {pid!r}")
        sc_split = sc.get("split")
        if not isinstance(sc_split, str) or sc_split not in VALID_SPLITS:
            raise ValueError(f"Invalid sidecar split for profileId {pid!r}: {sc_split!r}")

        opt_in = prof.get("discoveryOptIn")
        if not isinstance(opt_in, bool):
            raise ValueError(f"discoveryOptIn must be boolean on profileId {pid!r}, got {opt_in!r}")
        if sc_split != split or opt_in is not True:
            continue

        headline = _require_nonempty_str(prof, "headline", f"profiles[{idx}]")
        location = _require_nonempty_str(prof, "location", f"profiles[{idx}]")
        exp_band = _require_nonempty_str(prof, "experienceBand", f"profiles[{idx}]")
        raw_facts = prof.get("facts")
        if isinstance(raw_facts, (str, bytes)) or not isinstance(raw_facts, Sequence):
            raise ValueError(f"Invalid facts sequence on profileId {pid!r}")

        supported_ids: set[str] = set()
        supported_names: list[str] = []
        for f_idx, raw_fact in enumerate(raw_facts):
            fact = _require_mapping(raw_fact, f"profiles[{idx}].facts[{f_idx}]")
            if fact.get("factType") == "SKILL" and fact.get("assertionStatus") == "SUPPORTED":
                cid_raw = fact.get("canonicalSkillId")
                val = fact.get("value")
                if cid_raw is not None:
                    cid, _ = _parse_canonical_uuid(cid_raw, f"profiles[{idx}].facts[{f_idx}].canonicalSkillId")
                    supported_ids.add(cid)
                if isinstance(val, str) and val.strip():
                    supported_names.append(val)
        auth_parts = [headline, location, exp_band, " ".join(sorted(set(supported_names)))]
        split_profiles.append(
            AuthorizedDoc(
                doc_id=pid,
                uuid_unsigned=p_unsigned,
                doc_type="PROFILE",
                authorized_text="\n".join(p for p in auth_parts if p),
                location=location,
                experience_band=exp_band,
                supported_skill_ids=frozenset(supported_ids),
            )
        )

    split_jobs.sort(key=lambda d: d.uuid_unsigned)
    split_profiles.sort(key=lambda d: d.uuid_unsigned)
    return split_jobs, split_profiles


@dataclass(frozen=True)
class _RrfScore:
    """Exact rational RRF score matching ReciprocalRankFusion.java (zero big-int LCM or float drift)."""

    num: int
    den: int

    def __lt__(self, other: "_RrfScore") -> bool:
        return self.num * other.den < other.num * self.den

    def __eq__(self, other: object) -> bool:
        if not isinstance(other, _RrfScore):
            return NotImplemented
        return self.num * other.den == other.num * self.den


@dataclass(frozen=True)
class _RrfEntry:
    score: _RrfScore
    uuid_unsigned: int
    doc_id: str

    def __lt__(self, other: "_RrfEntry") -> bool:
        if self.score != other.score:
            return other.score < self.score
        return self.uuid_unsigned < other.uuid_unsigned


def _rrf_score_for(rk: int | None, rs: int | None, k: int) -> _RrfScore:
    if rk is not None and rs is not None:
        d1 = k + rk
        d2 = k + rs
        raw_num = d1 + d2
        raw_den = d1 * d2
        g = math.gcd(raw_num, raw_den)
        return _RrfScore(raw_num // g, raw_den // g)
    rank = rk if rk is not None else rs
    assert rank is not None
    return _RrfScore(1, k + rank)


def rrf_fuse(
    keyword_ids: Sequence[str],
    semantic_ids: Sequence[str],
    *,
    k: int = 60,
    pool_size: int = DEFAULT_POOL_SIZE,
) -> list[str]:
    """Exact rational Reciprocal Rank Fusion matching ReciprocalRankFusion.java (1/(k+r) + unsigned UUID)."""
    if not isinstance(k, int) or isinstance(k, bool) or k < 1:
        raise ValueError(f"RRF k must be a positive integer, got {k!r}")
    if not isinstance(pool_size, int) or isinstance(pool_size, bool) or pool_size < 1:
        raise ValueError(f"pool_size must be a positive integer, got {pool_size!r}")
    if isinstance(keyword_ids, (str, bytes)) or not isinstance(keyword_ids, Sequence):
        raise ValueError("keyword_ids must be a sequence of canonical UUID strings")
    if isinstance(semantic_ids, (str, bytes)) or not isinstance(semantic_ids, Sequence):
        raise ValueError("semantic_ids must be a sequence of canonical UUID strings")

    unsigned_by_id: dict[str, int] = {}
    kw_ranks: dict[str, int] = {}
    for raw_id in keyword_ids:
        doc_id, u_val = _parse_canonical_uuid(raw_id, "keyword doc_id")
        if doc_id not in kw_ranks:
            kw_ranks[doc_id] = len(kw_ranks) + 1
            unsigned_by_id[doc_id] = u_val
            if len(kw_ranks) == pool_size:
                break

    sem_ranks: dict[str, int] = {}
    for raw_id in semantic_ids:
        doc_id, u_val = _parse_canonical_uuid(raw_id, "semantic doc_id")
        if doc_id not in sem_ranks:
            sem_ranks[doc_id] = len(sem_ranks) + 1
            unsigned_by_id[doc_id] = u_val
            if len(sem_ranks) == pool_size:
                break

    universe = set(kw_ranks.keys()) | set(sem_ranks.keys())
    if not universe:
        return []

    entries = [
        _RrfEntry(_rrf_score_for(kw_ranks.get(doc_id), sem_ranks.get(doc_id), k), unsigned_by_id[doc_id], doc_id)
        for doc_id in universe
    ]
    entries.sort()
    return [e.doc_id for e in entries]


def _validate_search_args(
    query_text: Any,
    pool_size: Any,
    experience_band: Any,
    location: Any,
) -> tuple[str, int, str | None, str | None]:
    if not isinstance(query_text, str):
        raise ValueError(f"query_text must be a string, got {type(query_text).__name__}")
    if not isinstance(pool_size, int) or isinstance(pool_size, bool) or pool_size < 1:
        raise ValueError(f"pool_size must be a positive integer, got {pool_size!r}")
    if experience_band is not None and not isinstance(experience_band, str):
        raise ValueError(f"experience_band must be a string or None, got {type(experience_band).__name__}")
    if location is not None and not isinstance(location, str):
        raise ValueError(f"location must be a string or None, got {type(location).__name__}")
    return query_text, pool_size, experience_band, location


class CorpusRetrieverIndex:
    """Deterministic multi-retriever index over one split-isolated authorized corpus (JOB or PROFILE)."""

    def __init__(self, docs: Sequence[AuthorizedDoc], eval1_taxonomy: CompiledTaxonomy) -> None:
        if isinstance(docs, (str, bytes)) or not isinstance(docs, Sequence):
            raise ValueError("docs must be a sequence of AuthorizedDoc")
        seen_ids: set[str] = set()
        validated_docs: list[AuthorizedDoc] = []
        for idx, doc in enumerate(docs):
            if not isinstance(doc, AuthorizedDoc):
                raise ValueError(f"docs[{idx}] must be an AuthorizedDoc")
            cid, u_val = _parse_canonical_uuid(doc.doc_id, f"docs[{idx}].doc_id")
            if u_val != doc.uuid_unsigned:
                raise ValueError(f"docs[{idx}] uuid_unsigned mismatch for {cid!r}")
            if cid in seen_ids:
                raise ValueError(f"Duplicate doc_id in CorpusRetrieverIndex: {cid!r}")
            seen_ids.add(cid)
            validated_docs.append(doc)
        validated_docs.sort(key=lambda d: d.uuid_unsigned)
        self.docs = tuple(validated_docs)
        self.eval1_taxonomy = eval1_taxonomy
        self._expander = _FastTaxonomyExpander(eval1_taxonomy)
        n_docs = len(self.docs)

        self._fts_tfs: list[Counter[str]] = []
        self._fts_lens: list[int] = []
        self._fts_postings: dict[str, list[int]] = {}

        self._bm25_tfs: list[Counter[str]] = []
        self._bm25_lens: list[int] = []
        self._bm25_postings: dict[str, list[int]] = {}

        self._hash1536_vecs: list[dict[int, float]] = []
        self._hash1536_postings: dict[int, list[int]] = {}

        eval1_tfs: list[Counter[str]] = []
        eval1_df: Counter[str] = Counter()

        for idx, doc in enumerate(self.docs):
            fts_tokens = _tokenize_simple_fts(doc.authorized_text)
            fts_tf = Counter(fts_tokens)
            self._fts_tfs.append(fts_tf)
            self._fts_lens.append(max(1, len(fts_tokens)))
            for tok in fts_tf:
                self._fts_postings.setdefault(tok, []).append(idx)

            bm_tokens = _tokenize_tech_lexical(doc.authorized_text)
            bm_tf = Counter(bm_tokens)
            self._bm25_tfs.append(bm_tf)
            self._bm25_lens.append(max(1, len(bm_tokens)))
            for tok in bm_tf:
                self._bm25_postings.setdefault(tok, []).append(idx)

            h_vec = mock_hash1536_sparse(doc.authorized_text)
            self._hash1536_vecs.append(h_vec)
            for bucket in h_vec:
                self._hash1536_postings.setdefault(bucket, []).append(idx)

            e1_tokens = self._expander.expand(doc.authorized_text)
            e1_tf = Counter(e1_tokens)
            eval1_tfs.append(e1_tf)
            for tok in e1_tf:
                eval1_df[tok] += 1

        self._avg_bm25_len = (sum(self._bm25_lens) / n_docs) if n_docs > 0 else 1.0
        self._bm25_idf: dict[str, float] = {
            tok: math.log(1.0 + (n_docs - len(plist) + 0.5) / (len(plist) + 0.5))
            for tok, plist in self._bm25_postings.items()
        }

        self._eval1_idf: dict[str, float] = {
            tok: math.log((1.0 + n_docs) / (1.0 + df)) + 1.0
            for tok, df in eval1_df.items()
        }
        self._eval1_vecs: list[dict[str, float]] = []
        self._eval1_postings: dict[str, list[int]] = {}
        for idx, tf in enumerate(eval1_tfs):
            raw_vec = {tok: (1.0 + math.log(cnt)) * self._eval1_idf[tok] for tok, cnt in tf.items()}
            norm = math.sqrt(sum(v * v for v in raw_vec.values()))
            norm_vec = {tok: v / norm for tok, v in raw_vec.items()} if norm > 0.0 else {}
            self._eval1_vecs.append(norm_vec)
            for tok in norm_vec:
                self._eval1_postings.setdefault(tok, []).append(idx)

    def _matches_facets(self, doc: AuthorizedDoc, experience_band: str | None, location: str | None) -> bool:
        if experience_band is not None and doc.experience_band != experience_band:
            return False
        if location is not None and location.lower() not in doc.location.lower():
            return False
        return True

    def search_pg_fts(
        self,
        query_text: str,
        *,
        pool_size: int = DEFAULT_POOL_SIZE,
        experience_band: str | None = None,
        location: str | None = None,
    ) -> list[str]:
        """Mirror PostgreSQL plainto_tsquery('simple', q) strict AND-conjunction with TF density rank."""
        query_text, pool_size, experience_band, location = _validate_search_args(
            query_text, pool_size, experience_band, location
        )
        q_tokens = list(dict.fromkeys(_tokenize_simple_fts(query_text)))
        if not q_tokens:
            return []
        posting_lists = [self._fts_postings.get(tok, []) for tok in q_tokens]
        if any(not pl for pl in posting_lists):
            return []
        posting_lists.sort(key=len)
        candidates = set(posting_lists[0])
        for pl in posting_lists[1:]:
            candidates &= set(pl)
            if not candidates:
                return []

        scored: list[tuple[float, int, str]] = []
        for idx in candidates:
            doc = self.docs[idx]
            if not self._matches_facets(doc, experience_band, location):
                continue
            tf_sum = sum(self._fts_tfs[idx][tok] for tok in q_tokens)
            rank = round(tf_sum / (self._fts_lens[idx] + 1.0), 6)
            scored.append((-rank, doc.uuid_unsigned, doc.doc_id))
        scored.sort(key=lambda item: (item[0], item[1]))
        return [item[2] for item in scored[:pool_size]]

    def search_bm25(
        self,
        query_text: str,
        *,
        pool_size: int = DEFAULT_POOL_SIZE,
        experience_band: str | None = None,
        location: str | None = None,
    ) -> list[str]:
        """Okapi BM25 OR-ranked lexical retrieval with unsigned UUID tie-break."""
        query_text, pool_size, experience_band, location = _validate_search_args(
            query_text, pool_size, experience_band, location
        )
        q_tokens = _tokenize_tech_lexical(query_text)
        if not q_tokens:
            return []
        q_counts = Counter(q_tokens)
        candidate_idxs: set[int] = set()
        for tok in q_counts:
            candidate_idxs.update(self._bm25_postings.get(tok, ()))
        if not candidate_idxs:
            return []

        scored: list[tuple[float, int, str]] = []
        for idx in candidate_idxs:
            doc = self.docs[idx]
            if not self._matches_facets(doc, experience_band, location):
                continue
            dl = self._bm25_lens[idx]
            norm_len = BM25_K1 * (1.0 - BM25_B + BM25_B * (dl / self._avg_bm25_len))
            score = 0.0
            tfs = self._bm25_tfs[idx]
            for tok, q_tf in q_counts.items():
                tf = tfs.get(tok, 0)
                if tf > 0:
                    idf = self._bm25_idf[tok]
                    score += q_tf * idf * ((tf * (BM25_K1 + 1.0)) / (tf + norm_len))
            if score > 0.0:
                scored.append((-round(score, 6), doc.uuid_unsigned, doc.doc_id))
        scored.sort(key=lambda item: (item[0], item[1]))
        return [item[2] for item in scored[:pool_size]]

    def search_mock_hash1536(
        self,
        query_text: str,
        *,
        pool_size: int = DEFAULT_POOL_SIZE,
        experience_band: str | None = None,
        location: str | None = None,
    ) -> list[str]:
        """Exact MockEmbeddingProvider (mock:hash-1536:v1:1536) cosine retrieval with unsigned UUID tie-break."""
        query_text, pool_size, experience_band, location = _validate_search_args(
            query_text, pool_size, experience_band, location
        )
        q_vec = mock_hash1536_sparse(query_text)
        if not q_vec:
            return []
        candidate_idxs: set[int] = set()
        for bucket in q_vec:
            candidate_idxs.update(self._hash1536_postings.get(bucket, ()))

        scored: list[tuple[float, int, str]] = []
        for idx in candidate_idxs:
            doc = self.docs[idx]
            if not self._matches_facets(doc, experience_band, location):
                continue
            sim = sparse_cosine_similarity(q_vec, self._hash1536_vecs[idx])
            dist = round(max(0.0, 1.0 - sim), 6)
            # Only rank strictly sub-1.0 distances ahead of zero-similarity docs; dist==1.0 ties in unsigned UUID order.
            if dist < 1.0:
                scored.append((dist, doc.uuid_unsigned, doc.doc_id))
        scored.sort(key=lambda item: (item[0], item[1]))
        result = [item[2] for item in scored[:pool_size]]
        if len(result) < pool_size:
            taken = set(result)
            for doc in self.docs:
                if doc.doc_id in taken:
                    continue
                if not self._matches_facets(doc, experience_band, location):
                    continue
                result.append(doc.doc_id)
                if len(result) == pool_size:
                    break
        return result

    def search_semantic_eval1(
        self,
        query_text: str,
        *,
        pool_size: int = DEFAULT_POOL_SIZE,
        experience_band: str | None = None,
        location: str | None = None,
    ) -> list[str]:
        """Offline eval-1 taxonomy-expanded TF-IDF cosine retrieval with unsigned UUID tie-break."""
        query_text, pool_size, experience_band, location = _validate_search_args(
            query_text, pool_size, experience_band, location
        )
        q_tokens = self._expander.expand(query_text)
        q_tf = Counter(q_tokens)
        raw_q = {
            tok: (1.0 + math.log(cnt)) * self._eval1_idf[tok]
            for tok, cnt in q_tf.items()
            if tok in self._eval1_idf
        }
        q_norm = math.sqrt(sum(v * v for v in raw_q.values()))
        if q_norm <= 0.0:
            return []
        q_vec = {tok: v / q_norm for tok, v in raw_q.items()}

        candidate_idxs: set[int] = set()
        for tok in q_vec:
            candidate_idxs.update(self._eval1_postings.get(tok, ()))

        scored: list[tuple[float, int, str]] = []
        for idx in candidate_idxs:
            doc = self.docs[idx]
            if not self._matches_facets(doc, experience_band, location):
                continue
            sim = sparse_cosine_similarity(q_vec, self._eval1_vecs[idx])
            if sim > 0.0:
                dist = round(max(0.0, 1.0 - sim), 6)
                scored.append((dist, doc.uuid_unsigned, doc.doc_id))
        scored.sort(key=lambda item: (item[0], item[1]))
        return [item[2] for item in scored[:pool_size]]


def _validate_positive_unique_ints(values: Any, label: str) -> tuple[int, ...]:
    if isinstance(values, (str, bytes)) or not isinstance(values, Sequence) or not values:
        raise ValueError(f"{label} must be a non-empty sequence of unique positive integers")
    out: list[int] = []
    seen: set[int] = set()
    for val in values:
        if not isinstance(val, int) or isinstance(val, bool) or val < 1:
            raise ValueError(f"Invalid value in {label}: {val!r}")
        if val in seen:
            raise ValueError(f"Duplicate value in {label}: {val}")
        seen.add(val)
        out.append(val)
    return tuple(out)


def run_ranking_experiments(
    queries: Sequence[Mapping[str, Any]],
    queries_qrels: Mapping[str, Mapping[str, int]],
    query_meta: Mapping[str, Mapping[str, Any]],
    job_docs: Sequence[AuthorizedDoc],
    profile_docs: Sequence[AuthorizedDoc],
    eval1_taxonomy: CompiledTaxonomy,
    *,
    pool_size: int = DEFAULT_POOL_SIZE,
    ks: Sequence[int] = (5, 10),
    rrf_ks: Sequence[int] = RRF_ABLATION_KS,
) -> dict[str, Any]:
    """Execute comparable Keyword, Semantic, and Hybrid RRF experiments on identical split documents."""
    if not isinstance(pool_size, int) or isinstance(pool_size, bool) or pool_size < 1:
        raise ValueError(f"pool_size must be a positive integer, got {pool_size!r}")
    validated_ks = _validate_positive_unique_ints(ks, "ks")
    if 5 not in validated_ks or 10 not in validated_ks:
        raise ValueError(f"ks must include cutoffs 5 and 10, got {validated_ks!r}")
    validated_rrf_ks = _validate_positive_unique_ints(rrf_ks, "rrf_ks")

    if isinstance(queries, (str, bytes)) or not isinstance(queries, Sequence) or not queries:
        raise ValueError("queries must be a non-empty sequence of query mappings")
    if not isinstance(queries_qrels, Mapping) or not queries_qrels:
        raise ValueError("queries_qrels must be a non-empty mapping")
    if not isinstance(query_meta, Mapping):
        raise ValueError("query_meta must be a mapping")

    for idx, doc in enumerate(job_docs):
        if not isinstance(doc, AuthorizedDoc) or doc.doc_type != "JOB":
            raise ValueError(f"job_docs[{idx}] must be an AuthorizedDoc with doc_type='JOB'")
    for idx, doc in enumerate(profile_docs):
        if not isinstance(doc, AuthorizedDoc) or doc.doc_type != "PROFILE":
            raise ValueError(f"profile_docs[{idx}] must be an AuthorizedDoc with doc_type='PROFILE'")

    job_index = CorpusRetrieverIndex(job_docs, eval1_taxonomy)
    profile_index = CorpusRetrieverIndex(profile_docs, eval1_taxonomy)

    validated_queries: list[tuple[str, str, str]] = []
    seen_qids: set[str] = set()
    for idx, raw_q in enumerate(queries):
        q = _require_mapping(raw_q, f"queries[{idx}]")
        qid = q.get("queryId")
        if not is_safe_trimmed_string(qid, max_len=128):
            raise ValueError(f"Invalid queryId on queries[{idx}]: {qid!r}")
        if qid in seen_qids:
            raise ValueError(f"Duplicate queryId in queries: {qid!r}")
        seen_qids.add(qid)
        q_text = _require_nonempty_str(q, "queryText", f"queries[{idx}]")
        task_type = q.get("taskType")
        if not isinstance(task_type, str) or task_type not in VALID_TASK_TYPES:
            raise ValueError(f"Invalid taskType on query {qid!r}: {task_type!r}")
        validated_queries.append((qid, q_text, task_type))

    if seen_qids != set(queries_qrels.keys()):
        raise ValueError("queries queryId set does not match evaluated queries_qrels keys")

    runs: dict[str, dict[str, list[str]]] = {
        "keyword_pg_fts": {},
        "keyword_bm25": {},
        "semantic_mock_hash1536": {},
        "semantic_tfidf_eval1": {},
        "hybrid_rrf_pg_fts_mock_k60": {},
        "hybrid_rrf_bm25_mock_k60": {},
        "hybrid_rrf_pg_fts_eval1_k60": {},
    }
    for rrf_k in validated_rrf_ks:
        runs[f"hybrid_rrf_bm25_eval1_k{rrf_k}"] = {}

    for qid, q_text, task_type in validated_queries:
        if task_type == "JOB_SEARCH":
            index = job_index
        elif task_type == "PROFILE_SEARCH":
            index = profile_index
        else:
            raise ValueError(f"Unsupported taskType: {task_type!r}")

        pg_fts_ids = index.search_pg_fts(q_text, pool_size=pool_size)
        bm25_ids = index.search_bm25(q_text, pool_size=pool_size)
        mock_ids = index.search_mock_hash1536(q_text, pool_size=pool_size)
        eval1_ids = index.search_semantic_eval1(q_text, pool_size=pool_size)

        runs["keyword_pg_fts"][qid] = pg_fts_ids
        runs["keyword_bm25"][qid] = bm25_ids
        runs["semantic_mock_hash1536"][qid] = mock_ids
        runs["semantic_tfidf_eval1"][qid] = eval1_ids
        runs["hybrid_rrf_pg_fts_mock_k60"][qid] = rrf_fuse(pg_fts_ids, mock_ids, k=60, pool_size=pool_size)
        runs["hybrid_rrf_bm25_mock_k60"][qid] = rrf_fuse(bm25_ids, mock_ids, k=60, pool_size=pool_size)
        runs["hybrid_rrf_pg_fts_eval1_k60"][qid] = rrf_fuse(pg_fts_ids, eval1_ids, k=60, pool_size=pool_size)
        for rrf_k in validated_rrf_ks:
            runs[f"hybrid_rrf_bm25_eval1_k{rrf_k}"][qid] = rrf_fuse(
                bm25_ids, eval1_ids, k=rrf_k, pool_size=pool_size
            )

    evaluations: dict[str, dict[str, Any]] = {}
    summary_table: dict[str, dict[str, Any]] = {}
    for system_name in sorted(runs.keys()):
        ev = evaluate_ranking_run(
            queries_qrels,
            runs[system_name],
            ks=validated_ks,
            min_relevant_grade=2,
            query_metadata=query_meta,
        )
        evaluations[system_name] = {
            "byTaskType": ev.get("byTaskType", {}),
            "macro": ev["macro"],
            "missingQueryIds": ev["missingQueryIds"],
        }
        macro = ev["macro"]
        summary_table[system_name] = {
            "mrr": round(macro["mrr"], 6),
            "ndcgAt10": round(macro["ndcgAtK"]["10"], 6),
            "ndcgAt5": round(macro["ndcgAtK"]["5"], 6),
            "precisionAt10": round(macro["precisionAtK"]["10"], 6),
            "precisionAt5": round(macro["precisionAtK"]["5"], 6),
            "recallAt10": round(macro["recallAtK"]["10"], 6),
        }

    rrf_ablation = {
        str(rrf_k): summary_table[f"hybrid_rrf_bm25_eval1_k{rrf_k}"]
        for rrf_k in validated_rrf_ks
    }
    best_hybrid_name = max(
        (name for name in summary_table if name.startswith("hybrid_")),
        key=lambda n: (summary_table[n]["ndcgAt10"], summary_table[n]["precisionAt10"], n),
    )
    best_hybrid = summary_table[best_hybrid_name]
    live_mock_hybrid = summary_table["hybrid_rrf_pg_fts_mock_k60"]

    return {
        "corpusIndexed": {
            "eligibleProfiles": len(profile_docs),
            "publishedJobs": len(job_docs),
        },
        "evaluations": evaluations,
        "poolSize": pool_size,
        "prdHypothesisCheck": {
            "bestOfflineHybridAchieved": best_hybrid["precisionAt10"] >= PRD_HYBRID_P10_TARGET,
            "bestOfflineHybridPrecisionAt10": best_hybrid["precisionAt10"],
            "bestOfflineHybridSystem": best_hybrid_name,
            "liveMockHybridAchieved": live_mock_hybrid["precisionAt10"] >= PRD_HYBRID_P10_TARGET,
            "liveMockHybridPrecisionAt10": live_mock_hybrid["precisionAt10"],
            "liveMockHybridSystem": "hybrid_rrf_pg_fts_mock_k60",
            "targetHybridPrecisionAt10": PRD_HYBRID_P10_TARGET,
        },
        "rrfKAblation": rrf_ablation,
        "summaryTable": summary_table,
    }
