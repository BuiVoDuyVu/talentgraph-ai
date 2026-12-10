"""Verify TG-029 ledger artifacts, immutable migrations and read-only admin routes."""

from collections.abc import Iterator
from pathlib import Path
import re
import subprocess
import sys


ROOT = Path(__file__).resolve().parents[4]
BASELINE = "61b0f60"
MIGRATIONS = Path("backend/src/main/resources/db/migration")
JAVA = Path("backend/src/main/java/com/talentgraph/ai")
ADMIN = JAVA / "administration/AdministrationController.java"
POLICY = JAVA / "identity/RoutePolicy.java"
ADMIN_PREFIX = "/api/v1/admin"
USAGE_ROUTES = {("GET", "/ai-usage"), ("GET", "/ai-usage/entries")}
ADMIN_CONTROLLER_ROUTES = USAGE_ROUTES | {
    ("GET", "/audit-events"),
    ("GET", "/moderation/accounts"),
    ("GET", "/moderation/companies"),
    ("GET", "/moderation/jobs"),
    ("GET", "/screening/review-queue"),
    ("GET", "/screening/summary"),
    ("PATCH", "/accounts/{accountId}"),
    ("PATCH", "/companies/{companyId}"),
    ("POST", "/jobs/{jobId}/clearance"),
    ("POST", "/jobs/{jobId}/suppression"),
    ("POST", "/screening/{resumeId}/decision"),
}
ADMIN_POLICY_ROUTES = ADMIN_CONTROLLER_ROUTES | {
    ("GET", "/cleanups"),
    ("GET", "/processing-jobs"),
}
USAGE_ROUTE = re.compile(
    r"usage|budget|paid|dispatch|execution|cost[-_]?entr|envelope|ledger|reconcil|overage|settl|billing", re.I
)
JAVA_LEXEME = re.compile(
    r'(?P<text>"""(?:\\.|(?!""")[^\\])*""")'
    r"""|(?P<string>"(?:\\[^\r\n]|[^"\\\r\n])*")|(?P<char>'(?:\\[^\r\n]|[^'\\\r\n])*')"""
    r"|(?P<comment>/\*.*?\*/|//[^\r\n]*)",
    re.S,
)
JAVA_ANNOTATION = re.compile(r"@\s*(?:[\w$]+\s*\.\s*)*(?P<name>[\w$]+)")
JAVA_MODULE_REFERENCE = re.compile(r"\bcom\s*\.\s*talentgraph\s*\.\s*ai\s*\.\s*(\w+)\s*\.")
ROUTE_LITERAL = r'"/[A-Za-z0-9_/{}-]+"'
CONTROLLER_ARGUMENT = re.compile(
    rf'\s*\(\s*(?:(?P<path>{ROUTE_LITERAL})'
    rf'|path\s*=\s*(?P<body_path>{ROUTE_LITERAL})\s*,\s*consumes\s*=\s*"application/json")\s*\)'
)
CONTROLLER_METHODS = {"GetMapping": "GET", "PatchMapping": "PATCH", "PostMapping": "POST"}
POLICY_REGISTRATION = re.compile(
    rf'\s*add\s*\(\s*"(?P<method>[A-Z]+)"\s*,\s*Guard\s*\.\s*(?P<guard>\w+)\s*,'
    rf'\s*(?P<paths>{ROUTE_LITERAL}(?:\s*,\s*{ROUTE_LITERAL})*)\s*\)\s*'
)


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def git_bytes(*arguments: str) -> bytes:
    return subprocess.check_output(["git", *arguments], cwd=ROOT)


def verify_migrations() -> None:
    baseline = git_bytes("ls-tree", "-r", "--name-only", BASELINE, "--", MIGRATIONS.as_posix())
    files = set(baseline.decode("ascii").splitlines())
    expected_versions = {f"V{version}" for version in range(1, 9)}
    versions = {Path(name).name.split("__", 1)[0] for name in files}
    require(len(files) == 8 and versions == expected_versions, "Expected immutable V1-V8 baseline")
    current = {path.relative_to(ROOT).as_posix() for path in (ROOT / MIGRATIONS).rglob("*") if path.is_file()}
    require(current == files, "TG-029 must preserve the V1-V8 migration inventory")
    for name in sorted(files):
        require((ROOT / name).read_bytes() == git_bytes("show", f"{BASELINE}:{name}"),
                f"Migration differs from accepted baseline: {name}")


def blank(value: str) -> str:
    return re.sub(r"[^\r\n]", " ", value)


def strip_java_comments(body: str) -> str:
    return JAVA_LEXEME.sub(
        lambda token: blank(token[0]) if token.lastgroup == "comment" else token[0], body
    )


def source(path: Path) -> str:
    return strip_java_comments((ROOT / path).read_text(encoding="utf-8"))


def java_code(body: str) -> str:
    return JAVA_LEXEME.sub(lambda token: blank(token[0]), body)


def annotations(code: str) -> Iterator[re.Match[str]]:
    return JAVA_ANNOTATION.finditer(code)


def verify_aiusage_source(path: Path) -> set[str]:
    code = java_code(source(path))
    for annotation in annotations(code):
        name = annotation["name"]
        require(name not in {"Controller", "RestController"} and not name.endswith("Mapping"),
                f"Unexpected HTTP annotation in aiusage: {path.name}")
    return set(JAVA_MODULE_REFERENCE.findall(code)) - {"aiusage"}


def verify_artifacts_and_module() -> None:
    for path in (
        JAVA / "shared/ports/AiUsageAdminPort.java",
        JAVA / "aiusage/ledger/AiUsageLedger.java",
        JAVA / "aiusage/ledger/AiUsageLedgerRepository.java",
        JAVA / "aiusage/provider/PaidLedgerDispatch.java",
        JAVA / "aiusage/read/AiUsageAdminReader.java",
        Path("frontend/src/features/admin/AdminAiUsagePanel.tsx"),
    ):
        require((ROOT / path).is_file(), f"Missing TG-029 artifact: {path}")
    dependencies: set[str] = set()
    for path in (ROOT / JAVA / "aiusage").rglob("*.java"):
        dependencies.update(verify_aiusage_source(path))
    require(dependencies == {"shared"}, "Expected shared as the only aiusage module dependency")


def controller_routes(body: str) -> list[tuple[str, str]]:
    code = java_code(body)
    routes: list[tuple[str, str]] = []
    prefixes: list[str] = []
    for annotation in annotations(code):
        name = annotation["name"]
        if not name.endswith("Mapping"):
            continue
        args = CONTROLLER_ARGUMENT.match(body, annotation.end())
        if args is None:
            raise ValueError(f"Expected literal AdministrationController route for @{name}")
        path = (args["path"] or args["body_path"])[1:-1]
        if name == "RequestMapping":
            require(re.match(r"\s*class\s+AdministrationController\b", code[args.end():]) is not None,
                    "AdministrationController permits a class-level RequestMapping only")
            prefixes.append(path)
        else:
            require(name in CONTROLLER_METHODS, f"Unexpected AdministrationController mapping @{name}")
            routes.append((CONTROLLER_METHODS[name], path))
    require(prefixes == [ADMIN_PREFIX], "Unexpected AdministrationController route prefix")
    return routes


def policy_routes(body: str) -> Iterator[tuple[str, str, str]]:
    code = java_code(body)
    constructor = re.search(r"\bRoutePolicy\s*\(\s*\)\s*\{([^{}]*)\}", code)
    if constructor is None:
        raise ValueError("Expected literal registrations in the RoutePolicy constructor")
    start, end = constructor.span(1)
    require(re.search(r"\bGuard\s*\.\s*Admin\b", code[:start] + code[end:]) is None,
            "Admin route registration outside the RoutePolicy constructor")
    registrations = body[start:end].strip().split(";")
    require(registrations[-1] == "", "Expected RoutePolicy registrations to end with semicolons")
    for registration in registrations[:-1]:
        match = POLICY_REGISTRATION.fullmatch(registration)
        if match is None:
            raise ValueError("Expected literal method, guard and paths in RoutePolicy")
        for path in re.findall(ROUTE_LITERAL, match["paths"]):
            yield match["method"], match["guard"], path[1:-1]


def verify_routes() -> None:
    controller = controller_routes(source(ADMIN))
    require(sorted(controller) == sorted(ADMIN_CONTROLLER_ROUTES),
            "AdministrationController differs from the approved Admin route allowlist")
    policy: list[tuple[str, str]] = []
    for method, guard, path in policy_routes(source(POLICY)):
        admin = path == "/admin" or path.startswith("/admin/")
        require(admin == (guard == "Admin"), "Admin prefix and RoutePolicy guard must agree")
        relative = path.removeprefix("/admin") if admin else path
        route = method, relative
        require(not USAGE_ROUTE.search(path) or (admin and route in USAGE_ROUTES),
                "Unexpected budget, ledger or paid dispatch route in RoutePolicy")
        if admin:
            policy.append(route)
    require(sorted(policy) == sorted(ADMIN_POLICY_ROUTES),
            "RoutePolicy differs from the approved Admin route allowlist")


def main() -> None:
    upstream = ROOT / "docs/coordination/tasks/TG-028/verify.py"
    subprocess.run([sys.executable, "-I", "-B", str(upstream)], cwd=ROOT, check=True)
    verify_migrations()
    verify_artifacts_and_module()
    verify_routes()
    print("PASS TG-029: V1-V8 bytes, aiusage dependencies, ledger artifacts and read-only Admin routes")


if __name__ == "__main__":
    main()
