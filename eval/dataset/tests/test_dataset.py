"""Comprehensive determinism, leakage-audit, and security tests for TG-039."""

from __future__ import annotations

from contextlib import redirect_stderr, redirect_stdout
import hashlib
import io
import json
import os
from pathlib import Path
import tempfile
import unittest
import warnings

from eval.dataset.builder import (
    DATASET_OUTPUT_FILENAMES,
    DATASET_PRESETS,
    DatasetBuildConfig,
    audit_labeled_dataset_files,
    build_labeled_dataset,
)
from eval.dataset.cli import main as cli_main
from eval.dataset.queries import EVAL_QUERIES, validate_eval_queries
from eval.synthetic.cli import DEFAULT_TAXONOMY, REPO_ROOT
from eval.synthetic.generator import GeneratorConfig, generate_dataset
from eval.taxonomy.benchmark import EVAL1_PATH


class LabeledEvaluationDatasetTest(unittest.TestCase):
    def test_curated_query_set_structure_and_determinism(self) -> None:
        validate_eval_queries()
        self.assertEqual(len(EVAL_QUERIES), 48)
        self.assertEqual(set(DATASET_PRESETS.keys()), {"small", "full"})
        self.assertEqual(sum(1 for q in EVAL_QUERIES if q.task_type == "JOB_SEARCH"), 24)
        self.assertEqual(sum(1 for q in EVAL_QUERIES if q.task_type == "PROFILE_SEARCH"), 24)
        self.assertEqual(sum(1 for q in EVAL_QUERIES if q.split == "calibration"), 16)
        self.assertEqual(sum(1 for q in EVAL_QUERIES if q.split == "held_out"), 32)
        q24 = next(q for q in EVAL_QUERIES if q.query_id == "Q-PRO-024")
        self.assertEqual(q24.experience_band, "ENTRY")

        with tempfile.TemporaryDirectory(prefix="tg039-det-") as tmp:
            base = Path(tmp)
            out_a = base / "a"
            out_b = base / "b"
            man_a = build_labeled_dataset(
                DatasetBuildConfig(20260601, "small", DEFAULT_TAXONOMY, out_a, repo_root=REPO_ROOT)
            )
            man_b = build_labeled_dataset(
                DatasetBuildConfig(20260601, "small", DEFAULT_TAXONOMY, out_b, repo_root=REPO_ROOT)
            )

            self.assertEqual(man_a, man_b)
            self.assertEqual((out_a / "manifest.json").read_bytes(), (out_b / "manifest.json").read_bytes())
            self.assertTrue(man_a["audit"]["allPassed"])
            for entry in man_a["files"]:
                raw_a = (out_a / entry["path"]).read_bytes()
                raw_b = (out_b / entry["path"]).read_bytes()
                self.assertEqual(raw_a, raw_b)
                self.assertEqual(len(raw_a), entry["bytes"])
                self.assertEqual(hashlib.sha256(raw_a).hexdigest(), entry["sha256"])

            for split in ("calibration", "held_out"):
                for grade in ("0", "1", "2", "3"):
                    self.assertGreater(man_a["gradeCounts"][split][grade], 0)

    def test_corpus_integrity_provenance_and_privacy_hardening(self) -> None:
        with tempfile.TemporaryDirectory(prefix="tg039-corpus-") as tmp:
            base = Path(tmp)
            corpus_dir = base / "corpus"
            out_dir = base / "dataset"

            generate_dataset(
                GeneratorConfig(20260601, 1_000, 100, 6, DEFAULT_TAXONOMY, corpus_dir, repo_root=REPO_ROOT)
            )
            manifest = build_labeled_dataset(
                DatasetBuildConfig(
                    20260601, "small", DEFAULT_TAXONOMY, out_dir, corpus_dir=corpus_dir, repo_root=REPO_ROOT
                )
            )
            self.assertTrue(manifest["audit"]["allPassed"])

            opted_out = {
                json.loads(line)["profileId"]
                for line in (corpus_dir / "profiles.jsonl").read_text(encoding="utf-8").splitlines()
                if not json.loads(line)["discoveryOptIn"]
            }
            self.assertGreater(len(opted_out), 0)
            re_audit = audit_labeled_dataset_files(out_dir, opted_out_profile_ids=opted_out, verify_manifest=True)
            self.assertTrue(re_audit["allPassed"])
            self.assertTrue(re_audit["checks"]["manifestSha256Parity"])

            # Provenance contradictions rejected (seed, preset, taxonomy mismatch, self-overwrite)
            for bad_cfg in (
                DatasetBuildConfig(99999, "small", DEFAULT_TAXONOMY, base / "bad_seed", corpus_dir=corpus_dir, repo_root=REPO_ROOT),
                DatasetBuildConfig(20260601, "full", DEFAULT_TAXONOMY, base / "bad_preset", corpus_dir=corpus_dir, repo_root=REPO_ROOT),
                DatasetBuildConfig(20260601, "small", EVAL1_PATH, base / "bad_tax", corpus_dir=corpus_dir, repo_root=REPO_ROOT),
                DatasetBuildConfig(20260601, "small", DEFAULT_TAXONOMY, corpus_dir, corpus_dir=corpus_dir, force=True, repo_root=REPO_ROOT),
                DatasetBuildConfig(20260601, "small", DEFAULT_TAXONOMY, corpus_dir / "sub", corpus_dir=corpus_dir, repo_root=REPO_ROOT),
            ):
                with self.assertRaises(ValueError):
                    build_labeled_dataset(bad_cfg)

            # Tampered bundleSha256 rejected (TG39-R1-H1)
            bad_bundle = base / "bad_bundle"
            generate_dataset(GeneratorConfig(20260601, 1_000, 100, 6, DEFAULT_TAXONOMY, bad_bundle, repo_root=REPO_ROOT))
            m_data = json.loads((bad_bundle / "manifest.json").read_text(encoding="utf-8"))
            m_data["bundleSha256"] = "0" * 64
            (bad_bundle / "manifest.json").write_text(json.dumps(m_data), encoding="utf-8")
            with self.assertRaises(ValueError):
                build_labeled_dataset(
                    DatasetBuildConfig(20260601, "small", DEFAULT_TAXONOMY, base / "o1", corpus_dir=bad_bundle, repo_root=REPO_ROOT)
                )

            # Duplicate JSON key and NaN in corpus manifest rejected (TG39-R1-H1)
            dup_dir = base / "dup_man"
            dup_dir.mkdir()
            (dup_dir / "manifest.json").write_text('{"seed":20260601,"seed":1}', encoding="utf-8")
            with self.assertRaises(ValueError):
                build_labeled_dataset(
                    DatasetBuildConfig(20260601, "small", DEFAULT_TAXONOMY, base / "o2", corpus_dir=dup_dir, repo_root=REPO_ROOT)
                )

            nan_dir = base / "nan_man"
            nan_dir.mkdir()
            (nan_dir / "manifest.json").write_text('{"seed":NaN}', encoding="utf-8")
            with self.assertRaises(ValueError):
                build_labeled_dataset(
                    DatasetBuildConfig(20260601, "small", DEFAULT_TAXONOMY, base / "o3", corpus_dir=nan_dir, repo_root=REPO_ROOT)
                )

            # Malformed corpus manifest returns clean rc=2 in CLI (no AttributeError/KeyError traceback)
            bad_cli = base / "bad_cli"
            bad_cli.mkdir()
            (bad_cli / "manifest.json").write_text("[]", encoding="utf-8")
            err = io.StringIO()
            with redirect_stderr(err):
                rc = cli_main(["--preset", "small", "--corpus-dir", str(bad_cli), "--output-dir", str(base / "o4")])
            self.assertEqual(rc, 2)

            # String "false" discoveryOptIn bypass rejected (TG39-R1-H1)
            str_opt = base / "str_opt"
            generate_dataset(GeneratorConfig(20260601, 1_000, 100, 6, DEFAULT_TAXONOMY, str_opt, repo_root=REPO_ROOT))
            prof_lines = (str_opt / "profiles.jsonl").read_text(encoding="utf-8").splitlines()
            first = json.loads(prof_lines[0])
            first["discoveryOptIn"] = "false"
            prof_lines[0] = json.dumps(first, sort_keys=True, separators=(",", ":"))
            new_bytes = ("\n".join(prof_lines) + "\n").encode("utf-8")
            (str_opt / "profiles.jsonl").write_bytes(new_bytes)
            m_opt = json.loads((str_opt / "manifest.json").read_text(encoding="utf-8"))
            for f_entry in m_opt["files"]:
                if f_entry["path"] == "profiles.jsonl":
                    f_entry["bytes"] = len(new_bytes)
                    f_entry["sha256"] = hashlib.sha256(new_bytes).hexdigest()
            bh = hashlib.sha256()
            for f_entry in sorted(m_opt["files"], key=lambda x: x["path"]):
                bh.update(f"{f_entry['path']}\0{f_entry['sha256']}\0{f_entry['records']}\n".encode("utf-8"))
            m_opt["bundleSha256"] = bh.hexdigest()
            (str_opt / "manifest.json").write_text(json.dumps(m_opt), encoding="utf-8")
            with self.assertRaises(ValueError):
                build_labeled_dataset(
                    DatasetBuildConfig(20260601, "small", DEFAULT_TAXONOMY, base / "o5", corpus_dir=str_opt, repo_root=REPO_ROOT)
                )

    def test_standalone_auditor_fail_closed_checks(self) -> None:
        with tempfile.TemporaryDirectory(prefix="tg039-audit-") as tmp:
            base = Path(tmp)
            valid_dir = base / "valid"
            build_labeled_dataset(
                DatasetBuildConfig(20260601, "small", DEFAULT_TAXONOMY, valid_dir, repo_root=REPO_ROOT)
            )

            # Fail closed when opted_out_profile_ids is omitted (None)
            res_none = audit_labeled_dataset_files(valid_dir, opted_out_profile_ids=None, verify_manifest=True)
            self.assertFalse(res_none["allPassed"])
            self.assertFalse(res_none["checks"]["zeroOptedOutPositiveProfiles"])

            # Empty dataset fails closed
            empty_dir = base / "empty"
            empty_dir.mkdir()
            for fname in ("queries.jsonl", "qrels.jsonl", "cv_eval_labels.jsonl"):
                (empty_dir / fname).write_bytes(b"")
            res_empty = audit_labeled_dataset_files(empty_dir, opted_out_profile_ids=set(), verify_manifest=False)
            self.assertFalse(res_empty["allPassed"])
            self.assertFalse(res_empty["checks"]["nonEmptySplits"])

            # Tampered manifest.json fails manifestSha256Parity
            tampered_man = json.loads((valid_dir / "manifest.json").read_text(encoding="utf-8"))
            tampered_man["files"][0]["sha256"] = "f" * 64
            (valid_dir / "manifest.json").write_text(json.dumps(tampered_man), encoding="utf-8")
            res_tamper = audit_labeled_dataset_files(valid_dir, opted_out_profile_ids=set(), verify_manifest=True)
            self.assertFalse(res_tamper["allPassed"])
            self.assertFalse(res_tamper["checks"]["manifestSha256Parity"])

            # Corrupt manifest.json fails manifestSha256Parity cleanly (no raw UnicodeDecodeError)
            (valid_dir / "manifest.json").write_bytes(b"\xff\xfe{invalid")
            res_corrupt = audit_labeled_dataset_files(valid_dir, opted_out_profile_ids=set(), verify_manifest=True)
            self.assertFalse(res_corrupt["allPassed"])
            self.assertFalse(res_corrupt["checks"]["manifestSha256Parity"])

            # Invalid relevanceGrade=99 and unknown queryId fail cleanly (no KeyError)
            bad_qrel_line = json.dumps(
                {
                    "documentId": "doc-x",
                    "documentType": "PROFILE",
                    "judgmentBasis": "bad",
                    "queryId": "Q-UNKNOWN-999",
                    "relevanceGrade": 99,
                    "split": "calibration",
                }
            )
            with (valid_dir / "qrels.jsonl").open("ab") as fp:
                fp.write((bad_qrel_line + "\n").encode("utf-8"))
            res_bad = audit_labeled_dataset_files(valid_dir, opted_out_profile_ids=set(), verify_manifest=False)
            self.assertFalse(res_bad["allPassed"])
            self.assertFalse(res_bad["checks"]["qrelDomainsValid"])

            # Unhashable JSON fields ([]) in queries/qrels/cv_eval_labels/manifest fail closed (no TypeError)
            unhash_dir = base / "unhash"
            unhash_dir.mkdir()
            (unhash_dir / "queries.jsonl").write_text(
                json.dumps({"queryId": [], "split": "calibration", "taskType": "JOB_SEARCH"}) + "\n",
                encoding="utf-8",
            )
            (unhash_dir / "qrels.jsonl").write_text(
                json.dumps(
                    {
                        "documentId": [],
                        "documentType": [],
                        "queryId": [],
                        "relevanceGrade": 2,
                        "split": "calibration",
                    }
                )
                + "\n",
                encoding="utf-8",
            )
            (unhash_dir / "cv_eval_labels.jsonl").write_text(
                json.dumps(
                    {
                        "category": "clean_en_standard",
                        "duplicateOfSampleId": [],
                        "expectedStage1Verdict": [],
                        "expectedStage2Eligible": False,
                        "sampleId": "cv-1",
                        "split": "calibration",
                        "textSha256": "a" * 64,
                    }
                )
                + "\n",
                encoding="utf-8",
            )
            (unhash_dir / "manifest.json").write_text(
                json.dumps({"bundleSha256": "0" * 64, "files": [{"path": [], "bytes": 0, "records": 0, "sha256": ""}]}),
                encoding="utf-8",
            )
            res_unhash = audit_labeled_dataset_files(unhash_dir, opted_out_profile_ids=set(), verify_manifest=True)
            self.assertFalse(res_unhash["allPassed"])
            self.assertFalse(res_unhash["checks"]["manifestSha256Parity"])
            self.assertFalse(res_unhash["checks"]["cvStatusesV7Compliant"])
            self.assertFalse(res_unhash["checks"]["zeroCrossSplitCvDuplicates"])
            self.assertFalse(res_unhash["checks"]["qrelDomainsValid"])
            with self.assertRaises(ValueError):
                build_labeled_dataset(
                    DatasetBuildConfig(1, [], DEFAULT_TAXONOMY, base / "bad_preset_list", repo_root=REPO_ROOT)  # type: ignore[arg-type]
                )

            # Extended prefix rejected by auditor
            with self.assertRaises(ValueError):
                audit_labeled_dataset_files(r"\\?\\" + str(valid_dir), opted_out_profile_ids=set())

    def test_security_path_containment_taxonomy_path_fd_safety_and_cli(self) -> None:
        with tempfile.TemporaryDirectory(prefix="tg039-sec-") as tmp:
            base = Path(tmp)
            fake_repo = base / "fake_repo"
            (fake_repo / "backend").mkdir(parents=True)
            (fake_repo / "eval" / "out").mkdir(parents=True)

            # Reject bad seeds, removed smoke preset, extended taxonomy_path, extended/NUL/tracked output_dir
            for bad_cfg in (
                DatasetBuildConfig(-1, "small", DEFAULT_TAXONOMY, base / "x", repo_root=fake_repo),
                DatasetBuildConfig(True, "small", DEFAULT_TAXONOMY, base / "x", repo_root=fake_repo),  # type: ignore[arg-type]
                DatasetBuildConfig(1, "smoke", DEFAULT_TAXONOMY, base / "x", repo_root=fake_repo),
                DatasetBuildConfig(1, "small", r"\\?\\" + str(DEFAULT_TAXONOMY), base / "x", repo_root=fake_repo),
                DatasetBuildConfig(1, "small", "//?/" + str(DEFAULT_TAXONOMY), base / "x", repo_root=fake_repo),
                DatasetBuildConfig(1, "small", DEFAULT_TAXONOMY, "", repo_root=fake_repo),
                DatasetBuildConfig(1, "small", DEFAULT_TAXONOMY, Path("   "), repo_root=fake_repo),
                DatasetBuildConfig(1, "small", DEFAULT_TAXONOMY, fake_repo / "backend" / "ds", repo_root=fake_repo),
                DatasetBuildConfig(1, "small", DEFAULT_TAXONOMY, fake_repo / "eval", force=True, repo_root=fake_repo),
                DatasetBuildConfig(1, "small", DEFAULT_TAXONOMY, r"\\?\\" + str(fake_repo / "backend" / "ds"), repo_root=fake_repo),
                DatasetBuildConfig(1, "small", DEFAULT_TAXONOMY, "//?/" + str(fake_repo / "backend" / "ds"), repo_root=fake_repo),
                DatasetBuildConfig(1, "small", DEFAULT_TAXONOMY, str(base / "bad\x00dir"), repo_root=fake_repo),
            ):
                with self.assertRaises(ValueError):
                    build_labeled_dataset(bad_cfg)

            # Mid-stream failure AFTER all 3 streaming writers have opened & written queries/qrels:
            # verify ExitStack closes every open FD with zero ResourceWarning and leaves out_dir untouched.
            mid_corpus = base / "mid_corpus"
            generate_dataset(GeneratorConfig(20260601, 1_000, 100, 6, DEFAULT_TAXONOMY, mid_corpus, repo_root=REPO_ROOT))
            cv_lines = (mid_corpus / "cv_screening_samples.jsonl").read_text(encoding="utf-8").splitlines()
            bad_cv = json.loads(cv_lines[0])
            bad_cv["split"] = "invalid_split"
            cv_lines[0] = json.dumps(bad_cv, sort_keys=True, separators=(",", ":"))
            new_cv_bytes = ("\n".join(cv_lines) + "\n").encode("utf-8")
            (mid_corpus / "cv_screening_samples.jsonl").write_bytes(new_cv_bytes)
            m_mid = json.loads((mid_corpus / "manifest.json").read_text(encoding="utf-8"))
            for f_entry in m_mid["files"]:
                if f_entry["path"] == "cv_screening_samples.jsonl":
                    f_entry["bytes"] = len(new_cv_bytes)
                    f_entry["sha256"] = hashlib.sha256(new_cv_bytes).hexdigest()
            bh_mid = hashlib.sha256()
            for f_entry in sorted(m_mid["files"], key=lambda x: x["path"]):
                bh_mid.update(f"{f_entry['path']}\0{f_entry['sha256']}\0{f_entry['records']}\n".encode("utf-8"))
            m_mid["bundleSha256"] = bh_mid.hexdigest()
            (mid_corpus / "manifest.json").write_text(json.dumps(m_mid), encoding="utf-8")

            mid_out = base / "mid_out"
            with warnings.catch_warnings(record=True) as caught_mid:
                warnings.simplefilter("always", ResourceWarning)
                with self.assertRaises(ValueError):
                    build_labeled_dataset(
                        DatasetBuildConfig(20260601, "small", DEFAULT_TAXONOMY, mid_out, corpus_dir=mid_corpus, repo_root=fake_repo)
                    )
            self.assertEqual([w for w in caught_mid if issubclass(w.category, ResourceWarning)], [])
            self.assertFalse((mid_out / "manifest.json").exists())
            self.assertFalse((mid_out / "queries.jsonl").exists())

            # Pre-existing directory at target filename fails cleanly with zero ResourceWarning
            bad_target = base / "bad_target"
            bad_target.mkdir()
            (bad_target / DATASET_OUTPUT_FILENAMES[1]).mkdir()
            with warnings.catch_warnings(record=True) as caught:
                warnings.simplefilter("always", ResourceWarning)
                with self.assertRaises(ValueError):
                    build_labeled_dataset(
                        DatasetBuildConfig(1, "small", DEFAULT_TAXONOMY, bad_target, force=True, repo_root=fake_repo)
                    )
            self.assertEqual([w for w in caught if issubclass(w.category, ResourceWarning)], [])

            # Symlink target rejected
            sym_dir = base / "sym_dir"
            sym_dir.mkdir()
            protected = base / "protected.txt"
            protected.write_text("keep", encoding="utf-8")
            try:
                os.symlink(protected, sym_dir / "manifest.json")
            except OSError:
                pass
            else:
                with self.assertRaises(ValueError):
                    build_labeled_dataset(
                        DatasetBuildConfig(1, "small", DEFAULT_TAXONOMY, sym_dir, force=True, repo_root=fake_repo)
                    )
                self.assertEqual(protected.read_text(encoding="utf-8"), "keep")

            # CLI ASCII-safe stderr even on non-ASCII invalid path
            err = io.StringIO()
            with redirect_stderr(err):
                rc_bad = cli_main(["--preset", "small", "--corpus-dir", str(base / "dự-án-missing"), "--output-dir", str(base / "x")])
            self.assertEqual(rc_bad, 2)
            err.getvalue().encode("ascii")

            out = io.StringIO()
            with redirect_stdout(out):
                rc_ok = cli_main(["--preset", "small", "--seed", "20260601", "--output-dir", str(base / "cli_out")])
            self.assertEqual(rc_ok, 0)
            out.getvalue().encode("ascii")
            summary = json.loads(out.getvalue())
            self.assertTrue(summary["auditAllPassed"])
            self.assertEqual(summary["counts"]["queries"], 48)


if __name__ == "__main__":
    unittest.main()
