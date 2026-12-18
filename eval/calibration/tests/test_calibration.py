"""Regression tests for offline scoring, split isolation and verified CLI inputs."""

from __future__ import annotations

from contextlib import contextmanager, redirect_stderr, redirect_stdout
import hashlib
import io
import json
from pathlib import Path
import tempfile
from typing import Any, Callable, Iterator
import unicodedata
import unittest
from unittest.mock import Mock, patch

from eval.calibration import cli
from eval.calibration.calibrator import (
    BASELINE_WEIGHTS,
    SCALE,
    Document,
    Fit,
    HeldOutResult,
    PreparedSplit,
    Query,
    Ranked,
    Ranking,
    TfidfIndex,
    _selection_key,
    _verify_qrels,
    aggregate,
    experience_component,
    location_component,
    rank_document,
    semantic_component,
    skill_component,
    validate_weights,
    weight_grid,
)
from eval.calibration.fairness import (
    LEGITIMATE_CATEGORIES,
    audit_authorized_texts,
    audit_fairness,
    audit_stage1,
    headline_styles,
)
from eval.dataset.builder import _recompute_bundle_sha256
from eval.experiments.retrievers import AuthorizedDoc
from eval.synthetic.cli import REPO_ROOT


def _rows(path: Path) -> list[dict[str, Any]]:
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]


@contextmanager
def _mutate_bundle(
    directory: Path, name: str, mutate: Callable[[list[dict[str, Any]]], bytes],
) -> Iterator[None]:
    manifest_path, path = directory / "manifest.json", directory / name
    original_manifest, original_data = manifest_path.read_bytes(), path.read_bytes()
    try:
        changed = mutate(_rows(path))
        path.write_bytes(changed)
        manifest = json.loads(original_manifest)
        entry = next(item for item in manifest["files"] if item["path"] == name)
        entry.update(bytes=len(changed), records=len(changed.splitlines()), sha256=hashlib.sha256(changed).hexdigest())
        manifest["bundleSha256"] = _recompute_bundle_sha256(manifest["files"])
        manifest_path.write_text(json.dumps(manifest), encoding="utf-8")
        yield
    finally:
        path.write_bytes(original_data)
        manifest_path.write_bytes(original_manifest)


def _encoded(rows: list[dict[str, Any]]) -> bytes:
    return "".join(json.dumps(row, sort_keys=True, ensure_ascii=True) + "\n" for row in rows).encode("ascii")


@contextmanager
def _bind_dataset_to_corpus(dataset: Path, corpus: Path) -> Iterator[None]:
    path = dataset / "manifest.json"
    original = path.read_bytes()
    manifest = json.loads(original)
    manifest["corpusBundleSha256"] = json.loads((corpus / "manifest.json").read_bytes())["bundleSha256"]
    path.write_text(json.dumps(manifest), encoding="ascii")
    try:
        yield
    finally:
        path.write_bytes(original)


def _change_qrel(rows: list[dict[str, Any]], split: str, doc_id: str, doc_type: str) -> bytes:
    row = next(row for row in rows if row["split"] == split and row["documentType"] == doc_type)
    row["documentId"] = doc_id
    return _encoded(rows)


def _change_held_out_grades(rows: list[dict[str, Any]]) -> bytes:
    for row in rows:
        if row["split"] == "held_out":
            row["relevanceGrade"] = 3 - row["relevanceGrade"]
    return _encoded(rows)


def _remove_query_text(rows: list[dict[str, Any]]) -> bytes:
    rows[0].pop("queryText")
    return _encoded(rows)


def _change_query_location(rows: list[dict[str, Any]], split: str, location: str) -> bytes:
    next(row for row in rows if row["split"] == split)["location"] = location
    return _encoded(rows)


def _main(args: list[str]) -> tuple[int, str, str]:
    output, errors = io.StringIO(), io.StringIO()
    with redirect_stdout(output), redirect_stderr(errors):
        try:
            rc = cli.main(args)
        except SystemExit as exit_error:
            rc = int(exit_error.code)
    return rc, output.getvalue(), errors.getvalue()


class CalibrationBundleTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        temporary = tempfile.TemporaryDirectory(prefix="tg042-input-tests-")
        cls.addClassCleanup(temporary.cleanup)
        cls.root = Path(temporary.name)
        cls.corpus, cls.dataset = cli._generate_bundles(cls.root, cli.Inputs("small", cli.DEFAULT_SEED, 10))
        cls.profiles = _rows(cls.corpus / "profiles.jsonl")
        cls.sidecar = {row["recordId"]: row for row in _rows(cls.corpus / "eval_sidecar.jsonl")}
        cls.args = ["--corpus-dir", str(cls.corpus), "--dataset-dir", str(cls.dataset)]

    def test_small_output_is_byte_identical_and_contains_complete_audits(self) -> None:
        first, second = (self.root / f"result-{idx}.json" for idx in (1, 2))
        for path in (first, second):
            rc, stdout, stderr = _main([*self.args, "--output-json", str(path)])
            self.assertEqual(rc, 0, stderr)
            self.assertIn("elapsedSeconds", json.loads(stdout))
        raw = first.read_bytes()
        self.assertEqual(raw, second.read_bytes())
        report = json.loads(raw)
        self.assertNotIn("elapsedSeconds", report)
        self.assertIs(report["offlineEvaluationOnly"], True)
        self.assertIs(report["calibration"]["heldOutUsed"], False)
        self.assertEqual(report["calibration"]["queryCount"], 16)
        self.assertEqual(report["heldOut"]["queryCount"], 32)
        self.assertEqual(report["heldOut"]["evaluatedConfigurations"], 2)
        self.assertEqual(report["actualRuntimeSpendUsd"], 0.0)
        self.assertIsNot(type(report["actualRuntimeSpendUsd"]), bool)
        self._assert_audit(report["fairness"])

    def _assert_audit(self, fairness: dict[str, Any]) -> None:
        ranking = fairness["rankingAudit"]
        for label in ("baseline", "calibrated"):
            frame = ranking["counterfactual"][label]
            self.assertGreaterEqual(frame["maxAbsoluteFitScoreDifference"], 0)
            self.assertLessEqual(frame["maxAbsoluteFitScoreDifference"], 1)
            self.assertGreaterEqual(frame["maxAbsoluteRankShift"], 0)
            exposure = ranking["exposure"][label]
            self.assertEqual(len(exposure["byCohort"]), 4)
            self.assertGreaterEqual(exposure["minMaxExposureRatio"], 0)
            self.assertLessEqual(exposure["maxAbsoluteShareGap"], 1)
        stage1 = fairness["stage1"]["byCategory"]
        self.assertEqual(set(stage1), set(LEGITIMATE_CATEGORIES))
        for row in stage1.values():
            self.assertAlmostEqual(row["passRate"] + row["falsePositiveRate"], 1)
            self.assertGreaterEqual(row["spamFalsePositiveCount"], 0)
            self.assertIn("upper", row["fprClopperPearson95"])
            self.assertIn("upper", row["fprWilson95"])

    def test_held_out_grade_mutation_cannot_change_selected_weights(self) -> None:
        original = cli.execute_calibration(corpus_dir=self.corpus, dataset_dir=self.dataset, step=20)
        with _mutate_bundle(self.dataset, "qrels.jsonl", _change_held_out_grades):
            changed = cli.execute_calibration(corpus_dir=self.corpus, dataset_dir=self.dataset, step=20)
        self.assertEqual(original["calibration"], changed["calibration"])
        self.assertNotEqual(original["heldOut"]["baseline"]["metrics"], changed["heldOut"]["baseline"]["metrics"])

    def test_resigned_opted_out_and_cross_split_qrels_fail_in_both_splits(self) -> None:
        opted_out = next(row["profileId"] for row in self.profiles if row["discoveryOptIn"] is False)
        for split in ("calibration", "held_out"):
            other = "held_out" if split == "calibration" else "calibration"
            crossed = next(row["profileId"] for row in self.profiles
                           if row["discoveryOptIn"] is True and self.sidecar[row["profileId"]]["split"] == other)
            for target in (opted_out, crossed):
                with self.subTest(split=split, target=target):
                    self._reject_bundle("qrels.jsonl", lambda rows: _change_qrel(rows, split, target, "PROFILE"))

    def test_resigned_missing_query_text_and_corrupt_jsonl_fail_closed(self) -> None:
        self._reject_bundle("queries.jsonl", _remove_query_text)
        self._reject_bundle("qrels.jsonl", lambda rows: b"{malformed\n" + _encoded(rows[1:]))

    def test_resigned_query_locations_cannot_bypass_fairness_audit(self) -> None:
        for split in ("calibration", "held_out"):
            for location in ("Ha Noi cohort_unlisted", "Ha Noi age: 29"):
                with self.subTest(split=split, location=location):
                    self._reject_bundle("queries.jsonl", lambda rows: _change_query_location(rows, split, location))

    def test_resigned_corpus_cannot_smuggle_controls_or_protected_markers(self) -> None:
        probes = (
            ("JOB", "calibration", "description", "Engineer g\u200bender: x"),
            ("JOB", "held_out", "description", "Engineer\x07"),
            ("JOB", "held_out", "description", "Engineer gioi tinh: nam"),
            ("JOB", "held_out", "title", "Engineer\nDeveloper"),
            ("JOB", "calibration", "title", "Engineer xcohort_unlisted"),
            ("JOB", "calibration", "location", "Ha \u202eNoi"),
            ("PROFILE", "held_out", "location", "Ha\u200b Noi"),
            ("PROFILE", "calibration", "headline", "Engineer\tDeveloper"),
        )
        for kind, split, field, value in probes:
            with self.subTest(kind=kind, split=split, field=field, value=value):
                self._reject_corpus_field(kind, split, field, value)

    def test_resigned_corpus_rejects_invalid_experience_bands(self) -> None:
        for kind in ("JOB", "PROFILE"):
            with self.subTest(kind=kind):
                self._reject_corpus_field(kind, "held_out", "experienceBand", "MEGA")

    def _reject_corpus_field(self, kind: str, split: str, field: str, value: str) -> None:
        id_field = "jobId" if kind == "JOB" else "profileId"

        def eligible(row: dict[str, Any]) -> bool:
            return row["state"] == "PUBLISHED" if kind == "JOB" else row["discoveryOptIn"] is True

        def mutate(rows: list[dict[str, Any]]) -> bytes:
            target = next(row for row in rows if eligible(row) and self.sidecar[row[id_field]]["split"] == split)
            target[field] = value
            return _encoded(rows)

        with (_mutate_bundle(self.corpus, f"{kind.lower()}s.jsonl", mutate),
              _bind_dataset_to_corpus(self.dataset, self.corpus)):
            self._assert_rejected(self.args)

    def test_post_verification_query_byte_swap_is_rejected(self) -> None:
        query_path = self.dataset / "queries.jsonl"
        original_bytes = query_path.read_bytes()
        read = cli._read_verified_queries_jsonl

        def swap_then_read(path: Path, manifest: dict[str, Any]) -> list[dict[str, Any]]:
            query_path.write_bytes(original_bytes.replace(b"queryText", b"spoofText", 1))
            try:
                return read(path, manifest)
            finally:
                query_path.write_bytes(original_bytes)

        with patch.object(cli, "_read_verified_queries_jsonl", side_effect=swap_then_read):
            self._assert_rejected(self.args)

    def _reject_bundle(self, name: str, mutate: Callable[[list[dict[str, Any]]], bytes]) -> None:
        with _mutate_bundle(self.dataset, name, mutate):
            self._assert_rejected(self.args)

    def _assert_rejected(self, args: list[str]) -> None:
        output = self.root / "must-not-exist.json"
        with patch.object(cli, "calibrate", side_effect=AssertionError("Invalid input reached weight selection")):
            rc, stdout, stderr = _main([*args, "--output-json", str(output)])
        self.assertEqual(rc, 2)
        self.assertEqual(stdout, "")
        self.assertTrue(stderr.isascii())
        self.assertNotIn("Traceback", stderr)
        self.assertFalse(output.exists())


class CalibrationInputTest(unittest.TestCase):
    def test_rejects_unsafe_output_before_evaluation(self) -> None:
        with tempfile.TemporaryDirectory(prefix="tg042-path-tests-") as directory:
            parent_file = Path(directory) / "file.txt"
            parent_file.write_text("sentinel", encoding="ascii")
            failures = [str(Path(directory).anchor), directory, str(parent_file / "out.json"),
                        str(REPO_ROOT / "eval" / "must-not-exist.json"), "C:out.json", " out.json", "out*.json",
                        "out.json\u200b", "out.json:alternate"]
            with patch.object(cli, "execute_calibration", side_effect=AssertionError("Path reached evaluation")):
                for path in failures:
                    with self.subTest(path=path):
                        self.assertEqual(_main(["--output-json", path])[0], 2)
            self.assertEqual(parent_file.read_text(encoding="ascii"), "sentinel")

    def test_rejects_invalid_steps_seeds_and_unpaired_directories(self) -> None:
        for args in (["--step", "7"], ["--seed", "-1"], ["--seed", "4294967296"], ["--seed", "h\u00e9"],
                     ["--corpus-dir", "missing"]):
            with self.subTest(args=args):
                rc, stdout, stderr = _main(args)
                self.assertEqual((rc, stdout), (2, ""))
                self.assertTrue(stderr.isascii())
                self.assertNotIn("Traceback", stderr)

    def test_weight_grid_contains_baseline_and_all_configurations_are_valid(self) -> None:
        for step in (5, 10, 20):
            candidates = list(weight_grid(step))
            self.assertIn(BASELINE_WEIGHTS, candidates)
            self.assertEqual(candidates, sorted(set(candidates)))
            self.assertTrue(all(sum(weights) == 100 and min(weights) >= 0 and sum(weights[:2]) > 0
                                for weights in candidates))

    def test_audit_refuses_cohort_markers_and_protected_attributes(self) -> None:
        audit_authorized_texts(["Junior Java engineer", "PostgreSQL and REST API"])
        for text in ("Java cohort_unlisted", "Java age: 29", "Java religion: Buddhism"):
            with self.subTest(text=text), self.assertRaises(ValueError):
                audit_authorized_texts([text])

    def test_audit_only_accepts_iterables_of_clean_text(self) -> None:
        for invalid in ("age: 29", b"age: 29", 123, None, [b"Java"]):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                audit_authorized_texts(invalid)
        for control in ("\r", "\t", "\x07", "\u200b", "\u202e", "\ud800"):
            with self.subTest(control=control), self.assertRaises(ValueError):
                audit_authorized_texts([f"Java{control}REST"])
        self.assertEqual(audit_authorized_texts(iter(["Java\nREST"]))["auditedTextCount"], 1)

    def test_audit_detects_prefixed_cohorts_and_folded_vietnamese(self) -> None:
        markers = ("_cohort_unlisted", "xcohort_unlisted", "giới tính", "gioi tinh", "dân tộc",
                   "dan toc", "tôn giáo", "ton giao", "quốc tịch", "quoc tich", "ngày sinh",
                   "ngay sinh", "tuổi", "tuoi", "hôn nhân", "hon nhan", "sức khỏe", "suc khoe")
        for marker in markers:
            with self.subTest(marker=marker), self.assertRaises(ValueError):
                audit_authorized_texts([f"Engineer {marker}: synthetic"])


class PublicBoundaryTest(unittest.TestCase):
    def setUp(self) -> None:
        identifier = "00000000-0000-4000-8000-000000000001"
        self.profile = Document(AuthorizedDoc(identifier, 1, "PROFILE", "Engineer", "Ha Noi", "MID", frozenset()),
                                {}, "Engineer")
        self.query = Query("query", "PROFILE_SEARCH", "held_out", "Engineer", frozenset(), "MID", "Ha Noi")
        index = Mock(spec=TfidfIndex)
        self.held = PreparedSplit("held_out", (self.query,), {"query": {}}, (), (self.profile,), index, index)
        self.sidecar = {identifier: {"recordType": "PROFILE", "split": "held_out",
                                    "fairnessCohort": "cohort_en_standard"}}
        self.complete = Ranking({}, {"query": ()})
        self.missing = Ranking({}, {})

    def test_public_ranking_and_fairness_validate_weights(self) -> None:
        invalid = ({45: "a", 30: "b", 20: "c", 5: "d"}, "4530", b"4530", 100,
                   (-1, 51, 40, 10), (True, 49, 40, 10), (0, 0, 50, 50), (50, 50, 50, 50))
        result = HeldOutResult(self.complete, self.complete)
        for weights in invalid:
            with self.subTest(weights=weights):
                self.assertRaises(ValueError, validate_weights, weights)
                self.assertRaises(ValueError, rank_document, self.profile, (SCALE, None, None, None), weights)
                self.assertRaises(ValueError, audit_fairness, self.held, result, weights, self.sidecar)
        with self.assertRaises(ValueError):
            rank_document(self.profile, (-1, None, None, None), BASELINE_WEIGHTS)

    def test_missing_query_rankings_are_domain_errors_in_either_configuration(self) -> None:
        for frames in ((self.complete, self.missing), (self.missing, self.complete)):
            with self.subTest(frames=frames), self.assertRaises(ValueError):
                audit_fairness(self.held, HeldOutResult(*frames), BASELINE_WEIGHTS, self.sidecar)

    def test_stage1_and_qrels_reject_non_container_and_malformed_rows(self) -> None:
        for invalid in (123, None, "CV", b"CV", {"sample": 1}, [123]):
            with self.subTest(cv_samples=invalid), self.assertRaises(ValueError):
                audit_stage1(invalid)
        for invalid in (123, None, ["query"], {"query": 123}, {"query": []}):
            with self.subTest(qrels=invalid), self.assertRaises(ValueError):
                _verify_qrels((self.query,), invalid, (), (self.profile,))

    def test_headline_styles_validate_band_and_use_out_of_corpus_number(self) -> None:
        for band in ("MEGA", [], None):
            with self.subTest(band=band), self.assertRaises(ValueError):
                headline_styles("Engineer", band)
        styles = headline_styles("Engineer", "MID")
        self.assertEqual(len(styles), 4)
        joined = " ".join(styles.values())
        self.assertIn("#00000", joined)
        self.assertNotIn("#00001", joined)


class MatchV1ParityTest(unittest.TestCase):
    def test_explicit_missing_is_assessed_while_unknown_is_omitted(self) -> None:
        supported, missing, unknown = ((str(idx), "mvp-1") for idx in range(3))
        evidence = {supported: "SUPPORTED", missing: "CONFIRMED_MISSING", (unknown[0], "demo-1"): "SUPPORTED"}
        self.assertEqual(skill_component((supported, missing, missing, unknown), evidence), 500_000)
        self.assertEqual(skill_component((missing,), evidence), 0)
        self.assertIsNone(skill_component((unknown,), evidence))
        self.assertEqual(aggregate((0, SCALE, None, None), BASELINE_WEIGHTS), Fit(400_000, 75))
        self.assertEqual(aggregate((None, SCALE, None, None), BASELINE_WEIGHTS), Fit(SCALE, 30))
        self.assertEqual(aggregate((None, None, None, None), BASELINE_WEIGHTS), Fit(None, 0))

    def test_rounds_components_before_the_final_half_up_division(self) -> None:
        keys = [(str(idx), "mvp-1") for idx in range(3)]
        evidence = {keys[0]: "SUPPORTED", keys[1]: "CONFIRMED_MISSING", keys[2]: "CONFIRMED_MISSING"}
        self.assertEqual(skill_component(keys, evidence), 333_333)
        semantic = semantic_component(0.9999995)
        self.assertEqual(semantic, 1)
        self.assertEqual(aggregate((0, semantic, None, None), (50, 50, 0, 0)), Fit(1, 100))

    def test_experience_location_and_semantic_boundaries(self) -> None:
        self.assertIsNone(experience_component(None, "ENTRY"))
        self.assertEqual(experience_component("MID", "MID"), SCALE)
        self.assertEqual(experience_component("MID", "SENIOR"), 500_000)
        self.assertEqual(experience_component("ENTRY", "SENIOR"), 0)
        self.assertIsNone(location_component("", "Ha Noi"))
        self.assertEqual(location_component("  hA nOi  ", "Ha Noi, Viet Nam"), SCALE)
        self.assertEqual(location_component("Remote", "Ha Noi"), 500_000)
        self.assertEqual(location_component("Da Nang", "Ha Noi"), 0)
        self.assertIsNone(semantic_component(None))
        self.assertEqual(semantic_component(-0.000001), SCALE)
        self.assertEqual(semantic_component(1.000001), 0)
        with self.assertRaises(ValueError):
            semantic_component(float("nan"))

    def test_location_uses_projection_normalization(self) -> None:
        composed = "Hà Nội"
        self.assertEqual(location_component(unicodedata.normalize("NFD", composed), composed), SCALE)
        self.assertIsNone(location_component("\u200b\u202e\x07\ud800", composed))
        self.assertEqual(location_component("Ha  Noi\r\nRemote", "Ha Noi\nRemote"), SCALE)
        self.assertEqual(location_component("Ha\tNoi\rRemote", "Ha Noi\nRemote"), SCALE)
        self.assertEqual(location_component("Ha\u202fNoi\nRemote", "Ha Noi Remote"), SCALE // 2)
        for invalid in (123, [], True):
            with self.subTest(value=invalid):
                self.assertRaises(ValueError, location_component, invalid, composed)
                self.assertRaises(ValueError, experience_component, "MID", invalid)

    def test_rank_ties_use_available_score_coverage_and_unsigned_uuid(self) -> None:
        low, high = "00000000-0000-4000-8000-000000000001", "ffffffff-0000-4000-8000-000000000001"
        low_unsigned, high_unsigned = (int(doc.replace("-", ""), 16) for doc in (low, high))
        unavailable = Ranked(low, low_unsigned, None, 0)
        thin = Ranked(low, low_unsigned, 0, 5)
        stronger = Ranked(high, high_unsigned, 0, 45)
        first = Ranked(low, low_unsigned, 0, 45)
        self.assertEqual(sorted([unavailable, thin, stronger, first], key=Ranked.sort_key),
                         [first, stronger, thin, unavailable])
        higher = Ranked(high, high_unsigned, None, 100)
        self.assertEqual(sorted([higher, unavailable], key=Ranked.sort_key), [unavailable, higher])

    def test_weight_validation_and_selection_priorities(self) -> None:
        for weights in ((-1, 51, 40, 10), (True, 49, 40, 10), (44, 30, 20, 5), (0, 0, 60, 40)):
            with self.subTest(weights=weights), self.assertRaises(ValueError):
                validate_weights(weights)
        macro = {"ndcgAtK": {"10": 0.6}, "precisionAtK": {"10": 0.4}, "mrr": 0.3}
        metrics = {"macro": macro}
        candidate = (40, 30, 20, 10)
        self.assertEqual(_selection_key(metrics, candidate), (-0.6, -0.4, -0.3, 10, candidate))
        self.assertLess(_selection_key(metrics, BASELINE_WEIGHTS), _selection_key(metrics, candidate))
        self.assertLess(_selection_key(metrics, candidate), _selection_key(metrics, (50, 30, 20, 0)))


if __name__ == "__main__":
    unittest.main()
