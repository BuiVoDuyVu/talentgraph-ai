"""Verify TG-037 synthetic data generator, AST security allowlist, determinism, and immutable boundaries."""

import ast
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile


ROOT = Path(__file__).resolve().parents[4]
BASELINE = "a689cc15eead751bc1eb74ccfaeb2828a9fcecb2"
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
)
REQUIRED_ARTIFACTS = (
    "eval/__init__.py",
    "eval/synthetic/__init__.py",
    "eval/synthetic/taxonomy.py",
    "eval/synthetic/hygiene.py",
    "eval/synthetic/generator.py",
    "eval/synthetic/cli.py",
    "eval/synthetic/tests/__init__.py",
    "eval/synthetic/tests/test_generator.py",
)

# Strict stdlib-only import allowlist for offline eval/ code (blocks network, pickle, subprocess, importlib, ctypes, etc.).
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
        f"Accepted artifact differs from TG-036: {ascii(path)}",
    )


def verify_tree(directory: Path, include_ignored: bool = False) -> set[str]:
    prefix = directory.as_posix()
    baseline = names(git_bytes("ls-tree", "-r", "-z", "--name-only", BASELINE, "--", prefix))
    if include_ignored:
        current = {path.relative_to(ROOT).as_posix() for path in (ROOT / directory).rglob("*") if path.is_file()}
    else:
        current = names(git_bytes("ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", prefix))
    require(current == baseline, f"Accepted file inventory differs from TG-036: {prefix}")
    for path in sorted(baseline):
        verify_bytes(path)
    return baseline


def verify_immutable_dir(directory: Path) -> None:
    prefix = directory.as_posix()
    baseline_files = names(git_bytes("ls-tree", "-r", "-z", "--name-only", BASELINE, "--", prefix))
    current_files = names(git_bytes("ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", prefix))
    require(current_files == baseline_files, f"Accepted {prefix} file inventory differs from TG-036")
    require(git_bytes("diff", BASELINE, "--", prefix) == b"", f"Accepted {prefix} contents differ from TG-036")


def verify_baseline() -> None:
    migrations = verify_tree(MIGRATIONS, include_ignored=True)
    versions = {Path(path).name.split("__", 1)[0] for path in migrations}
    require(
        len(migrations) == 8 and versions == {f"V{number}" for number in range(1, 9)},
        "Expected V1-V8 in the accepted TG-036 baseline",
    )
    verify_immutable_dir(BACKEND)
    verify_immutable_dir(FRONTEND)
    verify_immutable_dir(FIXTURES)
    require(len(verify_tree(ARCHIVE, include_ignored=True)) == 4, "Expected four Phase 1 archive files")
    for path in FROZEN:
        verify_bytes(path)


def verify_eval_ast() -> None:
    for rel in REQUIRED_ARTIFACTS:
        require((ROOT / rel).is_file(), f"Missing TG-037 artifact: {rel}")
    eval_py_files = sorted(
        p for p in (ROOT / EVAL_DIR).rglob("*.py")
        if p.relative_to(ROOT / EVAL_DIR).parts[0] != "out"
    )
    require(len(eval_py_files) >= len(REQUIRED_ARTIFACTS), "Missing Python files under eval/")
    for path in eval_py_files:
        rel = path.relative_to(ROOT).as_posix()
        source = path.read_text(encoding="utf-8")
        tree = ast.parse(source, filename=rel)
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


def verify_manifest_on_disk(out_dir: Path, manifest: dict) -> None:
    files = manifest.get("files", [])
    require(len(files) == 5, "Expected 5 JSONL file entries in manifest")
    for entry in files:
        target = out_dir / entry["path"]
        require(target.is_file(), f"Missing generated file: {entry['path']}")
        raw = target.read_bytes()
        require(len(raw) == entry["bytes"], f"Byte-length mismatch for {entry['path']}")
        actual_sha = hashlib.sha256(raw).hexdigest()
        require(actual_sha == entry["sha256"], f"SHA-256 mismatch for {entry['path']}")
        line_count = raw.count(b"\n")
        require(line_count == entry["records"], f"Record count mismatch for {entry['path']}")


def verify_tests_and_determinism() -> None:
    env = dict(os.environ)
    env["PYTHONPATH"] = str(ROOT)
    subprocess.run(
        [sys.executable, "-B", "-m", "unittest", "discover", "-s", "eval/synthetic/tests", "-p", "test_*.py"],
        cwd=ROOT,
        env=env,
        check=True,
    )
    with tempfile.TemporaryDirectory(prefix="tg037-verify-") as tmp:
        out_a = Path(tmp) / "run_a"
        out_b = Path(tmp) / "run_b"
        for out_dir in (out_a, out_b):
            subprocess.run(
                [
                    sys.executable,
                    "-B",
                    "-m",
                    "eval.synthetic.cli",
                    "--preset",
                    "smoke",
                    "--seed",
                    "20260601",
                    "--output-dir",
                    str(out_dir),
                ],
                cwd=ROOT,
                env=env,
                check=True,
                stdout=subprocess.DEVNULL,
            )
        raw_a = (out_a / "manifest.json").read_bytes()
        raw_b = (out_b / "manifest.json").read_bytes()
        require(raw_a == raw_b, "manifest.json bytes differ across identical runs")
        manifest_a = json.loads(raw_a.decode("utf-8"))
        manifest_b = json.loads(raw_b.decode("utf-8"))
        require(manifest_a == manifest_b, "Parsed manifest objects differ across identical runs")
        require(manifest_a["counts"]["cvCategories"] == 15, "Expected 15 FR-33 CV screening categories")
        verify_manifest_on_disk(out_a, manifest_a)
        verify_manifest_on_disk(out_b, manifest_b)


def main() -> None:
    Path(__file__).read_bytes().decode("ascii")
    upstream_tg036 = ROOT / "docs/coordination/tasks/TG-036/verify.py"
    subprocess.run([sys.executable, "-I", "-B", str(upstream_tg036)], cwd=ROOT, check=True)
    upstream_cr002 = ROOT / "docs/change-requests/verify_cr002.py"
    subprocess.run([sys.executable, "-I", "-B", str(upstream_cr002)], cwd=ROOT, check=True)
    verify_baseline()
    verify_eval_ast()
    verify_tests_and_determinism()
    print(
        "PASS TG-037: immutable backend/frontend/fixtures/baselines, AST allowlist, "
        "unit tests, and full on-disk deterministic generator verification"
    )


if __name__ == "__main__":
    main()
