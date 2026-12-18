"""Verify TG-039 labeled evaluation dataset builder, AST allowlist, determinism, and immutable baselines."""

import ast
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile


ROOT = Path(__file__).resolve().parents[4]
BASELINE = "8afd35a6dc00fb2067a46538418ad1e62c5dee7c"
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
    "eval/dataset/__init__.py",
    "eval/dataset/queries.py",
    "eval/dataset/builder.py",
    "eval/dataset/cli.py",
    "eval/dataset/tests/__init__.py",
    "eval/dataset/tests/test_dataset.py",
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
        f"Accepted artifact differs from TG-038: {ascii(path)}",
    )


def verify_tree(directory: Path, include_ignored: bool = False) -> set[str]:
    prefix = directory.as_posix()
    baseline = names(git_bytes("ls-tree", "-r", "-z", "--name-only", BASELINE, "--", prefix))
    if include_ignored:
        current = {path.relative_to(ROOT).as_posix() for path in (ROOT / directory).rglob("*") if path.is_file()}
    else:
        current = names(git_bytes("ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", prefix))
    require(current == baseline, f"Accepted file inventory differs from TG-038: {prefix}")
    for path in sorted(baseline):
        verify_bytes(path)
    return baseline


def verify_immutable_dir(directory: Path) -> None:
    prefix = directory.as_posix()
    baseline_files = names(git_bytes("ls-tree", "-r", "-z", "--name-only", BASELINE, "--", prefix))
    current_files = names(git_bytes("ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", prefix))
    require(current_files == baseline_files, f"Accepted {prefix} file inventory differs from TG-038")
    require(git_bytes("diff", BASELINE, "--", prefix) == b"", f"Accepted {prefix} contents differ from TG-038")


def verify_baseline() -> None:
    migrations = verify_tree(MIGRATIONS, include_ignored=True)
    versions = {Path(path).name.split("__", 1)[0] for path in migrations}
    require(
        len(migrations) == 8 and versions == {f"V{number}" for number in range(1, 9)},
        "Expected V1-V8 in the accepted TG-038 baseline",
    )
    verify_immutable_dir(BACKEND)
    verify_immutable_dir(FRONTEND)
    verify_immutable_dir(FIXTURES)
    require(len(verify_tree(ARCHIVE, include_ignored=True)) == 4, "Expected four Phase 1 archive files")
    for path in FROZEN:
        verify_bytes(path)


def verify_eval_ast() -> None:
    for rel in REQUIRED_ARTIFACTS:
        require((ROOT / rel).is_file(), f"Missing TG-039 artifact: {rel}")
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


def verify_tests_and_determinism() -> None:
    env = dict(os.environ)
    env["PYTHONPATH"] = str(ROOT)
    subprocess.run(
        [sys.executable, "-B", "-m", "unittest", "discover", "-s", "eval/dataset/tests", "-p", "test_*.py"],
        cwd=ROOT,
        env=env,
        check=True,
    )
    with tempfile.TemporaryDirectory(prefix="tg039-verify-") as tmp:
        out_a = Path(tmp) / "a"
        out_b = Path(tmp) / "b"
        for out_dir in (out_a, out_b):
            subprocess.run(
                [
                    sys.executable,
                    "-B",
                    "-m",
                    "eval.dataset.cli",
                    "--preset",
                    "small",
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
        require(raw_a == raw_b, "TG-039 manifest.json bytes differ across identical runs")
        man = json.loads(raw_a.decode("utf-8"))
        require(man["audit"]["allPassed"] is True, "TG-039 leakage/quality audit did not pass")
        require(man["counts"]["queries"] == 48, "Expected 48 curated evaluation queries")
        bh = hashlib.sha256()
        for entry in sorted(man["files"], key=lambda item: item["path"]):
            raw_file_a = (out_a / entry["path"]).read_bytes()
            raw_file_b = (out_b / entry["path"]).read_bytes()
            require(raw_file_a == raw_file_b, f"File bytes differ across identical runs: {entry['path']}")
            require(len(raw_file_a) == entry["bytes"], f"Byte-length mismatch on {entry['path']}")
            actual_sha = hashlib.sha256(raw_file_a).hexdigest()
            require(actual_sha == entry["sha256"], f"SHA-256 mismatch on {entry['path']}")
            bh.update(f"{entry['path']}\0{entry['sha256']}\0{entry['records']}\n".encode("utf-8"))
        require(bh.hexdigest() == man["bundleSha256"], "TG-039 bundleSha256 recomputation mismatch")


def main() -> None:
    Path(__file__).read_bytes().decode("ascii")
    upstream_tg038 = ROOT / "docs/coordination/tasks/TG-038/verify.py"
    subprocess.run([sys.executable, "-I", "-B", str(upstream_tg038)], cwd=ROOT, check=True)
    verify_baseline()
    verify_eval_ast()
    verify_tests_and_determinism()
    print(
        "PASS TG-039: immutable baselines, AST allowlist, unit tests, "
        "zero-leakage audit, and deterministic labeled evaluation dataset verification"
    )


if __name__ == "__main__":
    main()
