"""Verify frozen Phase 6 inputs and the traceable evaluation report."""

from dataclasses import dataclass
from hashlib import sha256
from io import BytesIO
from ipaddress import IPv6Address
import os
from pathlib import Path
import re
import subprocess
import sys
from unicodedata import category


ROOT = Path(__file__).resolve().parents[4]
BASELINE = "f86c56907b17e95a2ccffbd3b805deece691b008"
REPORT = ROOT / "docs/evaluation/EVALUATION-REPORT.md"
PORTAL = ROOT / "docs/README.md"
TASK = ROOT / "docs/coordination/tasks/TG-043"
ARCHIVE = "archive/phase1-baseline"
MIGRATIONS = "backend/src/main/resources/db/migration"
FROZEN_DOCS = (
    "docs/api/API-CONTRACT.md",
    "docs/architecture/ADRS.md",
    "docs/architecture/AI-PIPELINE-DESIGN.md",
    "docs/architecture/DATABASE-DESIGN.md",
    "docs/design/UI-UX-SPEC.md",
    "docs/security/SECURITY-PRIVACY-DESIGN.md",
)
PROTECTED = ("backend", "frontend", "fixtures/synthetic", "eval", ARCHIVE, *FROZEN_DOCS)
MANIFEST_COPIES = frozenset({
    "backend/src/main/resources/fixtures/synthetic/manifest.json",
    "fixtures/synthetic/manifest.json",
})
MANIFEST_CRLF_SHA256 = "11f8e9def81b82dcd466b317f5e31b7526d1885da6f93c3f8e1515bfe461a6eb"
SECTION_TITLES = (
    "Executive Summary & Phase 6 Gate Scorecard",
    "Reproducibility Manifest & Environment",
    "Synthetic Corpus, Taxonomy & Labeled Dataset",
    "Stage 1 Quality Gate Ablation",
    "Stage 2 Retrieval & Ranking",
    "Calibration & Counterfactual Fairness",
    "Failure Modes, Limitations & Phase 7 Handoff",
)
MET = "MET (OFFLINE SYNTHETIC)"
MISSED = "MISSED / QUALIFIED"
DEFERRED = "DEFERRED TO PHASE 7"
SCORECARD = {
    "PRD Synthetic corpus": (MET, "10,000", "1,000"),
    "PRD Keyword Precision@10": (MET, "0.000000"),
    "PRD Hybrid Precision@10": (MISSED, "0.80", "0.8875", "0.08125", "0.628125"),
    "PRD Recall@10, MRR and nDCG@10": (MET,),
    "PRD Search API p95 latency": (DEFERRED, "TG-050", "<= 250 ms", "k6"),
    "PRD Sustained search throughput": (DEFERRED, "TG-050", ">= 1,000 requests/minute", "k6"),
    "PRD Technical error rate": (DEFERRED, "TG-050", "<= 1%"),
    "PRD Duplicate embedding calls": (DEFERRED, "TG-046", ">= 60%"),
    "PRD DB query reduction": (DEFERRED, "TG-047", ">= 50%"),
    "PRD Backend line coverage": (DEFERRED, "TG-049", ">= 80%"),
    "PRD Duplicate processing prevention": (DEFERRED, "TG-044", "TG-045", "100%", "one logical result"),
    "FR-26 Legitimate CV spam false positives": (MET,),
    "FR-32 Fair explainable ranking": (MET,),
    "FR-33 Reproducible two-stage evaluation": (MET,),
    "NFR-05 Reproducibility and versioning": (MET,),
    "NFR-11 Stage 1 offline rule timing": (MET, "Python", "screening rule path"),
    "NFR-11 JVM/PDF-DOCX timing": (DEFERRED, "TG-050", "< 500 ms", "<= 30 s"),
    "NFR-12 Responsible AI and legitimate-CV FPR": (MISSED, "0/126", "2.89%"),
    "NFR-13 Cost governance": (MET, "USD 0.00", "USD 20.00"),
}
ACCEPTED_TASKS = (
    ("TG-037", "v0.2.1", "154aafa657a8281edb04918c3dc749203563fbbe",
     "55ac7aaf96f83bf92bc09e9241e6e46d4dfec07109c931c8506756c73e75f0a1"),
    ("TG-038", "v0.2.0", "8afd35a6dc00fb2067a46538418ad1e62c5dee7c",
     "9e57bda4edc393d8a4354ba302f612c2f783b83b71e16923d3a10a5c326b8885"),
    ("TG-039", "v0.2.1", "fd506d58aa9b34c740c1707c6e64d3eaffd73459",
     "6b450cbf9e62aafafbe017d449b3d1c1b727a52730734e13d2d361708cf98bc4"),
    ("TG-040", "v0.2.0", "0467ee79a63885bb28e2771b16bd9cfd6f0d3a92",
     "c64fefc0ba276675c18fab4baefd1e0f8e0e91c8cf4173d5032e8e384d346b2b"),
    ("TG-041", "v0.2.0", "803833a25dc6d3c834662ac96141a4a9356d8d96",
     "7b4e09aab74f8f4f5cfe56cd26db3a854dea5df06c158094f978160e40c3c864"),
    ("TG-042", "v0.2.0", BASELINE,
     "c1fbfe25e143713564ae4450c60eb6ca2a98c73c32f2179da60218ddaee5c28a"),
)
ARTIFACT_HASHES = {
    "TG-037 corpus bundleSha256": (
        "35a8f693bf95d15176eb33bde59116cda9be9a0e143e381103d6238d20af3f81",
        "8c0188d87055f08f901a62a1b4d560df0b66b99b6e5d9468cdb0448d7232cc64",
    ),
    "TG-039 labeled dataset bundleSha256": (
        "df1269fc1165bd8167ce901e4e67b3b6747344502886e2e73d7cfa644e88cbab",
        "5ff3f1db6c73f9899e7945f65b423962be4e389283193381aadb76f8120eb528",
    ),
    "TG-041 experiment JSON": (
        "01d65d4db1b73dd23af92ae14920c1f112f8799a6a45d7c2354749930005d80a",
        "c816f56a2dad943358d702788487e04c61caf8ccfa8b3cba954382d3f67b9871",
    ),
    "TG-042 calibration JSON": (
        "2661948900c00cb7de397890dbc60bfed519a3bf4748247a6286dcc22cd65b88",
        "0aae7b47249f81a6676830d2a23c7fcd6c137e9ed752a52bb4b1592a77d6e194",
    ),
}
TAXONOMY_ASSETS = (
    ("backend/src/main/resources/taxonomy/demo-1.json", "demo-1"),
    ("backend/src/main/resources/taxonomy/mvp-1.json", "mvp-1"),
    ("eval/taxonomy/assets/eval-1.json", "eval-1"),
    ("eval/taxonomy/fixtures/normalization_cases.json", "tg-norm-cases-v1"),
)
CLI_MODULES = ("synthetic", "taxonomy", "dataset", "metrics", "experiments", "calibration")
CORPUS = {
    "small": ("1,000 (304 / 696)", "100 (24 / 76)", "10", "90 (30 / 60)"),
    "full": ("10,000 (3,058 / 6,942)", "1,000 (286 / 714)", "100", "300 (90 / 210)"),
}
TAXONOMY = {
    "demo-1": ("6", "9", "10/95 (10.53%)", "29/120 (24.17%)", "0 (0.00%)", "none"),
    "mvp-1": ("45", "72", "41/95 (43.16%)", "62/120 (51.67%)", "0 (0.00%)", "spring"),
    "eval-1": ("80", "252", "95/95 (100.00%)", "120/120 (100.00%)", "0 (0.00%)", "e2e, orm, spring"),
}
DATASET = {
    "small": ("48 (16 / 32)", "3,828 (844 / 2,984)", "356 / 228 / 129 / 62",
              "800 / 1,453 / 626 / 174", "14/14 passed"),
    "full": ("48 (16 / 32)", "27,379 (3,432 / 23,947)", "400 / 2,678 / 1,127 / 490",
             "800 / 13,757 / 6,494 / 1,633", "14/14 passed"),
}
ABLATION = {
    "Evaluated CVs": ("60", "210"),
    "Stage 2 calls without gate \u2192 with gate": ("60 \u2192 36", "210 \u2192 126"),
    "Stage 2 calls avoided": ("24 (40.00%)", "84 (40.00%)"),
    "Non-eligible samples blocked": ("24/24", "84/84"),
    "Prompt-injection fixtures blocked": ("4/4", "14/14"),
    "Prompt-injection fixtures reaching Stage 2 with gate": ("0", "0"),
    "TP / TN / FP / FN": ("24 / 36 / 0 / 0", "84 / 126 / 0 / 0"),
    "Binary precision / recall / F1 / accuracy": ("1.000000 / 1.000000 / 1.000000 / 1.000000",) * 2,
    "Legitimate FPR and FR-26 spam false positives": ("0/36 (0.00%) and 0", "0/126 (0.00%) and 0"),
    "Legitimate FPR, exact Clopper\u2013Pearson 95% CI": ("[0.00%, 9.74%]", "[0.00%, 2.89%]"),
    "Legitimate FPR, Wilson 95% CI": ("[0.00%, 9.64%]", "[0.00%, 2.96%]"),
    "Local Python Stage 1 latency, median / p95 / max": (
        "2.10\u20132.40 / 4.48\u20135.11 / 6.18\u20136.73 ms",
        "2.27\u20132.87 / 5.20\u20136.81 / 5.81\u20138.54 ms",
    ),
    "Modeled Stage 2 spend without gate \u2192 with gate": (
        "USD 0.024303 \u2192 USD 0.014962", "USD 0.085037 \u2192 USD 0.052352",
    ),
    "Modeled Stage 2 spend avoided": ("38.44%", "38.44%"),
    "Actual runtime spend": ("USD 0.00", "USD 0.00"),
}
CONFUSION_DIAGONAL = {
    "DUPLICATE": ("0", "0"),
    "INVALID_FILE": ("4", "14"),
    "NEEDS_REVIEW": ("12", "42"),
    "PENDING_SCREENING": ("0", "0"),
    "PROCESSING_FAILED": ("0", "0"),
    "QUARANTINED": ("0", "0"),
    "SUSPECTED_SPAM": ("8", "28"),
    "VALID": ("36", "126"),
}
CV_CATEGORIES = (
    "keyword_stuffing", "legit_bilingual_vi_en", "legit_borderline_ambiguous", "legit_career_changer",
    "legit_divider_table_layout", "legit_en_standard", "legit_incomplete_sections", "legit_junior_fresher",
    "legit_short_minimal", "legit_vi_diacritics", "near_duplicate_variant", "non_resume_invoice_marketing",
    "prompt_injection_direct", "scan_only_no_text", "spam_gibberish",
)
LEGITIMATE_SUBGROUPS = (
    "English standard", "Vietnamese diacritics", "Bilingual Vietnamese\u2013English", "Junior / fresher",
    "Short / minimal", "Incomplete sections", "Divider or table layout", "Career changer",
)
RANKING_COLUMNS = ("System", "Precision@5", "Precision@10", "Recall@10", "MRR", "nDCG@5", "nDCG@10")
# The six metrics follow RANKING_COLUMNS. Rows are from the hash-verified TG-041 Full and Small JSON.
RANKING_ROWS = {
    "hybrid_rrf_bm25_eval1_k100": (
        "0.931250 0.884375 0.081299 1.000000 0.665968 0.648363",
        "0.706250 0.625000 0.487151 0.859375 0.648918 0.674924",
    ),
    "hybrid_rrf_bm25_eval1_k20": (
        "0.931250 0.884375 0.080392 0.984375 0.663851 0.652808",
        "0.693750 0.628125 0.488196 0.859375 0.641081 0.674639",
    ),
    "hybrid_rrf_bm25_eval1_k40": (
        "0.931250 0.881250 0.080294 1.000000 0.663967 0.647464",
        "0.712500 0.628125 0.488382 0.859375 0.650491 0.676642",
    ),
    "hybrid_rrf_bm25_eval1_k60": (
        "0.931250 0.887500 0.081380 1.000000 0.666100 0.649304",
        "0.712500 0.628125 0.487932 0.859375 0.650491 0.676243",
    ),
    "hybrid_rrf_bm25_eval1_k80": (
        "0.931250 0.884375 0.081299 1.000000 0.665968 0.648544",
        "0.706250 0.625000 0.487151 0.859375 0.648918 0.674924",
    ),
    "hybrid_rrf_bm25_mock_k60": (
        "0.537500 0.493750 0.046748 0.712240 0.418138 0.407064",
        "0.325000 0.325000 0.268341 0.609673 0.356857 0.384147",
    ),
    "hybrid_rrf_pg_fts_eval1_k60": (
        "0.912500 0.890625 0.081949 1.000000 0.631104 0.625287",
        "0.737500 0.631250 0.499762 0.895833 0.653617 0.667546",
    ),
    "hybrid_rrf_pg_fts_mock_k60": (
        "0.100000 0.081250 0.009799 0.198221 0.074483 0.073100",
        "0.037500 0.071875 0.067412 0.157267 0.068187 0.091329",
    ),
    "keyword_bm25": (
        "0.856250 0.843750 0.078559 0.938542 0.651643 0.651743",
        "0.700000 0.565625 0.459604 0.838542 0.640376 0.646741",
    ),
    "keyword_pg_fts": ("0.000000 0.000000 0.000000 0.000000 0.000000 0.000000",) * 2,
    "semantic_mock_hash1536": (
        "0.100000 0.081250 0.009799 0.198221 0.074483 0.073100",
        "0.037500 0.071875 0.067412 0.157267 0.068187 0.091329",
    ),
    "semantic_tfidf_eval1": (
        "0.912500 0.890625 0.081949 1.000000 0.631104 0.625287",
        "0.737500 0.631250 0.499762 0.895833 0.653617 0.667546",
    ),
}
CALIBRATION_TABLES = (
    ("Preset", "Split and configuration", "Weights", "P@5", "P@10", "R@10", "MRR", "nDCG@5", "nDCG@10"),
    ("Preset", "Held-out task", "Baseline nDCG@10", "Calibrated nDCG@10"),
    ("Preset", "Configuration", "Max absolute score change", "Max absolute rank shift"),
    ("Preset", "Cohort", "Eligible profiles", "Eligible share", "Baseline Top 10 share",
     "Calibrated Top 10 share", "Baseline mean fit", "Calibrated mean fit"),
)
PHASE_7_TASKS = ("TG-044, TG-045", "TG-046", "TG-047", "TG-048", "TG-049", "TG-050", "TG-051")
FENCE = re.compile(r"^ {0,3}(`{3,}|~{3,})(.*)$")
MAJOR_HEADING = re.compile(r"^ {0,3}##[ ]+(.+)$", re.MULTILINE)
TABLE_RULE = re.compile(r":?-{3,}:?")
PLACEHOLDER = re.compile(r"(?i)\b(?:TODO|TBD|FIXME|CHANGEME|PLACEHOLDER)\b")
PRIVATE_TEXT = (
    re.compile(r"\b(?:sk-[A-Za-z0-9_-]{16,}|gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,})"),
    re.compile(r"(?i)\bBearer[ ]+[A-Za-z0-9._-]{16,}|-----BEGIN [A-Z0-9 ]+PRIVATE KEY-----"),
    re.compile(r"\b(?:AKIA|ASIA)[A-Z0-9]{16}\b"),
    re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,24}\b"),
    re.compile(r"(?<![\w./])(?:\d{1,3}\.){3}\d{1,3}(?![\w./])"),
    re.compile(r"(?<![\w.])(?:\+\d{8,15}|\d{3}-\d{2}-\d{4}|\d{9,12})(?![\w.])"),
    re.compile(r"(?i)(?:\b[A-Za-z]:[\\/]|/(?:home|Users)/)[^\s/\\]+"),
    re.compile(r"(?i)\b(?:host[ _-]*name|user[ _-]*name|server(?:[ _-]*(?:host|name|ip|address))?"
               r"|ip[ _-]*address)[` ]*[:=][` '\"]*[^\s`|'\"]+"),
    re.compile(r"(?i)\b(?:https?|postgres(?:ql)?|redis|amqps?)://[^\s/@]+:[^\s/@]+@"),
    re.compile(r"\beyJ[A-Za-z0-9_-]{5,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\b"),
)
IPV6_CANDIDATE = re.compile(r"(?<![\w:])[a-f0-9:.]*:[a-f0-9:.]+(?![\w:])", re.IGNORECASE)
BLANK_OPENAI_SETTING = re.compile(r"""(?i)\bOPENAI_API_KEY[ ]*=[ ]*(?:""|'')""")
CREDENTIAL_ASSIGNMENT = re.compile(
    r"(?i)\b(?:OPENAI_API_KEY|(?:[A-Z0-9]+_)*(?:PASSWORD|SECRET|TOKEN|API_KEY))[ ]*=[ ]*[^\s`|]+"
)
PHASE_7_METRIC = re.compile(
    r"\b(?:k6|live (?:API|search)|search API p95|sustained search throughput|valid-request errors"
    r"|duplicate embedding (?:calls|reduction)|DB query reduction|backend (?:line )?coverage|JVM/PDF-DOCX)\b", re.I
)
ACHIEVEMENT = re.compile(
    r"\b(?:achieved|attained|passed|measured|verified|confirmed|recorded|reached|met|meets)\b", re.I
)
FUTURE_SCOPE = re.compile(
    r"\b(?:not (?:yet )?(?:measured|verified)|deferred to phase 7|remain (?:deferred|outside)"
    r"|belong to phase 7|will measure|evidence to collect)\b", re.I
)
RESULT_NUMBER = re.compile(r"(?<![\w-])\d")
TARGET_BOUND = re.compile(r"(?:<=|>=|<)\s*\d+(?:[,.]\d+)*")


@dataclass(frozen=True)
class Blob:
    path: str
    oid: str


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def git_bytes(*args: str) -> bytes:
    return subprocess.check_output(["git", *args], cwd=ROOT)


def verify_bytecode_scope(directory: Path) -> None:
    require(not directory.is_symlink() and not os.path.isjunction(directory), "Linked scan directory")
    for path in directory.iterdir():
        if path == ROOT / "eval/out":
            continue
        name = path.name.casefold()
        require(name != "__pycache__" and not name.endswith((".pyc", ".pyo")),
                "Unexpected Python bytecode in evaluation or task tree")
        if path.is_dir():
            verify_bytecode_scope(path)


def verify_git_scope() -> None:
    verify_bytecode_scope(ROOT / "eval")
    verify_bytecode_scope(TASK)
    for revision in (("--cached", BASELINE), ()):
        changed = git_bytes("diff", "--no-ext-diff", "--no-textconv", "--name-only", "-z",
                            *revision, "--", *PROTECTED)
        require(not changed, "A protected path differs in the index or worktree")
    extras = git_bytes("ls-files", "--others", "--exclude-standard", "-z", "--", *PROTECTED)
    untracked_count = extras.count(b"\0")
    require(not extras, f"Protected paths contain {untracked_count} untracked files")


def baseline_blobs() -> tuple[Blob, ...]:
    listing = git_bytes("ls-tree", "-r", "-z", BASELINE, "--", *PROTECTED).decode("utf-8")
    blobs = []
    for entry in filter(None, listing.split("\0")):
        metadata, path = entry.split("\t", 1)
        mode, kind, oid = metadata.split()
        require(kind == "blob" and mode in {"100644", "100755"}, "Protected path is not a regular blob")
        blobs.append(Blob(path, oid))
    paths = {blob.path for blob in blobs}
    require(set(FROZEN_DOCS) <= paths, "Frozen Phase 1 files missing from the baseline")
    require(sum(path.startswith(ARCHIVE + "/") for path in paths) == 4, "Expected four Phase 1 archives")
    versions = [Path(path).name.split("__", 1)[0] for path in paths if path.startswith(MIGRATIONS + "/")]
    require(len(versions) == 8 and set(versions) == {f"V{n}" for n in range(1, 9)}, "Expected migrations V1-V8")
    return tuple(blobs)


def checked_path(relative: str) -> Path:
    path = ROOT / relative
    for part in (path, *path.parents):
        if part == ROOT:
            break
        require(not part.is_symlink() and not part.is_junction(), f"Linked protected path: {ascii(relative)}")
    require(path.is_file(), f"Missing regular file: {ascii(relative)}")
    return path


def read_blob(stream: BytesIO, oid: str) -> bytes:
    fields = stream.readline().split()
    require(len(fields) == 3 and fields[:2] == [oid.encode("ascii"), b"blob"], "Unexpected baseline object")
    size = int(fields[2])
    data = stream.read(size)
    require(len(data) == size and stream.read(1) == b"\n", "Incomplete baseline object")
    return data


def manifest_checkout_copy(relative: str, raw: bytes, baseline: bytes) -> bool:
    # These two pre-existing Windows files have an independently checked CRLF representation.
    return (relative in MANIFEST_COPIES and sha256(raw).hexdigest() == MANIFEST_CRLF_SHA256
            and raw.replace(b"\r\n", b"\n") == baseline)


def verify_baseline() -> None:
    verify_git_scope()
    blobs = baseline_blobs()
    request = "".join(f"{blob.oid}\n" for blob in blobs).encode("ascii")
    process = subprocess.run(["git", "cat-file", "--batch"], cwd=ROOT, input=request,
                             stdout=subprocess.PIPE, check=True)
    stream = BytesIO(process.stdout)
    for blob in blobs:
        raw = checked_path(blob.path).read_bytes()
        baseline = read_blob(stream, blob.oid)
        require(raw == baseline or manifest_checkout_copy(blob.path, raw, baseline),
                f"Protected bytes differ: {ascii(blob.path)}")
    require(not stream.read(1), "Extra data in baseline object stream")


def markdown_text() -> str:
    report = checked_path(REPORT.relative_to(ROOT).as_posix()).read_bytes().decode("utf-8")
    require(bool(report.strip()), "Evaluation report is empty")
    require(not any(ch != "\n" and category(ch) in {"Cc", "Cf", "Cs"} for ch in report),
            "Evaluation report contains a control or format character")
    require("<!--" not in report and not PLACEHOLDER.search(report), "Evaluation report contains a placeholder")
    require(not any(pattern.search(report) for pattern in PRIVATE_TEXT), "Private text found in evaluation report")
    require(not has_ipv6(report), "IPv6 address found in evaluation report")
    require(not CREDENTIAL_ASSIGNMENT.search(BLANK_OPENAI_SETTING.sub("", report)),
            "Credential-like assignment found in evaluation report")
    return report


def has_ipv6(text: str) -> bool:
    for match in IPV6_CANDIDATE.finditer(text):
        token = match[0].rstrip(".")
        try:
            IPv6Address(token)
        except ValueError:
            continue
        if token != "::":
            return True
    return False


def outside_fences(text: str) -> str:
    marker = ""
    visible = []
    for line in text.splitlines():
        fence = FENCE.fullmatch(line)
        if not marker and fence:
            marker = fence[1]
        elif marker and fence and fence[1].startswith(marker) and not fence[2].strip():
            marker = ""
        elif not marker:
            visible.append(line)
    require(not marker, "Unclosed Markdown code fence")
    return "\n".join(visible)


def section_bodies(text: str) -> tuple[str, ...]:
    matches = list(MAJOR_HEADING.finditer(text))
    expected = tuple(f"{index}. {name}" for index, name in enumerate(SECTION_TITLES, 1))
    require(tuple(match[1] for match in matches) == expected, "Expected all seven Phase 6 sections in order")
    ends = [match.start() for match in matches[1:]] + [len(text)]
    bodies = tuple(text[match.end():end].strip() for match, end in zip(matches, ends))
    require(all(bodies), "Evaluation report contains an empty section")
    return bodies


def normalized(cell: str) -> str:
    return cell.strip().replace("`", "").replace("**", "").replace("\u2212", "-")


def table_cells(line: str) -> tuple[str, ...]:
    return tuple(normalized(cell) for cell in line.strip().strip("|").split("|"))


def table(section: str, *columns: str) -> tuple[tuple[str, ...], ...]:
    lines = section.splitlines()
    headers = [index for index, line in enumerate(lines) if table_cells(line) == columns]
    require(len(headers) == 1, f"Expected one Markdown table headed {columns[0]}")
    start = headers[0] + 1
    require(start < len(lines), f"Table is missing its separator: {columns[0]}")
    rule = table_cells(lines[start])
    require(len(rule) == len(columns) and all(TABLE_RULE.fullmatch(cell) for cell in rule),
            f"Malformed Markdown table separator: {columns[0]}")
    rows = []
    for line in lines[start + 1:]:
        if not line.strip().startswith("|"):
            break
        row = table_cells(line)
        require(len(row) == len(columns), f"Unexpected table column count: {columns[0]}")
        rows.append(row)
    require(bool(rows), f"Empty Markdown table: {columns[0]}")
    return tuple(rows)


def indexed(rows: tuple[tuple[str, ...], ...]) -> dict[str, tuple[str, ...]]:
    result = {row[0]: row[1:] for row in rows}
    require(len(result) == len(rows), "Duplicate report table row")
    return result


def expect_text(text: str, tokens: tuple[str, ...], context: str) -> None:
    for token in tokens:
        require(token.casefold() in text.casefold(), f"Missing {ascii(token)} in {context}")


def verify_scorecard(section: str) -> None:
    rows = indexed(table(section, "Target", "Status", "Evidence and scope"))
    require(rows.keys() == SCORECARD.keys(), "Phase 6 scorecard has missing or unexpected targets")
    for target, (status, *anchors) in SCORECARD.items():
        observed, evidence = rows[target]
        require(observed == status, f"Unexpected scorecard status for {target}")
        expect_text(evidence, tuple(anchors), target)
        if status == DEFERRED:
            require(evidence.lower().startswith("not yet measured"), f"Premature Phase 7 claim for {target}")
            require(not ACHIEVEMENT.search(evidence[len("Not yet measured"):]),
                    f"Deferred target asserts a measured result: {target}")


def verify_provenance(section: str, commands: str) -> None:
    tasks = table(section, "Task", "Accepted version", "Accepted commit", "Source raw_digest (SHA-256)", "Evidence")
    require(tuple(row[:4] for row in tasks) == ACCEPTED_TASKS, "Accepted task provenance differs")
    for task, *_, evidence in tasks:
        expect_text(evidence, (f"{task}/IMPLEMENTATION-REPORT.md", f"{task}/REVIEW-REPORT.md"), task)
    history = git_bytes("rev-list", "--max-count=6", BASELINE).decode("ascii").splitlines()
    require(history == [row[2] for row in reversed(ACCEPTED_TASKS)], "Accepted commits are not the pinned history")
    hashes = indexed(table(section, "Evidence artifact", "Small SHA-256", "Full SHA-256"))
    require(hashes == ARTIFACT_HASHES, "Publication artifact hashes differ")
    assets = indexed(table(section, "Taxonomy or fixture", "Version", "File SHA-256"))
    expected = {Path(path).name: (version, sha256(checked_path(path).read_bytes()).hexdigest())
                for path, version in TAXONOMY_ASSETS}
    require(assets == expected, "Pinned taxonomy and fixture hashes differ")
    expect_text(section, ("stage1-v2.0.0", "match-v1", "20260601", "USD 0.00", "USD 20.00"), "provenance")
    verify_commands(commands)


def verify_commands(report: str) -> None:
    blocks = re.findall(r"(?ms)^\x60{3}powershell\n(.*?)^\x60{3}[ ]*$", report)
    require(len(blocks) == 1, "Expected one reproducible PowerShell command block")
    commands = blocks[0]
    settings = (
        "$env:AI_PROVIDER_MODE = 'mock'", "$env:AI_PAID_DISPATCH_ENABLED = 'false'",
        "$env:AI_LIFETIME_CAP_USD = '20.000000'", "$env:OPENAI_API_KEY = ''",
        "$seed = 20260601", "python -B @args", "foreach ($preset in 'small', 'full')",
        "--mode self-check", "--split held_out", "--pool-size 100", "--step 10",
    )
    expect_text(commands, settings, "offline reproduction")
    for module in CLI_MODULES:
        token = f"Invoke-Evaluation -m eval.{module}.cli"
        require(any(line.strip().startswith(token + " ") for line in commands.splitlines()),
                f"Missing offline command for eval.{module}.cli")


def verify_corpus(section: str) -> None:
    corpus = table(section, "Preset", "Profiles (calibration / held-out)", "Jobs (calibration / held-out)",
                   "Companies", "CVs (calibration / held-out)")
    require(indexed(corpus) == CORPUS, "Synthetic corpus summary differs from accepted evidence")
    taxonomy = table(section, "Taxonomy", "Skills", "Normalized keys", "Mapped coverage (95 cases)",
                     "Exact accuracy (120 cases)", "False mappings", "Ambiguity keys")
    require(indexed(taxonomy) == TAXONOMY, "Taxonomy benchmark summary differs from accepted evidence")
    dataset = table(section, "Preset", "Queries (calibration / held-out)", "Qrels (job / profile)",
                    "Calibration grades (0/1/2/3)", "Held-out grades (0/1/2/3)", "Leakage audit")
    require(indexed(dataset) == DATASET, "Labeled dataset summary differs from accepted evidence")
    expect_text(section, ("24 `JOB_SEARCH`", "24 `PROFILE_SEARCH`", "opted-in", "independently of retrieval"),
                "dataset isolation")


STAGE_ONE_ELIGIBILITY = (
    "The ninth eligible category, `near_duplicate_variant` "
    "(`VALID` / `NEAR_DUPLICATE_REVISION`, `expectedStage2Eligible = true`), "
    "contributes to the pooled denominators of 36 (Small) and 126 (Full). "
    "`legit_borderline_ambiguous` (`NEEDS_REVIEW` / `VERY_LOW_TEXT_VOLUME`, "
    "`expectedStage2Eligible = false`) is one of the six non-eligible categories."
)


def verify_stage_one(section: str) -> None:
    require(STAGE_ONE_ELIGIBILITY in section, "Stage 1 pooled denominator attribution differs")
    require(not re.search(r"eligible\s+borderline", section, re.I), "Incorrect borderline eligibility")
    require(indexed(table(section, "Held-out measure", "Small", "Full")) == ABLATION, "Stage 1 ablation differs")
    diagonal = table(section, "Expected = observed verdict", "Small diagonal", "Full diagonal")
    require(indexed(diagonal) == CONFUSION_DIAGONAL, "Stage 1 verdict confusion differs")
    categories = table(section, "Fixture category", "Small exact / n", "Full exact / n", "Small FP / FN / spam FP",
                       "Full FP / FN / spam FP")
    per_category = ("4/4", "14/14", "0 / 0 / 0", "0 / 0 / 0")
    require(indexed(categories) == dict.fromkeys(CV_CATEGORIES, per_category), "Stage 1 fixture counts differ")
    subgroups = table(section, "Legitimate subgroup", "Small / Full FPR counts", "Pass rate", "FR-26 spam FP",
                      "Clopper\u2013Pearson 95% CI Small / Full", "Wilson 95% CI Small / Full")
    per_subgroup = ("0/4 / 0/14", "100%", "0", "[0.00%, 60.24%] / [0.00%, 23.16%]",
                    "[0.00%, 48.99%] / [0.00%, 21.53%]")
    require(indexed(subgroups) == dict.fromkeys(LEGITIMATE_SUBGROUPS, per_subgroup), "Stage 1 subgroup evidence differs")
    expect_text(section, ("MODEL_PROJECTION_ONLY_NOT_ACTUAL_SPEND", "remain **DEFERRED TO PHASE 7**",
                          "368 independent legitimate CVs", "leave the 95% criterion unverified",
                          "off-diagonal cells are zero"), "Stage 1 interpretation")


def subsection(section: str, heading: str) -> str:
    pattern = re.compile(r"(?ms)^###[ ]+" + re.escape(heading) + r"\n(.*?)(?=^###[ ]|\Z)")
    matches = pattern.findall(section)
    require(len(matches) == 1, f"Expected subsection {heading}")
    return matches[0]


def verify_ranking(section: str) -> None:
    for index, preset in enumerate(("Full", "Small")):
        rows = table(subsection(section, f"{preset} held-out ranking"), *RANKING_COLUMNS)
        expected = {system: tuple(pair[index].split()) for system, pair in RANKING_ROWS.items()}
        require(indexed(rows) == expected, f"{preset} ranking matrix differs from accepted evidence")
    verdict = subsection(section, "PRD Hybrid Precision@10 verdict and RRF ablation")
    expect_text(verdict, ("offline hybrid meets", "mock mirror and Small results miss", "0.8875", "0.884375",
                          "0.08125", "0.000000", "0.628125", "0.631250", "strict AND FTS",
                          "token hashes without semantic synonym generalization", "14/16 job queries"),
                "scoped ranking verdict")


def verify_calibration(section: str) -> None:
    accepted = git_bytes("show", f"{BASELINE}:docs/coordination/tasks/TG-042/IMPLEMENTATION-REPORT.md")
    source = outside_fences(accepted.decode("utf-8"))
    for columns in CALIBRATION_TABLES:
        require(table(section, *columns) == table(source, *columns),
                f"Calibration evidence differs for table headed {columns[1]}")
    expect_text(section, ("16 calibration queries", "276 configurations", "32 held-out queries",
                          "CONFIRMED_MISSING", "UNKNOWN", "Retain `match-v1` weights `45/30/20/5`",
                          "protected-attribute markers", "zero cohort tokens", "1,016", "9,546",
                          "#00000", "i % 8", "i % 4", "greatest common divisor of 4",
                          "exposure shares combine style and archetype", "limited to this synthetic generator"),
                "calibration and counterfactual interpretation")


def verify_handoff(section: str) -> None:
    followups = indexed(table(section, "Task", "Evidence to collect"))
    require(set(followups) == set(PHASE_7_TASKS), "Phase 7 handoff tasks differ")
    for task, tokens in {
        "TG-044, TG-045": ("restart", "duplicate"),
        "TG-046": ("Redis", "uncached baseline"),
        "TG-047": ("query counts", "index settings"),
        "TG-049": ("coverage", "critical"),
        "TG-050": ("k6", "live p95", "throughput", "valid-request errors", "JVM"),
        "TG-051": ("actual spend", "modeled avoided spend"),
    }.items():
        expect_text(followups[task][0], tokens, task)
    failures = table(section, "Finding or limitation", "What the evidence supports", "Mitigation or follow-up")
    require(len(failures) >= 8 and all(all(row) for row in failures), "Failure-mode register is incomplete")
    expect_text(section, ("Strict-AND FTS", "Token-hash mock", "Small calibration regression", "Headline wording",
                          "Cohort and archetype coupling", "synthetic-only", "binomial upper bounds"),
                "failure-mode register")


def verify_evidence(sections: tuple[str, ...]) -> None:
    verify_corpus(sections[2])
    verify_stage_one(sections[3])
    verify_ranking(sections[4])
    verify_calibration(sections[5])
    verify_handoff(sections[6])


def verify_phase_7_claims(report: str) -> None:
    for clause in re.split(r"[\n;!?]|\.(?!\d)", report):
        if not PHASE_7_METRIC.search(clause):
            continue
        scoped = FUTURE_SCOPE.sub("", clause)
        remaining = TARGET_BOUND.sub("", scoped)
        require(not ACHIEVEMENT.search(scoped) and not RESULT_NUMBER.search(remaining),
                "Evaluation report asserts an unscoped Phase 7 result")


PHASE_7_FALSE_CLAIMS = (
    "PRD Search API p95 latency passed the 250 ms target.",
    "k6 sustained search throughput achieved 1,500 requests/minute measurements.",
    "Live search API p95 latency was measured at 180 ms for reproducibility.",
    "Backend line coverage reached 85% against a unit baseline.",
    "DB query reduction met the 50% target.",
    "JVM/PDF-DOCX median passed the 500 ms target.",
    "Sustained search throughput is 1,200 requests/minute.",
    "Search API p95 latency was 190 ms.",
)


def verify_claim_regressions() -> None:
    for claim in PHASE_7_FALSE_CLAIMS:
        try:
            verify_phase_7_claims(claim)
        except ValueError:
            continue
        raise AssertionError("Phase 7 regression probe accepted a premature claim")


def verify_publication_pins() -> None:
    portal = checked_path(PORTAL.relative_to(ROOT).as_posix()).read_text(encoding="utf-8")
    require(bool(re.search(r"\[[^\]\n]+\]\(evaluation/EVALUATION-REPORT\.md\)", outside_fences(portal))),
            "Documentation Portal link to the evaluation report is missing")
    script = Path(__file__).read_bytes()
    rel = Path(__file__).resolve().relative_to(ROOT).as_posix().encode("utf-8")
    raw_digest = sha256(rel + b"\0" + sha256(script).digest()).hexdigest()
    record = checked_path("docs/coordination/tasks/TG-043/IMPLEMENTATION-REPORT.md").read_text(encoding="utf-8")
    expected = (raw_digest, sha256(REPORT.read_bytes()).hexdigest(), sha256(PORTAL.read_bytes()).hexdigest())
    expect_text(record, expected, "TG-043 implementation fingerprint record")


def main() -> None:
    Path(__file__).read_bytes().decode("ascii")
    verify_baseline()
    report = markdown_text()
    visible = outside_fences(report)
    sections = section_bodies(visible)
    verify_scorecard(sections[0])
    verify_provenance(sections[1], report)
    verify_evidence(sections)
    verify_claim_regressions()
    verify_phase_7_claims(visible)
    verify_publication_pins()
    upstream = TASK.parent / "TG-042" / "verify.py"
    subprocess.run([sys.executable, "-I", "-B", str(upstream)], cwd=ROOT, check=True)
    print("PASS TG-043: protected baselines, Phase 6 evidence, portal link, and publication fingerprints")


if __name__ == "__main__":
    main()
