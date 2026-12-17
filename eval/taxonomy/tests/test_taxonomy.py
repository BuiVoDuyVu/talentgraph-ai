"""Comprehensive unit, security, and normalization evidence tests for TG-038."""

from __future__ import annotations

from contextlib import redirect_stderr, redirect_stdout
import io
import json
import os
from pathlib import Path
import tempfile
import unittest

from eval.taxonomy.benchmark import (
    DEFAULT_CASES_PATH,
    DEMO1_PATH,
    EVAL1_PATH,
    MVP1_PATH,
    REPO_ROOT,
    load_normalization_cases,
    run_versioned_benchmark,
    write_json_report_atomic,
)
from eval.taxonomy.cli import main as cli_main
from eval.taxonomy.normalizer import (
    STATUS_AMBIGUOUS,
    STATUS_MAPPED,
    STATUS_UNMAPPED,
    are_compatible,
    compare_versions,
    compile_taxonomy,
    normalize_term,
)


class VersionedSkillTaxonomyTest(unittest.TestCase):
    def test_version_lineage_immutability_and_exact_ambiguity_set(self) -> None:
        demo1 = compile_taxonomy(DEMO1_PATH)
        mvp1 = compile_taxonomy(MVP1_PATH)
        eval1 = compile_taxonomy(EVAL1_PATH)

        self.assertEqual(len(demo1.taxonomy.entries), 6)
        self.assertEqual(len(mvp1.taxonomy.entries), 45)
        self.assertEqual(len(eval1.taxonomy.entries), 80)

        with self.assertRaises(TypeError):
            eval1.term_targets["x"] = frozenset()  # type: ignore[index]

        diff_dm = compare_versions(demo1, mvp1)
        diff_me = compare_versions(mvp1, eval1)
        self.assertTrue(diff_dm["nonDestructiveSuperset"])
        self.assertEqual(diff_dm["preservedSkillCount"], 6)
        self.assertTrue(diff_me["nonDestructiveSuperset"])
        self.assertEqual(diff_me["preservedSkillCount"], 45)
        self.assertEqual(diff_me["addedSkillCount"], 35)
        self.assertEqual(diff_me["narrowedAmbiguousTerms"], [])

        self.assertEqual(demo1.ambiguous_keys, frozenset())
        self.assertEqual(mvp1.ambiguous_keys, frozenset({"spring"}))
        self.assertEqual(eval1.ambiguous_keys, frozenset({"spring", "orm", "e2e"}))

        # Regression: compare_versions detects narrowing a base ambiguous term into a single target
        with tempfile.TemporaryDirectory(prefix="tg038-narrow-") as tmp:
            narrow_path = Path(tmp) / "narrow.json"
            narrow_path.write_text(
                json.dumps(
                    {
                        "taxonomyVersion": "narrow-1",
                        "entries": [
                            {
                                "canonicalSkillId": "00000000-0000-0000-0000-000000000001",
                                "displayName": "Spring Framework",
                                "aliases": ["spring framework", "spring"],
                            },
                            {
                                "canonicalSkillId": "00000000-0000-0000-0000-000000000002",
                                "displayName": "Spring Boot",
                                "aliases": ["springboot"],
                            },
                        ],
                    }
                ),
                encoding="utf-8",
            )
            diff_bad = compare_versions(mvp1, compile_taxonomy(narrow_path))
            self.assertFalse(diff_bad["nonDestructiveSuperset"])
            self.assertTrue(any(item["normalizedKey"] == "spring" for item in diff_bad["narrowedAmbiguousTerms"]))

    def test_tg007_normalization_unicode_punctuation_non_coercion_and_compatibility(self) -> None:
        eval1 = compile_taxonomy(EVAL1_PATH)

        # Technical punctuation & Unicode NBSP
        self.assertEqual(eval1.lookup("C++").display_name, "C++")
        self.assertEqual(eval1.lookup("C#").display_name, "C#")
        self.assertEqual(eval1.lookup("C").status, STATUS_UNMAPPED)
        self.assertEqual(eval1.lookup("Node.js").display_name, "Node.js")
        self.assertEqual(eval1.lookup("Next.js").display_name, "Next.js")
        self.assertEqual(eval1.lookup("CI/CD").display_name, "CI/CD")
        self.assertEqual(eval1.lookup(".NET").display_name, ".NET")
        self.assertEqual(eval1.lookup("Spring\u00a0Boot").display_name, "Spring Boot")

        # Non-coercion of distinct technologies (TG38-R1-H2)
        for distinct in ("Modular Monolith", "OpenSearch", "Protobuf", "OIDC", "Bash", "AngularJS"):
            res = eval1.lookup(distinct)
            self.assertEqual(res.status, STATUS_UNMAPPED, f"Must not coerce {distinct!r}")
            self.assertIsNone(res.canonical_skill_id)

        # NFC idempotence
        self.assertEqual(normalize_term("A\u0301"), normalize_term("\u00c1"))
        i_norm = normalize_term("\u0130")
        self.assertIsNotNone(i_norm)
        self.assertEqual(normalize_term(i_norm), i_norm)

        # Unsafe/oversized/non-string terms fail closed to UNMAPPED
        for bad in (None, 123, "", "   ", "Java\x00", "Java\u200b", "Java\u2588", "a" * 201):
            res = eval1.lookup(bad)
            self.assertEqual(res.status, STATUS_UNMAPPED)
            self.assertIsNone(res.canonical_skill_id)
            self.assertIsNone(res.display_name)

        # Ambiguous terms never carry a canonicalSkillId or displayName
        for amb in ("Spring", "ORM", "E2E"):
            res = eval1.lookup(amb)
            self.assertEqual(res.status, STATUS_AMBIGUOUS)
            self.assertIsNone(res.canonical_skill_id)
            self.assertIsNone(res.display_name)
            self.assertEqual(res.original_term, amb)

        # Strict Java SkillTaxonomyLookup.areCompatible parity (TG38-R1-M1)
        self.assertTrue(are_compatible("mvp-1", "mvp-1"))
        self.assertTrue(are_compatible("eval-1", "eval-1"))
        self.assertFalse(are_compatible("demo-1", "mvp-1"))
        self.assertFalse(are_compatible("mvp-1", "eval-1"))
        for unsafe_ver in ("", " ", " eval-1", "mvp\n1", "mvp-1\u200b", "mvp-1\ud800", "mvp-1\x00", "mvp-1\u2588", "v" * 65):
            self.assertFalse(are_compatible(unsafe_ver, unsafe_ver), f"Must reject unsafe version {unsafe_ver!r}")
        self.assertFalse(are_compatible(None, "eval-1"))

    def test_120_case_normalization_benchmark_progression_and_zero_false_mappings(self) -> None:
        report = run_versioned_benchmark()
        self.assertEqual(report["casesCount"], 120)

        ev_demo = report["evaluations"]["demo-1"]
        ev_mvp = report["evaluations"]["mvp-1"]
        ev_eval = report["evaluations"]["eval-1"]

        self.assertEqual(ev_demo["falseMappingCount"], 0)
        self.assertEqual(ev_mvp["falseMappingCount"], 0)
        self.assertEqual(ev_eval["falseMappingCount"], 0)

        self.assertLess(ev_demo["mappedCoverage"], ev_mvp["mappedCoverage"])
        self.assertLess(ev_mvp["mappedCoverage"], ev_eval["mappedCoverage"])
        self.assertEqual(ev_eval["mappedCoverage"], 1.0)
        self.assertEqual(ev_eval["exactAccuracy"], 1.0)
        self.assertEqual(ev_eval["exactMatches"], 120)
        self.assertEqual(ev_eval["mismatchCount"], 0)
        self.assertEqual(ev_eval["ambiguousPrecision"], 1.0)
        self.assertEqual(ev_eval["ambiguousRecall"], 1.0)

        # Reject duplicate taxonomyVersion inputs (TG38-R1-L1)
        with self.assertRaises(ValueError):
            run_versioned_benchmark(demo1_path=EVAL1_PATH, mvp1_path=MVP1_PATH, eval1_path=EVAL1_PATH)

    def test_cases_loader_and_atomic_output_security(self) -> None:
        with tempfile.TemporaryDirectory(prefix="tg038-sec-") as tmp:
            base = Path(tmp)

            # Strict schema validation in load_normalization_cases (TG38-R1-M2)
            bad_fixtures = {
                "dup.json": '{"fixtureVersion":"v1","fixtureVersion":"v2","cases":[]}',
                "null_id.json": '{"fixtureVersion":"v1","cases":[{"id":"1","category":"x","input":"Java","expectedStatus":"MAPPED","expectedSkillId":null}]}',
                "not_uuid.json": '{"fixtureVersion":"v1","cases":[{"id":"1","category":"x","input":"Java","expectedStatus":"MAPPED","expectedSkillId":"not-a-uuid"}]}',
                "upper_uuid.json": '{"fixtureVersion":"v1","cases":[{"id":"1","category":"x","input":"Java","expectedStatus":"MAPPED","expectedSkillId":"00000000-0000-0000-0000-00000000000A"}]}',
                "ctrl_ver.json": '{"fixtureVersion":"v1\\nINJECT","cases":[{"id":"1","category":"x","input":"Java","expectedStatus":"UNMAPPED","expectedSkillId":null}]}',
                "untrimmed_id.json": '{"fixtureVersion":"v1","cases":[{"id":" C1 ","category":"x","input":"Java","expectedStatus":"UNMAPPED","expectedSkillId":null}]}',
                "ctrl_cat.json": '{"fixtureVersion":"v1","cases":[{"id":"C1","category":"cat\\u200b1","input":"Java","expectedStatus":"UNMAPPED","expectedSkillId":null}]}',
            }
            for fname, body in bad_fixtures.items():
                p = base / fname
                p.write_text(body, encoding="utf-8")
                with self.assertRaises(ValueError, msg=f"Should reject fixture {fname}"):
                    load_normalization_cases(p)

            # Atomic report writer rejects extended/device prefixes, NUL, dirs, and repo tracked paths (TG38-R1-H1)
            report = run_versioned_benchmark()
            fake_repo = base / "fake_repo"
            (fake_repo / "backend").mkdir(parents=True)
            (fake_repo / "eval" / "out").mkdir(parents=True)
            for bad_out in (
                "",
                "   ",
                Path(""),
                Path("   "),
                base,
                fake_repo / "backend" / "r.json",
                fake_repo / "eval" / "r.json",
                fake_repo / "eval" / "out",
                r"\\?\\" + str(fake_repo / "backend" / "r.json"),
                "//?/" + str(fake_repo / "backend" / "r.json"),
                r"\\.\pipe\x",
                str(base / "bad\x00.json"),
            ):
                with self.assertRaises(ValueError, msg=f"Should reject output_path {bad_out!r}"):
                    write_json_report_atomic(report, bad_out, repo_root=fake_repo)

            # Valid file inside gitignored eval/out/ is allowed
            allowed_out = fake_repo / "eval" / "out" / "taxonomy-report.json"
            written_repo = write_json_report_atomic(report, allowed_out, repo_root=fake_repo)
            self.assertEqual(written_repo, allowed_out.resolve())

            # Symlink target & nonexistent/../symlink rejected (when OS permits symlinks)
            protected = base / "protected.txt"
            protected.write_text("keep", encoding="utf-8")
            sym_out = base / "sym.json"
            try:
                os.symlink(protected, sym_out)
            except OSError:
                pass
            else:
                with self.assertRaises(ValueError):
                    write_json_report_atomic(report, sym_out, repo_root=REPO_ROOT)
                with self.assertRaises(ValueError):
                    write_json_report_atomic(report, base / "nonexistent" / ".." / "sym.json", repo_root=REPO_ROOT)
                self.assertEqual(protected.read_text(encoding="utf-8"), "keep")

            # Valid external atomic write succeeds
            valid_out = base / "report.json"
            written = write_json_report_atomic(report, valid_out, repo_root=REPO_ROOT)
            self.assertEqual(written, valid_out.resolve())
            self.assertEqual(json.loads(valid_out.read_text(encoding="utf-8")), report)

    def test_cli_determinism_ascii_safety_and_error_handling(self) -> None:
        out_a = io.StringIO()
        out_b = io.StringIO()
        with redirect_stdout(out_a):
            rc_a = cli_main([])
        with redirect_stdout(out_b):
            rc_b = cli_main([])
        self.assertEqual(rc_a, 0)
        self.assertEqual(rc_b, 0)
        self.assertEqual(out_a.getvalue(), out_b.getvalue())
        # Verify ASCII-safe stdout serialization (prevents Windows cp1252 UnicodeEncodeError)
        out_a.getvalue().encode("ascii")

        err = io.StringIO()
        with redirect_stderr(err):
            rc_bad = cli_main(["--output-json", "   "])
        self.assertEqual(rc_bad, 2)
        self.assertIn("must not be empty", err.getvalue())

        ver, _, cases = load_normalization_cases(DEFAULT_CASES_PATH)
        self.assertEqual(ver, "tg-norm-cases-v1")
        self.assertEqual(len(cases), 120)


if __name__ == "__main__":
    unittest.main()
