"""Verify TG-038 versioned skill taxonomy (eval-1), AST security allowlist, determinism, and immutable baselines."""

import ast
import json
import os
from pathlib import Path
import subprocess
import sys


ROOT = Path(__file__).resolve().parents[4]
BASELINE = "154aafa657a8281edb04918c3dc749203563fbbe"
BACKEND = Path("backend")
FRONTEND = Path("frontend")
FIXTURES = Path("fixtures/synthetic")
MIGRATIONS = Path("backend/src/main/resources/db/migration")
ARCHIVE = Path("archive/phase1-baseline")
EVAL_DIR = Path("eval")
FROZEN = (
    "docs/architecture/ADRS.md",
    "docs/architecture/DATABASE-DESIGN.md",
    "docs/api/API-CONTRACT.md",
    "docs/architecture/AI-PIPELINE-DESIGN.md",
    "docs/security/SECURITY-PRIVACY-DESIGN.md",
    "docs/design/UI-UX-SPEC.md",
    "backend/src/main/java/com/talentgraph/ai/identity/RoutePolicy.java",
    "backend/src/main/java/com/talentgraph/ai/identity/IdentitySecurity.java",
    "backend/src/main/resources/application.yml",
    "backend/src/main/resources/taxonomy/demo-1.json",
    "backend/src/main/resources/taxonomy/mvp-1.json",
)
REQUIRED_ARTIFACTS = (
    "eval/taxonomy/__init__.py",
    "eval/taxonomy/assets/eval-1.json",
    "eval/taxonomy/fixtures/normalization_cases.json",
    "eval/taxonomy/normalizer.py",
    "eval/taxonomy/benchmark.py",
    "eval/taxonomy/cli.py",
    "eval/taxonomy/tests/__init__.py",
    "eval/taxonomy/tests/test_taxonomy.py",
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


def names(manifest: bytes) -> set[str]:
    return set(manifest.decode("utf-8").split("\0")) - {""}


def verify_bytes(path: str) -> None:
    artifact = ROOT / path
    require(artifact.is_file(), f"Missing accepted artifact: {ascii(path)}")
    require(
        artifact.read_bytes() == git_bytes("show", f"{BASELINE}:{path}"),
        f"Accepted artifact differs from TG-037: {ascii(path)}",
    )


def verify_tree(directory: Path, include_ignored: bool = False) -> set[str]:
    prefix = directory.as_posix()
    baseline = names(git_bytes("ls-tree", "-r", "-z", "--name-only", BASELINE, "--", prefix))
    if include_ignored:
        current = {path.relative_to(ROOT).as_posix() for path in (ROOT / directory).rglob("*") if path.is_file()}
    else:
        current = names(git_bytes("ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", prefix))
    require(current == baseline, f"Accepted file inventory differs from TG-037: {prefix}")
    for path in sorted(baseline):
        verify_bytes(path)
    return baseline


def verify_immutable_dir(directory: Path) -> None:
    prefix = directory.as_posix()
    baseline_files = names(git_bytes("ls-tree", "-r", "-z", "--name-only", BASELINE, "--", prefix))
    current_files = names(git_bytes("ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", prefix))
    require(current_files == baseline_files, f"Accepted {prefix} file inventory differs from TG-037")
    require(git_bytes("diff", BASELINE, "--", prefix) == b"", f"Accepted {prefix} contents differ from TG-037")


def verify_baseline() -> None:
    migrations = verify_tree(MIGRATIONS, include_ignored=True)
    versions = {Path(path).name.split("__", 1)[0] for path in migrations}
    require(
        len(migrations) == 8 and versions == {f"V{number}" for number in range(1, 9)},
        "Expected V1-V8 in the accepted TG-037 baseline",
    )
    verify_immutable_dir(BACKEND)
    verify_immutable_dir(FRONTEND)
    verify_immutable_dir(FIXTURES)
    require(len(verify_tree(ARCHIVE, include_ignored=True)) == 4, "Expected four Phase 1 archive files")
    for path in FROZEN:
        verify_bytes(path)


def verify_eval_ast() -> None:
    for rel in REQUIRED_ARTIFACTS:
        require((ROOT / rel).is_file(), f"Missing TG-038 artifact: {rel}")
    eval_py_files = sorted(
        p for p in (ROOT / EVAL_DIR).rglob("*.py")
        if p.relative_to(ROOT / EVAL_DIR).parts[0] != "out"
    )
    for path in eval_py_files:
        rel = path.relative_to(ROOT).as_posix()
        tree = ast.parse(path.read_text(encoding="utf-8"), filename=rel)
        for node in ast.walk(tree):
            if isinstance(node, ast.Import):
                for alias in node.names:
                    top = alias.name.split(".", 1)[0]
                    require(top in ALLOWED_TOP_IMPORTS, f"Disallowed import {alias.name!r} in {rel}")
            elif isinstance(node, ast.ImportFrom):
                if node.level == 0 and node.module:
                    top = node.module.split(".", 1)[0]
                    require(top in ALLOWED_TOP_IMPORTS, f"Disallowed from-import {node.module!r} in {rel}")
                    if top == "os":
                        for alias in node.names:
                            require(
                                alias.name != "*" and alias.name not in FORBIDDEN_OS_ATTRS,
                                f"Disallowed from os import {alias.name!r} in {rel}",
                            )
            elif isinstance(node, ast.Call):
                if isinstance(node.func, ast.Name):
                    require(
                        node.func.id not in (FORBIDDEN_CALL_NAMES | FORBIDDEN_OS_ATTRS),
                        f"Disallowed call {node.func.id}() in {rel}",
                    )
                elif isinstance(node.func, ast.Attribute):
                    is_re_compile = (
                        node.func.attr == "compile"
                        and isinstance(node.func.value, ast.Name)
                        and node.func.value.id == "re"
                    )
                    require(
                        node.func.attr not in FORBIDDEN_OS_ATTRS,
                        f"Disallowed OS process call .{node.func.attr}() in {rel}",
                    )
                    require(
                        is_re_compile or node.func.attr not in FORBIDDEN_CALL_NAMES,
                        f"Disallowed attribute call .{node.func.attr}() in {rel}",
                    )


def verify_tests_and_benchmark() -> None:
    env = dict(os.environ)
    env["PYTHONPATH"] = str(ROOT)
    subprocess.run(
        [sys.executable, "-B", "-m", "unittest", "discover", "-s", "eval/taxonomy/tests", "-p", "test_*.py"],
        cwd=ROOT,
        env=env,
        check=True,
    )
    out_a = subprocess.check_output([sys.executable, "-B", "-m", "eval.taxonomy.cli"], cwd=ROOT, env=env)
    out_b = subprocess.check_output([sys.executable, "-B", "-m", "eval.taxonomy.cli"], cwd=ROOT, env=env)
    require(out_a == out_b, "TG-038 CLI benchmark output is not byte-deterministic")
    report = json.loads(out_a.decode("utf-8"))
    eval1 = report["evaluations"]["eval-1"]
    require(eval1["skillCount"] == 80, "Expected 80 canonical skills in eval-1")
    require(eval1["exactAccuracy"] == 1.0, "Expected 100% accuracy on curated normalization cases for eval-1")
    require(eval1["falseMappingCount"] == 0, "Expected 0 false mappings on eval-1")
    require(report["upgradeCompatibility"]["mvp1_to_eval1"]["nonDestructiveSuperset"], "eval-1 must be non-destructive superset of mvp-1")


def main() -> None:
    Path(__file__).read_bytes().decode("ascii")
    upstream_tg037 = ROOT / "docs/coordination/tasks/TG-037/verify.py"
    subprocess.run([sys.executable, "-I", "-B", str(upstream_tg037)], cwd=ROOT, check=True)
    verify_baseline()
    verify_eval_ast()
    verify_tests_and_benchmark()
    print(
        "PASS TG-038: immutable backend/frontend/fixtures/demo-1/mvp-1, eval-1 (80 skills), "
        "AST allowlist, unit tests, and deterministic normalization benchmark"
    )


if __name__ == "__main__":
    main()
