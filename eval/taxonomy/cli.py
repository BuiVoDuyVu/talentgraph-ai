"""Offline CLI entrypoint for TG-038 Versioned Skill Taxonomy Normalization Evidence."""

from __future__ import annotations

import argparse
import json
from pathlib import Path
import sys

from .benchmark import (
    DEFAULT_CASES_PATH,
    DEMO1_PATH,
    EVAL1_PATH,
    MVP1_PATH,
    REPO_ROOT,
    run_versioned_benchmark,
    write_json_report_atomic,
)


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="python -B -m eval.taxonomy.cli",
        description="Evaluate versioned skill taxonomies (demo-1, mvp-1, eval-1) deterministically.",
    )
    parser.add_argument("--demo1", type=str, default=str(DEMO1_PATH))
    parser.add_argument("--mvp1", type=str, default=str(MVP1_PATH))
    parser.add_argument("--eval1", type=str, default=str(EVAL1_PATH))
    parser.add_argument("--cases", type=str, default=str(DEFAULT_CASES_PATH))
    parser.add_argument("--output-json", type=str, default=None)
    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    for flag, val in (
        ("--demo1", args.demo1),
        ("--mvp1", args.mvp1),
        ("--eval1", args.eval1),
        ("--cases", args.cases),
    ):
        if not val or not val.strip():
            print(f"Error: {flag} must not be empty.", file=sys.stderr)
            return 2

    try:
        report = run_versioned_benchmark(
            demo1_path=Path(args.demo1),
            mvp1_path=Path(args.mvp1),
            eval1_path=Path(args.eval1),
            cases_path=Path(args.cases),
        )
        if args.output_json is not None:
            if not args.output_json.strip():
                raise ValueError("--output-json must not be empty")
            write_json_report_atomic(report, args.output_json, repo_root=REPO_ROOT)
    except (ValueError, OSError) as exc:
        print(f"Error: {exc}", file=sys.stderr)
        return 2

    print(json.dumps(report, ensure_ascii=True, indent=2, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
