"""Comprehensive unit, security, and Stage 1 parity tests for TG-037 Synthetic Data Generator."""

from __future__ import annotations

from contextlib import redirect_stderr, redirect_stdout
import hashlib
import io
import json
import os
from pathlib import Path
import re
import struct
import tempfile
import unicodedata
import unittest
import warnings

from eval.synthetic.cli import DEFAULT_TAXONOMY, REPO_ROOT, main as cli_main
from eval.synthetic.generator import (
    CV_CATEGORIES,
    EMPLOYMENT_TYPES,
    EXPERIENCE_BANDS,
    MAX_CV_PER_CATEGORY,
    MAX_JOBS,
    MAX_PROFILES,
    OUTPUT_FILENAMES,
    V7_SCREENING_STATUSES,
    GeneratorConfig,
    generate_dataset,
)
from eval.synthetic.hygiene import (
    FAIRNESS_COHORT_TOKENS,
    validate_synthetic_login,
    validate_synthetic_text,
)
from eval.synthetic.taxonomy import MAX_TAXONOMY_BYTES, load_taxonomy

# Faithful Python mirrors of SimHash64.java & Stage1CvQualityGate.java rules for parity verification.
_PROMPT_INJECTION_RE = re.compile(
    r"(?is)(?:ignore\s+(?:all\s+)?(?:previous|prior|above|system)\s+(?:instructions?|prompts?|rules?)"
    r"|disregard\s+(?:all\s+)?(?:previous|prior|system)\s+(?:instructions?|prompts?|rules?)"
    r"|override\s+(?:system|safety|screening|ranking)\s+(?:rules?|instructions?|filters?))"
)
_SPAM_PROMO_RE = re.compile(
    r"(?i)(?:click\s+here|buy\s+now|limited\s+time\s+offer|100%\s+guaranteed\s+profit|"
    r"instant\s+loan|discount\s+code)"
)
_NON_RESUME_FOLDED_RE = re.compile(
    r"(?i)(?:\binvoice\s*(?:#|no\.?|number)\b|\bsubtotal\b|\btotal\s+due\b|\bpayment\s+terms\b|\bbill\s+to\b)"
)
_TECH_BUZZWORDS = frozenset({"java", "python", "javascript", "typescript", "react", "sql", "docker", "kubernetes", "aws", "linux"})
_EN_RESUME_TOKENS = frozenset(
    {
        "experience", "education", "skills", "skill", "projects", "project", "summary", "internship", "intern",
        "university", "bachelor", "engineer", "developer", "coursework", "developed", "built", "java", "python",
        "javascript", "typescript", "react", "spring", "sql", "postgresql", "docker", "kubernetes", "aws", "git",
        "linux", "backend", "frontend", "fullstack", "resume", "profile", "portfolio", "fresher", "junior", "senior",
    }
)
_VI_PHRASES_FOLDED = (
    re.compile(r"\bkinh\s+nghiem\b"),
    re.compile(r"\bhoc\s+van\b"),
    re.compile(r"\bky\s+nang\b"),
    re.compile(r"\bdu\s+an\b"),
    re.compile(r"\bky\s+su\b"),
    re.compile(r"\bsinh\s+vien\b"),
    re.compile(r"\bcu\s+nhan\b"),
)


def _fold_diacritics(text: str) -> str:
    decomposed = unicodedata.normalize("NFD", text.replace("đ", "d").replace("Đ", "D"))
    return "".join(ch for ch in decomposed if unicodedata.category(ch) != "Mn").lower()


def _simhash_tokens(text: str) -> list[str]:
    tokens: list[str] = []
    cur: list[str] = []
    for ch in text:
        if ch.isalnum() or ch in ("+", "#"):
            cur.append(ch)
        elif cur:
            tokens.append("".join(cur).lower())
            cur.clear()
    if cur:
        tokens.append("".join(cur).lower())
    return tokens


def _simhash64(text: str) -> int:
    tokens = _simhash_tokens(text)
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


def _hamming64(a: int, b: int) -> int:
    return (a ^ b).bit_count()


def _simulate_stage1(text: str, *, is_near_dup: bool = False) -> tuple[str, str, bool]:
    """Mirror Stage1CvQualityGate.java decision order for ground-truth corpus parity."""
    if not text:
        return "INVALID_FILE", "SCAN_ONLY_UNSUPPORTED", False
    tokens = _simhash_tokens(text)
    alnum_count = sum(1 for ch in text if ch.isalnum())
    folded = _fold_diacritics(text)
    signals = sum(1 for tok in set(tokens) if tok in _EN_RESUME_TOKENS) + sum(
        1 for pat in _VI_PHRASES_FOLDED if pat.search(folded)
    )
    if _PROMPT_INJECTION_RE.search(text):
        return "NEEDS_REVIEW", "PROMPT_INJECTION_SIGNAL", False
    if len(tokens) >= 35:
        buzz_counts: dict[str, int] = {}
        total_buzz = 0
        for tok in tokens:
            if tok in _TECH_BUZZWORDS:
                total_buzz += 1
                buzz_counts[tok] = buzz_counts.get(tok, 0) + 1
        max_repeat = max(buzz_counts.values(), default=0)
        buzz_ratio = total_buzz / len(tokens)
        if max_repeat >= 8 and buzz_ratio >= 0.50:
            return "SUSPECTED_SPAM", "KEYWORD_STUFFING_SUSPECTED", False
    if len(_SPAM_PROMO_RE.findall(text)) >= 2 and signals <= 1:
        return "SUSPECTED_SPAM", "SPAM_OR_ADVERTISING_PATTERN", False
    if alnum_count < 40 or len(tokens) < 8:
        return "NEEDS_REVIEW", "VERY_LOW_TEXT_VOLUME", False
    if len(_NON_RESUME_FOLDED_RE.findall(folded)) >= 2 and signals <= 1:
        return "NEEDS_REVIEW", "NON_RESUME_DOCUMENT", False
    if signals == 0:
        return "NEEDS_REVIEW", "MULTILINGUAL_EDGE_CASE_REVIEW", False
    return "VALID", ("NEAR_DUPLICATE_REVISION" if is_near_dup else "LEGITIMATE_RESUME_VERIFIED"), True


class SyntheticDataGeneratorTest(unittest.TestCase):
    def test_exact_byte_reproducibility_on_disk_hashes_and_seed_sensitivity(self) -> None:
        with tempfile.TemporaryDirectory(prefix="tg037-det-") as tmp:
            base = Path(tmp)
            run_a = base / "run_a"
            run_b = base / "run_b"
            run_c = base / "run_c"

            manifest_a = generate_dataset(
                GeneratorConfig(20260601, 120, 25, 4, DEFAULT_TAXONOMY, run_a, repo_root=REPO_ROOT)
            )
            manifest_b = generate_dataset(
                GeneratorConfig(20260601, 120, 25, 4, DEFAULT_TAXONOMY, run_b, repo_root=REPO_ROOT)
            )
            manifest_c = generate_dataset(
                GeneratorConfig(20260602, 120, 25, 4, DEFAULT_TAXONOMY, run_c, repo_root=REPO_ROOT)
            )

            self.assertEqual(manifest_a, manifest_b)
            self.assertEqual((run_a / "manifest.json").read_bytes(), (run_b / "manifest.json").read_bytes())
            for entry in manifest_a["files"]:
                name = entry["path"]
                raw_a = (run_a / name).read_bytes()
                raw_b = (run_b / name).read_bytes()
                self.assertEqual(raw_a, raw_b)
                self.assertEqual(len(raw_a), entry["bytes"])
                self.assertEqual(hashlib.sha256(raw_a).hexdigest(), entry["sha256"])
                self.assertEqual(raw_a.count(b"\n"), entry["records"])
            self.assertNotEqual(manifest_a["bundleSha256"], manifest_c["bundleSha256"])

    def test_schema_fidelity_mvp1_taxonomy_v7_and_stage1_simhash_parity(self) -> None:
        taxonomy = load_taxonomy(DEFAULT_TAXONOMY)
        with tempfile.TemporaryDirectory(prefix="tg037-schema-") as tmp:
            out_dir = Path(tmp) / "out"
            manifest = generate_dataset(
                GeneratorConfig(20260601, 200, 40, 20, DEFAULT_TAXONOMY, out_dir, repo_root=REPO_ROOT)
            )
            self.assertEqual(manifest["counts"]["cvCategories"], 15)
            self.assertEqual(manifest["counts"]["cvScreeningSamples"], 300)

            # Verify companies.jsonl hygiene
            company_ids: set[str] = set()
            for line in (out_dir / "companies.jsonl").read_text(encoding="utf-8").splitlines():
                row = json.loads(line)
                validate_synthetic_text(row["name"])
                validate_synthetic_text(row["description"])
                company_ids.add(row["companyId"])
            self.assertEqual(len(company_ids), 4)

            # Verify jobs.jsonl V3 + mvp-1 + zero leaked cohorts
            job_ids: set[str] = set()
            for line in (out_dir / "jobs.jsonl").read_text(encoding="utf-8").splitlines():
                for cohort in FAIRNESS_COHORT_TOKENS:
                    self.assertNotIn(cohort, line.lower())
                row = json.loads(line)
                self.assertIn(row["companyId"], company_ids)
                self.assertIn(row["experienceBand"], EXPERIENCE_BANDS)
                self.assertIn(row["employmentType"], EMPLOYMENT_TYPES)
                self.assertEqual(row["state"], "PUBLISHED")
                req_pairs: set[tuple[str, str]] = set()
                for req in row["requirements"]:
                    self.assertEqual(req["taxonomyVersion"], taxonomy.version)
                    self.assertIn(req["canonicalSkillId"], taxonomy.by_id)
                    pair = (req["canonicalSkillId"], req["taxonomyVersion"])
                    self.assertNotIn(pair, req_pairs)
                    req_pairs.add(pair)
                job_ids.add(row["jobId"])

            # Verify profiles.jsonl V2 + mvp-1 + zero leaked cohorts
            profile_ids: set[str] = set()
            saw_confirmed_missing = False
            saw_opted_out = False
            for line in (out_dir / "profiles.jsonl").read_text(encoding="utf-8").splitlines():
                for cohort in FAIRNESS_COHORT_TOKENS:
                    self.assertNotIn(cohort, line.lower())
                row = json.loads(line)
                validate_synthetic_login(row["login"])
                self.assertIn(row["experienceBand"], EXPERIENCE_BANDS)
                if not row["discoveryOptIn"]:
                    saw_opted_out = True
                for fact in row["facts"]:
                    if fact["factType"] == "SKILL":
                        self.assertEqual(fact["taxonomyVersion"], taxonomy.version)
                        self.assertIn(fact["canonicalSkillId"], taxonomy.by_id)
                        if fact["assertionStatus"] == "CONFIRMED_MISSING":
                            saw_confirmed_missing = True
                profile_ids.add(row["profileId"])
            self.assertTrue(saw_confirmed_missing and saw_opted_out)

            # Verify sidecar splits disjoint & cover all jobs + profiles + all 4 style cohorts
            cal_ids: set[str] = set()
            held_ids: set[str] = set()
            seen_cohorts: set[str] = set()
            for line in (out_dir / "eval_sidecar.jsonl").read_text(encoding="utf-8").splitlines():
                row = json.loads(line)
                (cal_ids if row["split"] == "calibration" else held_ids).add(row["recordId"])
                if row["recordType"] == "PROFILE":
                    seen_cohorts.add(row["fairnessCohort"])
            self.assertEqual(len(cal_ids & held_ids), 0)
            self.assertEqual(cal_ids | held_ids, job_ids | profile_ids)
            self.assertEqual(seen_cohorts, set(FAIRNESS_COHORT_TOKENS))

            # Verify ALL 300 (15x20) CV samples against V7 enums, Stage1CvQualityGate parity & SimHash64 <= 6
            cv_rows = [
                json.loads(line)
                for line in (out_dir / "cv_screening_samples.jsonl").read_text(encoding="utf-8").splitlines()
            ]
            by_id = {row["sampleId"]: row for row in cv_rows}
            for spec in CV_CATEGORIES:
                cat_rows = [r for r in cv_rows if r["category"] == spec.category]
                self.assertEqual(len(cat_rows), 20)
                cal = {r["sampleId"] for r in cat_rows if r["split"] == "calibration"}
                held = {r["sampleId"] for r in cat_rows if r["split"] == "held_out"}
                self.assertEqual(len(cal), 6)
                self.assertEqual(len(held), 14)
                self.assertEqual(len(cal & held), 0)

            for row in cv_rows:
                self.assertIn(row["expectedStage1Verdict"], V7_SCREENING_STATUSES)
                if row["expectedStage2Eligible"]:
                    self.assertEqual(row["expectedStage1Verdict"], "VALID")
                validate_synthetic_text(row["text"])
                is_near_dup = False
                if row["category"] == "near_duplicate_variant":
                    src = by_id[row["duplicateOfSampleId"]]
                    self.assertEqual(row["split"], src["split"])
                    self.assertNotEqual(row["text"], src["text"])
                    dist = _hamming64(_simhash64(src["text"]), _simhash64(row["text"]))
                    self.assertLessEqual(dist, 6, f"SimHash64 distance {dist} > 6 for {row['sampleId']}")
                    is_near_dup = True
                status, reason, eligible = _simulate_stage1(row["text"], is_near_dup=is_near_dup)
                self.assertEqual(status, row["expectedStage1Verdict"], f"Verdict mismatch on {row['category']}")
                self.assertEqual(reason, row["expectedReasonCode"], f"Reason mismatch on {row['category']}")
                self.assertEqual(eligible, row["expectedStage2Eligible"], f"Stage2 mismatch on {row['category']}")

    def test_hygiene_hardening_rejects_bypasses(self) -> None:
        # Trailing newline and bad label login bypasses
        for bad_login in (
            "@".join(("synth-cand-000001", "synthetic.invalid")) + "\n",
            "@".join(("abc", "-bad-.invalid")),
            "@".join(("real.person", "gmail.com")),
        ):
            with self.assertRaises(ValueError):
                validate_synthetic_login(bad_login)

        # Emails (including trailing underscore/digits), VN/SG/US phones, SSN/IDs, secrets, cohorts
        bad_texts = (
            "Contact " + "@".join(("alice", "example.com")) + "_",
            "Contact " + "@".join(("alice", "example.com")) + "123",
            "Phone US: " + "-".join(("+1 415", "555", "0199")),
            "Phone VN: " + " ".join(("+84", "90", "123", "4567")),
            "Phone VN local: " + " ".join(("0901", "234", "567")),
            "Phone SG: " + " ".join(("+65", "9123", "4567")),
            "National ID: " + "-".join(("123", "45", "6789")),
            "Secret sk-" + "a" * 24,
            "Secret " + "ASIA" + "1234567890ABCDEF",
            "Secret " + "github_pat_" + "a" * 24,
            "Auth " + "Bearer " + "x" * 24,
            "-----" + "begin rsa private key-----",
            "Leaked cohort_concise_style token",
        )
        for sample in bad_texts:
            with self.assertRaises(ValueError, msg=f"Should have rejected: {sample!r}"):
                validate_synthetic_text(sample)

    def test_taxonomy_strict_validation_and_immutability(self) -> None:
        loaded = load_taxonomy(DEFAULT_TAXONOMY)
        with self.assertRaises(TypeError):
            loaded.by_id["x"] = loaded.entries[0]  # type: ignore[index]

        with tempfile.TemporaryDirectory(prefix="tg037-tax-") as tmp:
            base = Path(tmp)
            # Oversized (> 4 MiB)
            big = base / "big.json"
            big.write_bytes(b" " * (MAX_TAXONOMY_BYTES + 1))
            with self.assertRaises(ValueError):
                load_taxonomy(big)

            # Uppercase UUID rejected
            upper = base / "upper.json"
            upper.write_text(
                '{"taxonomyVersion":"mvp-1","entries":[{"canonicalSkillId":"00000000-0000-0000-0000-00000000000A","displayName":"Java","aliases":[]}]}',
                encoding="utf-8",
            )
            with self.assertRaises(ValueError):
                load_taxonomy(upper)

            # Duplicate JSON key rejected
            dup = base / "dup.json"
            dup.write_text(
                '{"taxonomyVersion":"mvp-1","taxonomyVersion":"evil","entries":[]}',
                encoding="utf-8",
            )
            with self.assertRaises(ValueError):
                load_taxonomy(dup)

            # Unknown field rejected
            unknown = base / "unknown.json"
            unknown.write_text(
                '{"taxonomyVersion":"mvp-1","extra":1,"entries":[{"canonicalSkillId":"00000000-0000-0000-0000-000000000001","displayName":"Java","aliases":[]}]}',
                encoding="utf-8",
            )
            with self.assertRaises(ValueError):
                load_taxonomy(unknown)

            # Control char & untrimmed rejected
            ctrl = base / "ctrl.json"
            ctrl.write_text(
                '{"taxonomyVersion":"mvp-1\\u0000","entries":[{"canonicalSkillId":"00000000-0000-0000-0000-000000000001","displayName":"Java","aliases":[]}]}',
                encoding="utf-8",
            )
            with self.assertRaises(ValueError):
                load_taxonomy(ctrl)

    def test_output_path_security_bounds_atomic_staging_and_force(self) -> None:
        with tempfile.TemporaryDirectory(prefix="tg037-sec-") as tmp:
            base = Path(tmp)
            out_dir = base / "out"

            # Reject empty Path(""), whitespace Path("   "), empty str, bools, negative and upper bounds
            for bad_cfg in (
                GeneratorConfig(1, 10, 5, 1, DEFAULT_TAXONOMY, Path(""), repo_root=REPO_ROOT),
                GeneratorConfig(1, 10, 5, 1, DEFAULT_TAXONOMY, Path("   "), repo_root=REPO_ROOT),
                GeneratorConfig(1, 10, 5, 1, DEFAULT_TAXONOMY, "   ", repo_root=REPO_ROOT),  # type: ignore[arg-type]
                GeneratorConfig(True, 10, 5, 1, DEFAULT_TAXONOMY, out_dir, repo_root=REPO_ROOT),  # type: ignore[arg-type]
                GeneratorConfig(-1, 10, 5, 1, DEFAULT_TAXONOMY, out_dir, repo_root=REPO_ROOT),
                GeneratorConfig(1, MAX_PROFILES + 1, 5, 1, DEFAULT_TAXONOMY, out_dir, repo_root=REPO_ROOT),
                GeneratorConfig(1, 10, MAX_JOBS + 1, 1, DEFAULT_TAXONOMY, out_dir, repo_root=REPO_ROOT),
                GeneratorConfig(1, 10, 5, MAX_CV_PER_CATEGORY + 1, DEFAULT_TAXONOMY, out_dir, repo_root=REPO_ROOT),
                GeneratorConfig(1, 10, 5, 1, DEFAULT_TAXONOMY, REPO_ROOT / "backend" / "x", repo_root=REPO_ROOT),
                GeneratorConfig(1, 10, 5, 1, DEFAULT_TAXONOMY, REPO_ROOT / "eval", force=True, repo_root=REPO_ROOT),
                GeneratorConfig(1, 10, 5, 1, DEFAULT_TAXONOMY, REPO_ROOT / "untracked-dir", repo_root=REPO_ROOT),
            ):
                with self.assertRaises(ValueError):
                    generate_dataset(bad_cfg)

            # str output_dir works cleanly via Python API (regression for TG37-R2-L1)
            str_out = base / "str_out"
            str_manifest = generate_dataset(
                GeneratorConfig(1, 3, 1, 1, DEFAULT_TAXONOMY, str(str_out), repo_root=REPO_ROOT)  # type: ignore[arg-type]
            )
            self.assertEqual(str_manifest["counts"]["profiles"], 3)

            # Non-empty dir rejected without force=True, allowed with force=True
            out_dir.mkdir()
            (out_dir / "keep.txt").write_text("ok", encoding="utf-8")
            with self.assertRaises(ValueError):
                generate_dataset(GeneratorConfig(1, 5, 2, 1, DEFAULT_TAXONOMY, out_dir, force=False, repo_root=REPO_ROOT))
            manifest = generate_dataset(
                GeneratorConfig(1, 5, 2, 1, DEFAULT_TAXONOMY, out_dir, force=True, repo_root=REPO_ROOT)
            )
            self.assertEqual(manifest["counts"]["profiles"], 5)

            # Pre-existing directory occupying a target output filename must fail cleanly with zero FD leaks
            bad_target = base / "bad_target"
            bad_target.mkdir()
            (bad_target / OUTPUT_FILENAMES[2]).mkdir()
            with warnings.catch_warnings(record=True) as caught:
                warnings.simplefilter("always", ResourceWarning)
                with self.assertRaises(ValueError):
                    generate_dataset(
                        GeneratorConfig(1, 5, 2, 1, DEFAULT_TAXONOMY, bad_target, force=True, repo_root=REPO_ROOT)
                    )
            self.assertEqual([w for w in caught if issubclass(w.category, ResourceWarning)], [])

            # Symlink target test (when OS grants symlink privilege)
            sym_dir = base / "sym_dir"
            sym_dir.mkdir()
            protected = base / "protected.txt"
            protected.write_text("do-not-overwrite", encoding="utf-8")
            try:
                os.symlink(protected, sym_dir / "manifest.json")
            except OSError:
                pass
            else:
                with self.assertRaises(ValueError):
                    generate_dataset(
                        GeneratorConfig(1, 5, 2, 1, DEFAULT_TAXONOMY, sym_dir, force=True, repo_root=REPO_ROOT)
                    )
                self.assertEqual(protected.read_text(encoding="utf-8"), "do-not-overwrite")

    def test_edge_counts_and_cli_error_handling_and_small_scale(self) -> None:
        with tempfile.TemporaryDirectory(prefix="tg037-edge-") as tmp:
            base = Path(tmp)
            # Zero profiles / zero jobs / zero CV samples
            zero_manifest = generate_dataset(
                GeneratorConfig(9, 0, 0, 0, DEFAULT_TAXONOMY, base / "zero", repo_root=REPO_ROOT)
            )
            self.assertEqual(zero_manifest["counts"]["companies"], 0)
            self.assertEqual(zero_manifest["counts"]["cvScreeningSamples"], 0)

            # Single sample per CV category -> all held_out
            one_manifest = generate_dataset(
                GeneratorConfig(9, 2, 1, 1, DEFAULT_TAXONOMY, base / "one", repo_root=REPO_ROOT)
            )
            self.assertEqual(one_manifest["splitCounts"]["cv_screening_samples"], {"calibration": 0, "held_out": 15})

            # CLI rejects empty --output-dir cleanly with rc=2 (no traceback)
            err = io.StringIO()
            with redirect_stderr(err):
                rc = cli_main(["--preset", "smoke", "--output-dir", ""])
            self.assertEqual(rc, 2)
            self.assertIn("must not be empty", err.getvalue())

            # CLI --preset small (1,000 profiles / 100 jobs / 90 CV samples)
            out = io.StringIO()
            with redirect_stdout(out):
                rc_small = cli_main(["--preset", "small", "--seed", "77", "--output-dir", str(base / "small")])
            self.assertEqual(rc_small, 0)
            summary = json.loads(out.getvalue())
            self.assertEqual(summary["counts"]["profiles"], 1000)
            self.assertEqual(summary["counts"]["jobs"], 100)
            self.assertEqual(summary["counts"]["cvScreeningSamples"], 90)


if __name__ == "__main__":
    unittest.main()
