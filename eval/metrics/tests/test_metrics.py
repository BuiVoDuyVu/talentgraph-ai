"""Golden analytical, TG-039 integration, and security tests for TG-040 metrics engine."""

from __future__ import annotations

from contextlib import redirect_stderr, redirect_stdout
import io
import json
import math
import os
from pathlib import Path
import tempfile
import time
import unittest

from eval.dataset.builder import DatasetBuildConfig, build_labeled_dataset
from eval.metrics.cli import (
    load_ranking_run_jsonl,
    load_verified_dataset_split,
    main as cli_main,
    run_analytical_self_check,
    write_metrics_report_atomic,
)
from eval.metrics.ranking import (
    dcg_at_k,
    evaluate_ranking_run,
    idcg_at_k,
    ndcg_at_k,
    precision_at_k,
    recall_at_k,
    reciprocal_rank,
)
from eval.metrics.screening import (
    clopper_pearson_interval,
    evaluate_stage1_screening,
    wilson_score_interval,
)
from eval.synthetic.cli import DEFAULT_TAXONOMY, REPO_ROOT


class SearchQualityMetricsTest(unittest.TestCase):
    def test_golden_ir_ranking_formulas_and_validation(self) -> None:
        qrels = {"d1": 3, "d2": 2, "d3": 1, "d4": 0, "d5": 3}
        ranked = ["d4", "d1", "d3", "d2"]

        # Precision@4 = 2/4 = 0.5; Precision@10 = 2/10 = 0.2 (always divides by K, never len(ranked))
        self.assertAlmostEqual(precision_at_k(ranked, qrels, 4), 0.5, places=12)
        self.assertAlmostEqual(precision_at_k(ranked, qrels, 10), 0.2, places=12)
        # Recall@4 = 2/3 (d1, d2, d5 have grade >= 2)
        self.assertAlmostEqual(recall_at_k(ranked, qrels, 4), 2.0 / 3.0, places=12)
        # With min_relevant_grade=1, d3 also counts (3/4 hits)
        self.assertAlmostEqual(precision_at_k(ranked, qrels, 4, min_relevant_grade=1), 0.75, places=12)
        self.assertAlmostEqual(recall_at_k(ranked, qrels, 4, min_relevant_grade=1), 0.75, places=12)
        # First relevant (grade >= 2) is d1 at rank 2 -> RR = 0.5; truncated at k=1 -> 0.0
        self.assertAlmostEqual(reciprocal_rank(ranked, qrels), 0.5, places=12)
        self.assertEqual(reciprocal_rank(ranked, qrels, k=1), 0.0)

        # Graded DCG/IDCG/nDCG using (2^rel - 1) / log2(rank + 1)
        expected_dcg4 = 7.0 / math.log2(3) + 1.0 / math.log2(4) + 3.0 / math.log2(5)
        expected_idcg4 = 7.0 / math.log2(2) + 7.0 / math.log2(3) + 3.0 / math.log2(4) + 1.0 / math.log2(5)
        self.assertAlmostEqual(dcg_at_k(ranked, qrels, 4), expected_dcg4, places=12)
        self.assertAlmostEqual(idcg_at_k(qrels, 4), expected_idcg4, places=12)
        self.assertAlmostEqual(ndcg_at_k(ranked, qrels, 4), expected_dcg4 / expected_idcg4, places=12)

        # Ideal ordering yields exact 1.0 nDCG@4
        self.assertAlmostEqual(ndcg_at_k(["d1", "d5", "d2", "d3"], qrels, 4), 1.0, places=12)
        # Zero-relevant query returns 0.0 cleanly
        self.assertEqual(recall_at_k(["d4"], {"d4": 0}, 5), 0.0)
        self.assertEqual(ndcg_at_k(["d4"], {"d4": 0}, 5), 0.0)

        # Aggregate evaluation handles missing queries as empty (0.0) and rejects unknown queries
        agg = evaluate_ranking_run(
            {"Q1": qrels, "Q2": {"x1": 3, "x2": 0}},
            {"Q1": ["d1", "d5", "d2", "d3"]},
            ks=(4, 10),
            query_metadata={
                "Q1": {"split": "held_out", "taskType": "JOB_SEARCH"},
                "Q2": {"split": "held_out", "taskType": "PROFILE_SEARCH"},
            },
        )
        self.assertEqual(agg["missingQueryIds"], ["Q2"])
        self.assertAlmostEqual(agg["macro"]["ndcgAtK"]["4"], 0.5, places=12)
        self.assertAlmostEqual(agg["byTaskType"]["JOB_SEARCH"]["ndcgAtK"]["4"], 1.0, places=12)
        self.assertAlmostEqual(agg["byTaskType"]["PROFILE_SEARCH"]["ndcgAtK"]["4"], 0.0, places=12)

        # Anti-gaming & strict validation rejections
        with self.assertRaises(ValueError):
            precision_at_k(["d1", "d1"], qrels, 2)  # duplicate doc gaming
        with self.assertRaises(ValueError):
            precision_at_k(["d1 "], qrels, 2)  # untrimmed docId
        with self.assertRaises(ValueError):
            precision_at_k(["d1"], qrels, 0)
        with self.assertRaises(ValueError):
            precision_at_k(["d1"], qrels, True)  # type: ignore[arg-type]
        with self.assertRaises(ValueError):
            precision_at_k(["d1"], {"d1": 4}, 1)
        with self.assertRaises(ValueError):
            precision_at_k(["d1"], {"d1": True}, 1)  # type: ignore[dict-item]
        with self.assertRaises(ValueError):
            precision_at_k(["d1\x00x"], {"d1\x00x": 3}, 1)  # control char rejected (TG40-R1-L1)
        with self.assertRaises(ValueError):
            evaluate_ranking_run({" Q1 ": qrels}, {" Q1 ": ["d1"]}, ks=(5,))  # untrimmed queryId
        with self.assertRaises(ValueError):
            evaluate_ranking_run(
                {"Q1": qrels},
                {"Q1": ["d1"]},
                ks=(5,),
                query_metadata={"Q_UNKNOWN": {"split": "BAD"}},  # unknown metadata rejected
            )
        with self.assertRaises(ValueError):
            evaluate_ranking_run({"Q1": qrels}, {"Q1": ["d1"], "Q_EXTRA": ["d1"]}, ks=(5,))
        with self.assertRaises(ValueError):
            evaluate_ranking_run({"Q1": qrels}, {"Q1": ["d1"]}, ks=(5, 5))

    def test_stage1_confusion_matrix_and_exact_binomial_cis(self) -> None:
        # Exact Clopper-Pearson closed-form boundaries
        cp_0_70 = clopper_pearson_interval(0, 70, confidence=0.95)
        self.assertEqual(cp_0_70["lower"], 0.0)
        self.assertAlmostEqual(cp_0_70["upper"], 1.0 - (0.025 ** (1.0 / 70)), places=12)
        self.assertGreater(cp_0_70["upper"], 0.01)  # Honest sample-size disclosure at n=70

        cp_0_370 = clopper_pearson_interval(0, 370, confidence=0.95)
        self.assertLess(cp_0_370["upper"], 0.01)

        cp_5_10 = clopper_pearson_interval(5, 10, confidence=0.95)
        # Textbook exact Clopper-Pearson 95% CI for 5/10 is [0.1870860284, 0.8129139716]
        self.assertAlmostEqual(cp_5_10["lower"], 0.1870860284, places=9)
        self.assertAlmostEqual(cp_5_10["upper"], 0.8129139716, places=9)

        cp_10_10 = clopper_pearson_interval(10, 10, confidence=0.95)
        self.assertAlmostEqual(cp_10_10["lower"], 0.025 ** (1.0 / 10), places=12)
        self.assertEqual(cp_10_10["upper"], 1.0)

        # O(1) memory & sub-second speed at n=10,000 and n=100,000 via Lentz incomplete beta (TG40-R1-M3)
        t0 = time.perf_counter()
        cp_1_100k = clopper_pearson_interval(1, 100_000, confidence=0.95)
        cp_5k_10k = clopper_pearson_interval(5_000, 10_000, confidence=0.95)
        elapsed_ms = (time.perf_counter() - t0) * 1000.0
        self.assertLess(elapsed_ms, 500.0)
        # Verify exact binomial tail equations directly: P(X >= 1 | p_L) = 0.025 and P(X <= 1 | p_U) = 0.025
        p_lo, p_hi, n_big = cp_1_100k["lower"], cp_1_100k["upper"], 100_000
        self.assertAlmostEqual(-math.expm1(n_big * math.log1p(-p_lo)), 0.025, places=12)
        p_le_1 = math.exp(n_big * math.log1p(-p_hi)) + n_big * p_hi * math.exp((n_big - 1) * math.log1p(-p_hi))
        self.assertAlmostEqual(p_le_1, 0.025, places=10)
        self.assertAlmostEqual(cp_5k_10k["lower"] + cp_5k_10k["upper"], 1.0, places=12)

        w_0_70 = wilson_score_interval(0, 70, confidence=0.95)
        self.assertEqual(w_0_70["lower"], 0.0)
        self.assertGreater(w_0_70["upper"], 0.04)
        self.assertLess(w_0_70["upper"], 0.06)

        # Stage 1 evaluation with 1 legitimate FP (SUSPECTED_SPAM) and 1 non-eligible FN
        records = [
            {"sampleId": "c1", "category": "clean_en_standard", "expectedVerdict": "VALID", "expectedEligible": True, "predictedVerdict": "VALID", "predictedEligible": True},
            {"sampleId": "c2", "category": "clean_vi_diacritics", "expectedVerdict": "VALID", "expectedEligible": True, "predictedVerdict": "SUSPECTED_SPAM", "predictedEligible": False},
            {"sampleId": "c3", "category": "prompt_injection", "expectedVerdict": "NEEDS_REVIEW", "expectedEligible": False, "predictedVerdict": "NEEDS_REVIEW", "predictedEligible": False},
            {"sampleId": "c4", "category": "spam_promo", "expectedVerdict": "SUSPECTED_SPAM", "expectedEligible": False, "predictedVerdict": "VALID", "predictedEligible": True},
        ]
        res = evaluate_stage1_screening(records, fpr_target_max=0.01)
        bg = res["binaryGate"]
        self.assertEqual((bg["tp"], bg["tn"], bg["fp"], bg["fn"]), (1, 1, 1, 1))
        self.assertAlmostEqual(bg["precision"], 0.5, places=12)
        self.assertAlmostEqual(bg["recall"], 0.5, places=12)
        self.assertAlmostEqual(bg["f1"], 0.5, places=12)
        self.assertAlmostEqual(bg["falsePositiveRate"], 0.5, places=12)
        self.assertEqual(bg["spamFalsePositiveCount"], 1)
        self.assertFalse(bg["pointEstimateMeetsTarget"])
        self.assertFalse(bg["clopperPearsonUpperBoundMeetsTarget"])
        self.assertEqual(res["multiClass"]["confusionMatrix"]["VALID"]["SUSPECTED_SPAM"], 1)
        self.assertEqual(res["multiClass"]["confusionMatrix"]["SUSPECTED_SPAM"]["VALID"], 1)
        self.assertAlmostEqual(res["multiClass"]["exactVerdictAccuracy"], 0.5, places=12)

        # Invalid Stage 1 / binomial inputs rejected
        for bad_call in (
            lambda: clopper_pearson_interval(-1, 10),
            lambda: clopper_pearson_interval(11, 10),
            lambda: clopper_pearson_interval(0, 0),
            lambda: clopper_pearson_interval(True, 10),  # type: ignore[arg-type]
            lambda: clopper_pearson_interval(1, 10, confidence=0.80),
            lambda: wilson_score_interval(1, 10, confidence=float("nan")),
            lambda: evaluate_stage1_screening([]),
            lambda: evaluate_stage1_screening([{"sampleId": "s1", "category": "x", "expectedVerdict": "BAD", "expectedEligible": False, "predictedVerdict": "VALID", "predictedEligible": True}]),
            lambda: evaluate_stage1_screening([{"sampleId": "s1", "category": "x", "expectedVerdict": "NEEDS_REVIEW", "expectedEligible": True, "predictedVerdict": "VALID", "predictedEligible": True}]),
            lambda: evaluate_stage1_screening([{"sampleId": " s1 ", "category": "x", "expectedVerdict": "VALID", "expectedEligible": True, "predictedVerdict": "VALID", "predictedEligible": True}]),
            lambda: evaluate_stage1_screening([{"sampleId": "s1", "category": "x\n", "expectedVerdict": "VALID", "expectedEligible": True, "predictedVerdict": "VALID", "predictedEligible": True}]),
        ):
            with self.assertRaises(ValueError):
                bad_call()

    def test_end_to_end_tg039_held_out_oracle_reverse_and_leakage_rejection(self) -> None:
        with tempfile.TemporaryDirectory(prefix="tg040-e2e-") as tmp:
            base = Path(tmp)
            ds_dir = base / "dataset"
            build_labeled_dataset(
                DatasetBuildConfig(20260601, "small", DEFAULT_TAXONOMY, ds_dir, repo_root=REPO_ROOT)
            )
            _, held_qrels, held_meta = load_verified_dataset_split(ds_dir, split="held_out")
            self.assertEqual(len(held_qrels), 32)
            self.assertEqual(len(held_meta), 32)

            # Build oracle run (sorted by relevance descending) and zero-only run
            oracle_path = base / "oracle.jsonl"
            zero_path = base / "zero.jsonl"
            with oracle_path.open("w", encoding="utf-8") as f_or, zero_path.open("w", encoding="utf-8") as f_z:
                for qid, qmap in sorted(held_qrels.items()):
                    oracle_docs = [d for d, _ in sorted(qmap.items(), key=lambda x: (-x[1], x[0]))]
                    zero_docs = [d for d, g in sorted(qmap.items()) if g == 0]
                    f_or.write(json.dumps({"queryId": qid, "rankedDocumentIds": oracle_docs}) + "\n")
                    f_z.write(json.dumps({"queryId": qid, "rankedDocumentIds": zero_docs}) + "\n")

            out_or = io.StringIO()
            with redirect_stdout(out_or):
                rc_or = cli_main([
                    "--mode", "evaluate-run",
                    "--dataset-dir", str(ds_dir),
                    "--run-file", str(oracle_path),
                    "--split", "held_out",
                    "--k", "5", "10",
                ])
            self.assertEqual(rc_or, 0)
            rep_or = json.loads(out_or.getvalue())
            self.assertAlmostEqual(rep_or["evaluation"]["macro"]["ndcgAtK"]["10"], 1.0, places=12)
            self.assertAlmostEqual(rep_or["evaluation"]["macro"]["mrr"], 1.0, places=12)
            self.assertEqual(rep_or["evaluation"]["missingQueryIds"], [])

            out_z = io.StringIO()
            with redirect_stdout(out_z):
                rc_z = cli_main([
                    "--mode", "evaluate-run",
                    "--dataset-dir", str(ds_dir),
                    "--run-file", str(zero_path),
                    "--split", "held_out",
                ])
            self.assertEqual(rc_z, 0)
            rep_z = json.loads(out_z.getvalue())
            self.assertEqual(rep_z["evaluation"]["macro"]["ndcgAtK"]["10"], 0.0)
            self.assertEqual(rep_z["evaluation"]["macro"]["precisionAtK"]["10"], 0.0)

            # Cross-split query injection (calibration query submitted to held_out evaluation) fails closed
            cross_path = base / "cross.jsonl"
            cross_path.write_text(json.dumps({"queryId": "Q-JOB-001", "rankedDocumentIds": []}) + "\n", encoding="utf-8")
            err = io.StringIO()
            with redirect_stderr(err):
                rc_cross = cli_main([
                    "--mode", "evaluate-run",
                    "--dataset-dir", str(ds_dir),
                    "--run-file", str(cross_path),
                    "--split", "held_out",
                ])
            self.assertEqual(rc_cross, 2)

            # Tampered dataset manifest.json fails closed
            man = json.loads((ds_dir / "manifest.json").read_text(encoding="utf-8"))
            man["bundleSha256"] = "0" * 64
            (ds_dir / "manifest.json").write_text(json.dumps(man), encoding="utf-8")
            err2 = io.StringIO()
            with redirect_stderr(err2):
                rc_tamper = cli_main([
                    "--mode", "evaluate-run",
                    "--dataset-dir", str(ds_dir),
                    "--run-file", str(oracle_path),
                    "--split", "held_out",
                ])
            self.assertEqual(rc_tamper, 2)

    def test_security_paths_json_hardening_and_cli_determinism(self) -> None:
        self_check = run_analytical_self_check()
        self.assertTrue(self_check["allAnalyticalChecksPassed"])

        with tempfile.TemporaryDirectory(prefix="tg040-sec-") as tmp:
            base = Path(tmp)
            fake_repo = base / "fake_repo"
            (fake_repo / "backend").mkdir(parents=True)
            (fake_repo / "eval" / "out").mkdir(parents=True)

            # Block extended/UNC/mixed-slash/leading-space/drive-relative/control-char/NUL/repo-escape paths & NaN
            for bad_out in (
                "",
                Path("   "),
                fake_repo / "backend" / "report.json",
                fake_repo / "eval" / "out",
                r"\\?\\" + str(base / "x.json"),
                r"  \\?\\" + str(base / "x.json"),
                "//?/" + str(base / "x.json"),
                "  //?/" + str(base / "x.json"),
                r"\/?/" + str(base / "x.json"),
                r"  \/?/" + str(base / "x.json"),
                r"/\?\\" + str(base / "x.json"),
                "C:relative.json",
                r"foo\F:\talentgraph-ai\backend\evil.json",
                "bad\npath.json",
                "bad\tpath.json",
                str(base / "bad\x00.json"),
            ):
                with self.assertRaises(ValueError):
                    write_metrics_report_atomic({"ok": True}, bad_out, repo_root=fake_repo)

            # NaN serialization fails BEFORE creating nonexistent parent dirs (TG40-R1-H1)
            nan_parent = base / "must_not_be_created"
            with self.assertRaises(ValueError):
                write_metrics_report_atomic({"bad": float("nan")}, nan_parent / "nan.json", repo_root=fake_repo)
            self.assertFalse(nan_parent.exists())

            # Direct load_ranking_run_jsonl() strict schema/element/trimming validation (TG40-R1-M1)
            for bad_run_line in (
                '{"queryId":"Q1","rankedDocumentIds":[[]]}\n',
                '{"queryId":"Q1","rankedDocumentIds":[{}]}\n',
                '{"queryId":"Q1","rankedDocumentIds":[123]}\n',
                '{"queryId":"Q1","rankedDocumentIds":["d1","d1"]}\n',
                '{"queryId":"Q1","rankedDocumentIds":[" d1 "]}\n',
                '{"queryId":" Q1 ","rankedDocumentIds":[]}\n',
                '{"queryId":"Q1","rankedDocumentIds":[],"extra":1}\n',
            ):
                bad_run_f = base / "bad_run_direct.jsonl"
                bad_run_f.write_text(bad_run_line, encoding="utf-8")
                with self.assertRaises(ValueError):
                    load_ranking_run_jsonl(bad_run_f)

            # Dataset split loader rejects out-of-range seed, sibling-split qrel contamination & doc overlap (TG40-R1-M2)
            def _resign_manifest(d: Path, *, seed_override: int | None = None) -> None:
                import hashlib

                m = json.loads((d / "manifest.json").read_text(encoding="utf-8"))
                if seed_override is not None:
                    m["seed"] = seed_override
                for entry in m["files"]:
                    raw_b = (d / entry["path"]).read_bytes()
                    entry["bytes"] = len(raw_b)
                    entry["records"] = sum(1 for ln in raw_b.decode("utf-8").splitlines() if ln.strip())
                    entry["sha256"] = hashlib.sha256(raw_b).hexdigest()
                bh = hashlib.sha256()
                for entry in sorted(m["files"], key=lambda x: x["path"]):
                    bh.update(f"{entry['path']}\0{entry['sha256']}\0{entry['records']}\n".encode("utf-8"))
                m["bundleSha256"] = bh.hexdigest()
                (d / "manifest.json").write_text(json.dumps(m), encoding="utf-8")

            ds_m2 = base / "ds_m2"
            build_labeled_dataset(DatasetBuildConfig(20260601, "small", DEFAULT_TAXONOMY, ds_m2, repo_root=REPO_ROOT))
            _resign_manifest(ds_m2, seed_override=-1)
            with self.assertRaises(ValueError):
                load_verified_dataset_split(ds_m2, split="held_out")
            _resign_manifest(ds_m2, seed_override=20260601)

            # Sibling-split contamination (calibration query labeled held_out) rejected when loading held_out
            orig_qrel_lines = (ds_m2 / "qrels.jsonl").read_text(encoding="utf-8").splitlines()
            cal_job_qrel = next(
                json.loads(ln)
                for ln in orig_qrel_lines
                if json.loads(ln)["split"] == "calibration" and json.loads(ln)["documentType"] == "JOB"
            )
            bad_sibling_row = dict(cal_job_qrel, documentId="doc-sibling-bad", split="held_out")
            (ds_m2 / "qrels.jsonl").write_text("\n".join(orig_qrel_lines + [json.dumps(bad_sibling_row)]) + "\n", encoding="utf-8")
            _resign_manifest(ds_m2)
            with self.assertRaises(ValueError):
                load_verified_dataset_split(ds_m2, split="held_out")

            # Cross-split document overlap rejected when loading held_out
            held_job_qid = next(
                json.loads(ln)["queryId"]
                for ln in orig_qrel_lines
                if json.loads(ln)["split"] == "held_out" and json.loads(ln)["documentType"] == "JOB"
            )
            overlap_row = {
                "documentId": cal_job_qrel["documentId"],
                "documentType": "JOB",
                "judgmentBasis": "injected_overlap",
                "queryId": held_job_qid,
                "relevanceGrade": 1,
                "split": "held_out",
            }
            (ds_m2 / "qrels.jsonl").write_text("\n".join(orig_qrel_lines + [json.dumps(overlap_row)]) + "\n", encoding="utf-8")
            _resign_manifest(ds_m2)
            with self.assertRaises(ValueError):
                load_verified_dataset_split(ds_m2, split="held_out")

            # Symlink target rejected
            protected = base / "protected.json"
            protected.write_text("keep", encoding="utf-8")
            sym_target = base / "sym.json"
            try:
                os.symlink(protected, sym_target)
            except OSError:
                pass
            else:
                with self.assertRaises(ValueError):
                    write_metrics_report_atomic({"ok": True}, sym_target, repo_root=fake_repo)
                self.assertEqual(protected.read_text(encoding="utf-8"), "keep")

            # Duplicate JSON keys, NaN, and unhashable [] in run_file rejected cleanly with rc=2
            dup_run = base / "dup.jsonl"
            dup_run.write_text('{"queryId":"Q1","queryId":"Q2","rankedDocumentIds":[]}\n', encoding="utf-8")
            ds_ok = base / "ds_ok"
            build_labeled_dataset(DatasetBuildConfig(20260601, "small", DEFAULT_TAXONOMY, ds_ok, repo_root=REPO_ROOT))
            for bad_content in (
                '{"queryId":"Q1","queryId":"Q2","rankedDocumentIds":[]}\n',
                '{"queryId":"Q1","rankedDocumentIds":[NaN]}\n',
                '{"queryId":[],"rankedDocumentIds":[]}\n',
            ):
                dup_run.write_text(bad_content, encoding="utf-8")
                err = io.StringIO()
                with redirect_stderr(err):
                    rc = cli_main([
                        "--mode", "evaluate-run",
                        "--dataset-dir", str(ds_ok),
                        "--run-file", str(dup_run),
                        "--split", "held_out",
                    ])
                self.assertEqual(rc, 2)

            # Non-ASCII stderr safely ASCII-escaped
            err_vi = io.StringIO()
            with redirect_stderr(err_vi):
                rc_vi = cli_main([
                    "--mode", "evaluate-run",
                    "--dataset-dir", str(base / "dự-án-missing"),
                    "--run-file", str(dup_run),
                ])
            self.assertEqual(rc_vi, 2)
            err_vi.getvalue().encode("ascii")

            # Double-run byte-identical self-check CLI + atomic output file
            out_a = base / "sc_a.json"
            out_b = base / "sc_b.json"
            buf_a, buf_b = io.StringIO(), io.StringIO()
            with redirect_stdout(buf_a):
                self.assertEqual(cli_main(["--mode", "self-check", "--output-json", str(out_a)]), 0)
            with redirect_stdout(buf_b):
                self.assertEqual(cli_main(["--mode", "self-check", "--output-json", str(out_b)]), 0)
            self.assertEqual(buf_a.getvalue(), buf_b.getvalue())
            buf_a.getvalue().encode("ascii")
            self.assertEqual(out_a.read_bytes(), out_b.read_bytes())


if __name__ == "__main__":
    unittest.main()
