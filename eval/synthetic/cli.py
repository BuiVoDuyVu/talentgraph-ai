"""Offline CLI entrypoint for the TG-037 Reproducible Synthetic Data Generator."""

from __future__ import annotations

import argparse
import json
from pathlib import Path
import sys
import time
from typing import Final

from . import GENERATOR_VERSION
from .generator import GeneratorConfig, generate_dataset

REPO_ROOT: Final[Path] = Path(__file__).resolve().parents[2]
DEFAULT_TAXONOMY: Final[Path] = REPO_ROOT / "backend" / "src" / "main" / "resources" / "taxonomy" / "mvp-1.json"

PRESETS: Final[dict[str, tuple[int, int, int]]] = {
    "smoke": (100, 20, 2),
    "small": (1_000, 100, 6),
    "full": (10_000, 1_000, 20),
}


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="python -B -m eval.synthetic.cli",
        description="Generate deterministic synthetic evaluation datasets for TalentGraph AI.",
    )
    parser.add_argument("--preset", choices=sorted(PRESETS.keys()), default="full")
    parser.add_argument("--seed", type=int, default=20260601)
    parser.add_argument("--profiles", type=int, default=None)
    parser.add_argument("--jobs", type=int, default=None)
    parser.add_argument("--cv-per-category", type=int, default=None)
    parser.add_argument("--taxonomy", type=str, default=str(DEFAULT_TAXONOMY))
    parser.add_argument("--output-dir", type=str, required=True)
    parser.add_argument("--force", action="store_true", help="Overwrite outputs in a non-empty output dir.")
    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)

    if not args.output_dir or not args.output_dir.strip():
        print("Error: --output-dir must not be empty.", file=sys.stderr)
        return 2
    if not args.taxonomy or not args.taxonomy.strip():
        print("Error: --taxonomy must not be empty.", file=sys.stderr)
        return 2

    default_profiles, default_jobs, default_cv = PRESETS[args.preset]
    config = GeneratorConfig(
        seed=args.seed,
        profiles=default_profiles if args.profiles is None else args.profiles,
        jobs=default_jobs if args.jobs is None else args.jobs,
        cv_samples_per_category=default_cv if args.cv_per_category is None else args.cv_per_category,
        taxonomy_path=Path(args.taxonomy),
        output_dir=Path(args.output_dir),
        force=args.force,
        repo_root=REPO_ROOT,
    )

    try:
        started = time.perf_counter()
        manifest = generate_dataset(config)
        elapsed_ms = round((time.perf_counter() - started) * 1000.0, 2)
    except (ValueError, OSError) as exc:
        print(f"Error: {exc}", file=sys.stderr)
        return 2

    summary = {
        "bundleSha256": manifest["bundleSha256"],
        "counts": manifest["counts"],
        "elapsedMs": elapsed_ms,
        "generatorVersion": GENERATOR_VERSION,
        "seed": manifest["seed"],
        "taxonomyVersion": manifest["taxonomyVersion"],
    }
    print(json.dumps(summary, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
