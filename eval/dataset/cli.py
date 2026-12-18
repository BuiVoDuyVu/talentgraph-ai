"""Offline CLI entrypoint for TG-039 Labeled Evaluation Dataset Builder."""

from __future__ import annotations

import argparse
import json
import sys
import time

from eval.synthetic.cli import DEFAULT_TAXONOMY, REPO_ROOT
from . import DATASET_BUILDER_VERSION
from .builder import DATASET_PRESETS, DatasetBuildConfig, build_labeled_dataset


def _safe_stderr(message: str) -> None:
    safe = message.encode("ascii", "backslashreplace").decode("ascii")
    print(safe, file=sys.stderr)


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="python -B -m eval.dataset.cli",
        description="Build deterministic independently labeled search qrels and CV evaluation splits.",
    )
    parser.add_argument("--preset", choices=sorted(DATASET_PRESETS.keys()), default="small")
    parser.add_argument("--seed", type=int, default=20260601)
    parser.add_argument("--taxonomy", type=str, default=str(DEFAULT_TAXONOMY))
    parser.add_argument("--corpus-dir", type=str, default=None)
    parser.add_argument("--output-dir", type=str, required=True)
    parser.add_argument("--force", action="store_true", help="Overwrite outputs in a non-empty output dir.")
    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)

    if not args.output_dir or not args.output_dir.strip():
        _safe_stderr("Error: --output-dir must not be empty.")
        return 2
    if not args.taxonomy or not args.taxonomy.strip():
        _safe_stderr("Error: --taxonomy must not be empty.")
        return 2
    if args.corpus_dir is not None and not args.corpus_dir.strip():
        _safe_stderr("Error: --corpus-dir must not be empty when specified.")
        return 2

    config = DatasetBuildConfig(
        seed=args.seed,
        preset=args.preset,
        taxonomy_path=args.taxonomy,
        output_dir=args.output_dir,
        corpus_dir=args.corpus_dir,
        force=args.force,
        repo_root=REPO_ROOT,
    )

    try:
        started = time.perf_counter()
        manifest = build_labeled_dataset(config)
        elapsed_ms = round((time.perf_counter() - started) * 1000.0, 2)
    except (ValueError, OSError) as exc:
        _safe_stderr(f"Error: {exc}")
        return 2

    summary = {
        "auditAllPassed": manifest["audit"]["allPassed"],
        "builderVersion": DATASET_BUILDER_VERSION,
        "bundleSha256": manifest["bundleSha256"],
        "corpusBundleSha256": manifest["corpusBundleSha256"],
        "counts": manifest["counts"],
        "elapsedMs": elapsed_ms,
        "gradeCounts": manifest["gradeCounts"],
        "preset": manifest["preset"],
        "seed": manifest["seed"],
        "taxonomyVersion": manifest["taxonomyVersion"],
    }
    print(json.dumps(summary, ensure_ascii=True, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
