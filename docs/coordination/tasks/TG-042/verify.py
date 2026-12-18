"""Verify TG-042 calibration isolation, immutable baselines and reproducibility."""

import ast
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
from typing import Any


ROOT = Path(__file__).resolve().parents[4]
BASELINE = "803833a25dc6d3c834662ac96141a4a9356d8d96"
ARCHIVE = Path("archive/phase1-baseline")
MIGRATIONS = Path("backend/src/main/resources/db/migration")
BASELINE_WEIGHTS = [45, 30, 20, 5]
EXACT_FILES = (
    "docs/api/API-CONTRACT.md",
    "docs/architecture/ADRS.md",
    "docs/architecture/AI-PIPELINE-DESIGN.md",
    "docs/architecture/DATABASE-DESIGN.md",
    "docs/design/UI-UX-SPEC.md",
    "docs/security/SECURITY-PRIVACY-DESIGN.md",
    "backend/src/main/java/com/talentgraph/ai/discovery/MatchingEngine.java",
    "backend/src/main/java/com/talentgraph/ai/identity/IdentitySecurity.java",
    "backend/src/main/java/com/talentgraph/ai/identity/RoutePolicy.java",
    "backend/src/main/resources/application.yml",
    "backend/src/main/resources/taxonomy/demo-1.json",
    "backend/src/main/resources/taxonomy/mvp-1.json",
)
REQUIRED_ARTIFACTS = (
    "eval/calibration/__init__.py",
    "eval/calibration/calibrator.py",
    "eval/calibration/fairness.py",
    "eval/calibration/cli.py",
    "eval/calibration/tests/__init__.py",
    "eval/calibration/tests/test_calibration.py",
)
ALLOWED_TOP_IMPORTS = frozenset(
    {
        "__future__",
        "argparse",
        "collections",
        "contextlib",
        "dataclasses",
        "eval",
        "hashlib",
        "io",
        "json",
        "math",
        "os",
        "pathlib",
        "random",
        "re",
        "struct",
        "sys",
        "tempfile",
        "time",
        "types",
        "typing",
        "unicodedata",
        "unittest",
        "uuid",
        "warnings",
    }
)
FORBIDDEN_CALL_NAMES = frozenset({"eval", "exec", "compile", "__import__", "breakpoint"})
FORBIDDEN_OS_ATTRS = frozenset(
    {
        "system",
        "popen",
        "execl",
        "execle",
        "execlp",
        "execlpe",
        "execv",
        "execve",
        "execvp",
        "execvpe",
        "spawnl",
        "spawnle",
        "spawnlp",
        "spawnlpe",
        "spawnv",
        "spawnve",
        "spawnvp",
        "spawnvpe",
    }
)


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def git_bytes(*args: str) -> bytes:
    return subprocess.check_output(["git", *args], cwd=ROOT)


def git_paths(*args: str) -> set[str]:
    return set(git_bytes(*args).decode("utf-8").split("\0")) - {""}


def baseline_paths(path: str) -> set[str]:
    return git_paths("ls-tree", "-r", "-z", "--name-only", BASELINE, "--", path)


def verify_exact_file(path: str) -> None:
    local = ROOT / path
    require(local.is_file() and not local.is_symlink(), f"Missing or linked baseline file: {ascii(path)}")
    require(local.read_bytes() == git_bytes("show", f"{BASELINE}:{path}"), f"Baseline differs: {ascii(path)}")


def verify_tree_inventory(path: str) -> None:
    current = git_paths("ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", path)
    require(current == baseline_paths(path), f"Accepted file inventory differs: {path}")
    require(git_bytes("diff", "--no-ext-diff", BASELINE, "--", path) == b"", f"Accepted tree differs: {path}")


def verify_exact_tree(path: Path) -> set[str]:
    baseline = baseline_paths(path.as_posix())
    actual = {
        file.relative_to(ROOT).as_posix()
        for file in (ROOT / path).rglob("*")
        if file.is_file() or file.is_symlink()
    }
    require(actual == baseline, f"Accepted file inventory differs: {path.as_posix()}")
    for entry in sorted(baseline):
        verify_exact_file(entry)
    return baseline


def verify_baseline() -> None:
    for directory in ("backend", "frontend", "fixtures/synthetic"):
        verify_tree_inventory(directory)
    migrations = verify_exact_tree(MIGRATIONS)
    versions = {Path(path).name.split("__", 1)[0] for path in migrations}
    require(len(migrations) == 8 and versions == {f"V{i}" for i in range(1, 9)}, "Expected V1-V8")
    require(len(verify_exact_tree(ARCHIVE)) == 4, "Expected four Phase 1 archive artifacts")
    for path in EXACT_FILES:
        verify_exact_file(path)


def verify_import(node: ast.Import | ast.ImportFrom, path: str) -> None:
    if isinstance(node, ast.Import):
        modules = [alias.name for alias in node.names]
    elif node.level == 0 and node.module:
        modules = [node.module]
        if node.module.split(".", 1)[0] == "os":
            for alias in node.names:
                require(
                    alias.name != "*" and alias.name not in FORBIDDEN_OS_ATTRS,
                    f"Disallowed os import {ascii(alias.name)} in {ascii(path)}",
                )
    else:
        return
    for module in modules:
        require(
            module.split(".", 1)[0] in ALLOWED_TOP_IMPORTS,
            f"Disallowed import {ascii(module)} in {ascii(path)}",
        )


def is_re_compile(node: ast.Attribute) -> bool:
    return node.attr == "compile" and isinstance(node.value, ast.Name) and node.value.id == "re"


def verify_eval_ast() -> None:
    for rel in REQUIRED_ARTIFACTS:
        path = ROOT / rel
        require(path.is_file() and not path.is_symlink(), f"Missing TG-042 artifact: {rel}")
    for path in sorted((ROOT / "eval").rglob("*.py")):
        relative = path.relative_to(ROOT).as_posix()
        require(not path.is_symlink(), f"Linked Python source in eval: {ascii(relative)}")
        tree = ast.parse(path.read_text(encoding="utf-8"), filename=relative)
        for node in ast.walk(tree):
            verify_node(node, relative)


def verify_node(node: ast.AST, path: str) -> None:
    if isinstance(node, (ast.Import, ast.ImportFrom)):
        verify_import(node, path)
    elif isinstance(node, ast.Attribute):
        require(node.attr not in FORBIDDEN_OS_ATTRS, f"Disallowed OS attribute in {ascii(path)}")
    elif isinstance(node, ast.Name):
        require(
            node.id not in FORBIDDEN_CALL_NAMES | FORBIDDEN_OS_ATTRS,
            f"Disallowed name {ascii(node.id)} in {ascii(path)}",
        )
    elif isinstance(node, ast.Call) and isinstance(node.func, ast.Attribute):
        require(
            is_re_compile(node.func) or node.func.attr not in FORBIDDEN_CALL_NAMES,
            f"Disallowed call {ascii(node.func.attr)} in {ascii(path)}",
        )


def run_cli(target: Path, env: dict[str, str]) -> bytes:
    result = subprocess.run(
        [
            sys.executable, "-B", "-m", "eval.calibration.cli",
            "--preset", "small", "--seed", "20260601", "--step", "10",
            "--output-json", str(target),
        ],
        cwd=ROOT,
        env=env,
        check=True,
        capture_output=True,
    )
    result.stdout.decode("ascii")
    require(result.stderr == b"", "Unexpected stderr from the small calibration CLI")
    return target.read_bytes()


def reject_json_constant(value: str) -> Any:
    raise ValueError(f"Non-finite calibration report JSON constant: {ascii(value)}")


def verify_report(raw: bytes) -> None:
    report = json.loads(raw, parse_constant=reject_json_constant)
    spend = report.get("actualRuntimeSpendUsd")
    require(type(spend) in (int, float) and spend == 0.0, "Expected numeric USD 0.00 actual spend")
    require(report.get("offlineEvaluationOnly") is True, "Expected offline evaluation")
    calibration = report["calibration"]
    held_out = report["heldOut"]
    require(calibration["split"] == "calibration" and calibration["queryCount"] == 16, "Wrong calibration split")
    require(calibration["heldOutUsed"] is False, "Weight selection used held-out data")
    require(calibration["candidateCount"] == 276, "Incomplete default grid including baseline")
    require(held_out["split"] == "held_out" and held_out["queryCount"] == 32, "Wrong held-out split")
    require(held_out["evaluatedConfigurations"] == 2, "Expected one baseline and one calibrated evaluation")
    selected = calibration["selectedWeights"]
    require(held_out["baseline"]["weights"] == BASELINE_WEIGHTS, "Incorrect held-out baseline weights")
    require(held_out["calibrated"]["weights"] == selected, "Held-out result used different calibrated weights")
    require(
        isinstance(selected, list) and len(selected) == 4 and all(type(weight) is int and weight >= 0 for weight in selected),
        "Invalid calibrated weights",
    )
    require(sum(selected) == 100 and sum(selected[:2]) > 0, "Calibrated weights violate simplex constraints")


def verify_tests_and_determinism() -> None:
    env = dict(os.environ)
    env.update(PYTHONPATH=str(ROOT), AI_PROVIDER_MODE="mock", AI_PAID_DISPATCH_ENABLED="false", OPENAI_API_KEY="")
    subprocess.run(
        [sys.executable, "-B", "-m", "unittest", "discover", "-s", "eval/calibration/tests", "-p", "test_calibration.py"],
        cwd=ROOT,
        env=env,
        check=True,
    )
    with tempfile.TemporaryDirectory(prefix="tg042-verify-") as directory:
        first = run_cli(Path(directory) / "a.json", env)
        second = run_cli(Path(directory) / "b.json", env)
    require(first == second, "TG-042 JSON differs between identical small runs")
    verify_report(first)


def main() -> None:
    Path(__file__).read_bytes().decode("ascii")
    verify_baseline()
    verify_eval_ast()
    upstream = ROOT / "docs/coordination/tasks/TG-041/verify.py"
    subprocess.run([sys.executable, "-I", "-B", str(upstream)], cwd=ROOT, check=True)
    verify_tests_and_determinism()
    print("PASS TG-042: immutable baselines, AST allowlist, calibration isolation, and deterministic small reports")


if __name__ == "__main__":
    main()
