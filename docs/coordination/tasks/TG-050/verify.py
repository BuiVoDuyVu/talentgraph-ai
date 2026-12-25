"""TG-050 reduced-scope local benchmark governance verifier."""
from hashlib import sha256
from importlib.util import module_from_spec, spec_from_file_location
from pathlib import Path
import subprocess
import sys
from types import ModuleType

ROOT = Path(__file__).resolve().parents[4]
PREVIOUS = "docs/coordination/tasks/TG-048/verify.py"
REVIEWED = "e669f0b8d79d02478f242d831cef10d7f251b95de5fff827107acad06e2969fa"


def require(ok: bool, reason: str) -> None:
    if not ok:
        raise ValueError(reason)


def load_tg048() -> ModuleType:
    path = ROOT / PREVIOUS
    require(path.resolve() == path and sha256(path.read_bytes()).hexdigest() == REVIEWED, "TG-048 changed")
    spec = spec_from_file_location("tg048", path)
    if not spec or not spec.loader:
        raise ImportError("Cannot load TG-048")
    module = module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def verify_tg050() -> None:
    runner = (ROOT / "scripts/benchmark/run_local_benchmark.py").read_text(encoding="utf-8")
    k6_script = (ROOT / "scripts/benchmark/tg050_load_test.js").read_text(encoding="utf-8")
    report = (ROOT / "docs/performance/TG-050-LOCAL-BENCHMARK.md").read_text(encoding="utf-8")

    for token in (
        "VACUUM ANALYZE public.",
        '"AI_PROVIDER_MODE": "mock"',
        '"AI_PAID_DISPATCH_ENABLED": "false"',
        '"AI_LIFETIME_CAP_USD": "20.000000"',
        "embedding_vec_hnsw_1536",
        "cost_entry",
    ):
        require(token in runner, f"Missing TG-050 runner guard: {token}")

    for flow in (
        "hybrid_page1_cached",
        "pipeline_screening_summary",
        "semantic_page1_hnsw",
        "hybrid_page1_uncached",
        "semantic_page2_exact",
        "tg_http_429",
        "tg_http_5xx",
    ):
        require(flow in k6_script, f"Missing TG-050 k6 flow/metric: {flow}")

    for marker in (
        "local workstation benchmarks",
        "VACUUM ANALYZE",
        "USD 0.00",
        "semantic_page1_hnsw",
        "semantic_page2_exact",
        "pipeline_screening_summary",
    ):
        require(marker in report, f"Missing TG-050 report evidence: {marker}")


def main() -> None:
    Path(__file__).read_bytes().decode("ascii")
    tg048 = load_tg048()
    tg048.verify_baseline()
    tg048.tg046.verify_dag()
    tg048.tg046.verify_settings()
    tg048.tg046.verify_cache()
    tg048.tg047.old.verify_relay()
    tg048.tg046.verify_ci()
    tg048.tg047.tg046h.verify_hardening()
    tg048.tg047.verify_v10_and_queries()
    tg048.verify_identity()
    tg048.verify_controls()
    verify_tg050()
    subprocess.run([sys.executable, "-I", "-B", "docs/change-requests/verify_cr002.py"], cwd=ROOT, check=True)
    print("PASS TG-050: TG-048 baselines preserved plus local k6 benchmark harness, VACUUM ANALYZE, separated flows, and USD 0.00 mock report")


if __name__ == "__main__":
    main()
