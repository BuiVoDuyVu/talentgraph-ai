"""Verify the CR-002 migration, configuration and specification."""

from collections.abc import Iterable
from pathlib import Path
import re
import subprocess
import sys
from typing import cast

import yaml


ROOT = Path(__file__).resolve().parents[2]
BASELINE = "e030f26"
MIGRATIONS = Path("backend/src/main/resources/db/migration")
V8 = "V8__budget_cap_usd20.sql"
MIGRATION_NAME = re.compile(r"V([1-9][0-9]*)__[a-z0-9_]+\.sql")
CAP_USD = "20.000000"
DEFAULT_ENV = {
    "AI_PROVIDER_MODE": "mock",
    "AI_PAID_DISPATCH_ENABLED": "false",
    "AI_LIFETIME_CAP_USD": CAP_USD,
    "OPENAI_API_KEY": "",
}
APP_AI_DEFAULTS = {
    "provider-mode": "${AI_PROVIDER_MODE:mock}",
    "paid-dispatch-enabled": "${AI_PAID_DISPATCH_ENABLED:false}",
    "lifetime-cap-usd": "${AI_LIFETIME_CAP_USD:" + CAP_USD + "}",
}
LATEST_TASK_COMMAND = (
    'python -I -B -c "import pathlib, subprocess, sys; latest = '
    "sorted(pathlib.Path('docs/coordination/tasks').glob('TG-*/verify.py'))[-1]; "
    "print('Running', latest); sys.exit(subprocess.call([sys.executable, '-I', '-B', str(latest)]))\""
)


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def read(path: str | Path) -> str:
    return (ROOT / path).read_text(encoding="utf-8")


def verify_task_chain() -> None:
    # Later task verifiers can call CR-002 without recursing into themselves.
    latest = ROOT / "docs/coordination/tasks/TG-027/verify.py"
    subprocess.run([sys.executable, "-I", "-B", str(latest)], cwd=ROOT, check=True)
    print(f"PASS CR-002 upstream verifier ({latest.parent.name}/verify.py)")


def versioned_migrations(paths: Iterable[Path]) -> dict[int, Path]:
    versions: dict[int, Path] = {}
    for path in sorted(paths):
        match = MIGRATION_NAME.fullmatch(path.name)
        if match is None:
            raise ValueError(f"Invalid forward-only Flyway migration filename: {path}")
        version = int(match[1])
        require(version not in versions, f"Duplicate Flyway version: V{version}")
        versions[version] = path
    return versions


def verify_migration_inventory() -> None:
    paths = subprocess.check_output(
        ["git", "ls-tree", "-r", "--name-only", BASELINE, "--", MIGRATIONS.as_posix()],
        cwd=ROOT,
        text=True,
    ).splitlines()
    baseline = versioned_migrations(Path(path) for path in paths)
    require(set(baseline) == set(range(1, 8)), "Expected V1 through V7 in the accepted task baseline")
    working = versioned_migrations(
        path.relative_to(ROOT) for path in (ROOT / MIGRATIONS).rglob("*")
        if path.is_file() and path.suffix.lower() == ".sql"
    )
    require(working.get(8) == MIGRATIONS / V8, f"Expected V8 at {MIGRATIONS / V8}")
    for version, path in baseline.items():
        require(working.get(version) == path, f"Applied migration is missing or renamed: {path}")
        expected = subprocess.check_output(["git", "show", f"{BASELINE}:{path.as_posix()}"], cwd=ROOT)
        require((ROOT / path).read_bytes() == expected, f"Applied migration changed: {path}")


def sql_position(sql: str, pattern: str, label: str) -> int:
    match = re.search(pattern, sql)
    if match is None:
        raise ValueError(f"Missing V8 clause: {label}")
    return match.start()


def verify_v8_preflight(sql: str) -> int:
    lock = sql_position(
        sql,
        r"lock table public\.project_budget, public\.budget_envelope, public\.cost_entry "
        r"in access exclusive mode;",
        "canonical table locks",
    )
    missing_project = r"if not exists\s*\(\s*select 1 from public\.project_budget where id = 1\s*\) then"
    envelope_limit = (
        r"if exists\s*\(\s*select 1 from public\.budget_envelope where "
        r"authorized_ceiling > 20\.000000\s*\) or\s*\(\s*select "
        r"coalesce\(sum\(authorized_ceiling\),\s*0\) from public\.budget_envelope\s*\)"
        r" > 20\.000000 then"
    )
    exposure_limit = (
        r"if\s*\(\s*select coalesce\(\s*sum\(\s*case when state = 'settled' then "
        r"coalesce\(actual_settled, reserved_max\) when state = 'released' then 0 "
        r"else reserved_max end\s*\),\s*0\s*\) from public\.cost_entry where project_id = 1\s*\)"
        r" > 20\.000000 then"
    )
    checks = (
        sql_position(sql, missing_project + " raise exception", "project budget singleton preflight"),
        sql_position(sql, envelope_limit + " raise exception", "individual and aggregate envelope preflight"),
        sql_position(sql, exposure_limit + " raise exception", "aggregate cost exposure preflight"),
    )
    require(lock < min(checks), "V8 must lock budget tables before preflight")
    return max(checks)


def verify_v8_order(sql: str) -> None:
    guard_at = verify_v8_preflight(sql)
    project_drop = verify_v8_drop(sql, "project_budget", "cap_usd")
    envelope_drop = verify_v8_drop(sql, "budget_envelope", "authorized_ceiling")
    update_at = sql_position(
        sql,
        r"update public\.project_budget set cap_usd = 20\.000000,\s*"
        r"updated_at = current_timestamp where id = 1;",
        "singleton update",
    )
    checks_at = (
        sql_position(sql, r"alter table public\.project_budget add constraint "
                     r"project_budget_cap_usd_v21_check check\s*\(cap_usd > 0 and cap_usd <= 20\.000000\)",
                     "project budget CHECK"),
        sql_position(sql, r"alter table public\.budget_envelope add constraint "
                     r"budget_envelope_ceiling_v21_check check\s*\(authorized_ceiling between 0 and 20\.000000\)",
                     "envelope CHECK"),
    )
    require(guard_at < min(project_drop, envelope_drop)
            <= max(project_drop, envelope_drop) < update_at < min(checks_at),
            "V8 must validate, drop old CHECKs, update the cap and then add new CHECKs")


def verify_v8_drop(sql: str, table: str, column: str) -> int:
    return sql_position(
        sql,
        r"select c\.conname from pg_constraint c join pg_attribute a "
        r"on a\.attrelid = c\.conrelid and a\.attnum = any\s*\(c\.conkey\) "
        rf"where c\.conrelid = 'public\.{table}'::regclass "
        rf"and c\.contype = 'c' and a\.attname = '{column}' "
        r"and c\.conkey = array\s*\[a\.attnum\] "
        rf"loop execute format\('alter table public\.{table} drop constraint %i',\s*\w+\.conname\)",
        f"{table}.{column} catalog-filtered CHECK removal",
    )


def verify_migrations() -> None:
    verify_migration_inventory()
    stripped = re.sub(r"--[^\n]*|/\*.*?\*/", " ", read(MIGRATIONS / V8), flags=re.DOTALL)
    sql = " ".join(stripped.lower().split())
    require(sql.count("drop constraint") == 2, "V8 must contain only two catalog-filtered DROP clauses")
    require(re.search(r"\b(?:grant|reconciled|execution_gate_enabled)\b", sql) is None,
            "V8 must preserve grants and project gate flags")
    verify_v8_order(sql)
    print("PASS V1-V7 bytes and V8 preflight, CHECK replacement and cap update order")


def yaml_section(value: object, *names: str) -> dict[str, object]:
    section = "<root>"
    for name in names:
        if not isinstance(value, dict) or name not in value:
            raise ValueError(f"Missing YAML section {section}.{name}")
        value = value[name]
        section = f"{section}.{name}"
    if not isinstance(value, dict):
        raise ValueError(f"Expected a YAML mapping at {section}")
    return cast(dict[str, object], value)


def verify_settings(actual: dict[str, object], expected: dict[str, str], filename: str) -> None:
    for name, value in expected.items():
        require(actual.get(name) == value, f"{filename} has incorrect {name}")


def verify_env_template(filename: str) -> None:
    lines = read(filename).splitlines()
    for name, value in DEFAULT_ENV.items():
        matches = [line for line in lines
                   if re.match(rf"\s*(?:export\s+)?{name}\s*=", line)]
        require(matches == [f"{name}={value}"], f"{filename} has incorrect or duplicate {name}")


def verify_config() -> None:
    app_name = "backend/src/main/resources/application.yml"
    app: object = yaml.load(read(app_name), Loader=yaml.BaseLoader)
    verify_settings(yaml_section(app, "app", "ai"), APP_AI_DEFAULTS, app_name)
    verify_settings(yaml_section(app), {"OPENAI_API_KEY": ""}, app_name)

    for filename in (".env.example", ".env.docker.example"):
        verify_env_template(filename)
    verify_setup_cap()

    compose_name = "docker-compose.yml"
    compose: object = yaml.load(read(compose_name), Loader=yaml.BaseLoader)
    verify_settings(yaml_section(compose, "services", "backend", "environment"), DEFAULT_ENV, compose_name)

    ci_name = ".github/workflows/ci.yml"
    ci_text = read(ci_name)
    workflow: object = yaml.load(ci_text, Loader=yaml.BaseLoader)
    verify_settings(yaml_section(workflow, "env"), DEFAULT_ENV, ci_name)
    verify_ci_command(workflow, ci_text)
    print("PASS USD 20 cap in setup and safe AI defaults across app, templates, Compose and CI")


def verify_setup_cap() -> None:
    setup = read("scripts/setup/Install-TalentGraphPrereqs.ps1")
    values = re.findall(r"(?m)^[ \t]*'AI_LIFETIME_CAP_USD'[ \t]*=[ \t]*'([^']*)'[ \t]*$", setup)
    require(values == [CAP_USD], "Bootstrap must generate a single USD 20 cap assignment")


def verify_ci_mock_guard(steps: list[dict[str, object]]) -> None:
    assertions = [step for step in steps if step.get("name") == "Assert mock-only AI before verification"]
    require(len(assertions) == 1 and assertions[0].get("shell") == "bash", "Missing CI mock-only assertion")
    run = assertions[0].get("run")
    if not isinstance(run, str):
        raise ValueError("Missing CI mock-only assertion commands")
    commands = [line for raw in run.splitlines() if (line := raw.strip()) and not line.startswith("#")]
    expected = [
        "set -eu",
        'test "$AI_PROVIDER_MODE" = mock',
        'test "$AI_PAID_DISPATCH_ENABLED" = false',
        f'test "$AI_LIFETIME_CAP_USD" = {CAP_USD}',
        'test -z "${OPENAI_API_KEY:-}"',
    ]
    require(commands == expected, "CI mock-only assertions must run as active shell commands")


def verify_ci_command(workflow: object, ci_text: str) -> None:
    governance = yaml_section(workflow, "jobs", "governance-and-secrets")
    require("if" not in governance and governance.get("continue-on-error", "false") == "false",
            "CI governance job must be required")
    steps = governance.get("steps")
    if not isinstance(steps, list):
        raise ValueError("Missing CI governance steps")
    required_steps = [cast(dict[str, object], step) for step in steps if isinstance(step, dict)
                      and "if" not in step and step.get("continue-on-error", "false") == "false"]
    expected = "python -I -B docs/change-requests/verify_cr002.py"
    commands = [step.get("run") for step in required_steps]
    require(commands.count(expected) == 1, "Expected one unskippable CR-002 CI verifier command")
    require(commands.count(LATEST_TASK_COMMAND) == 1, "Expected an unskippable latest-task CI verifier command")
    require("verify_cr001.py" not in ci_text, "Historical CR-001 verifier must not run in CI")
    verify_ci_mock_guard(required_steps)


def verify_documents() -> None:
    require(bool(read("docs/change-requests/CR-002-ENTERPRISE-INFOSEC-USD20.md").strip()),
            "Missing CR-002 specification")
    require("SEC-STD-001" in read("docs/security/ENTERPRISE-INFOSEC-CODING-STANDARD.md"),
            "Missing SEC-STD-001")
    require("ADR-017" in read("docs/architecture/ADRS-V2.md"), "Missing ADR-017")
    diagrams = re.findall(r"^\s{0,3}```mermaid\b", read("docs/architecture/ARCHITECTURE-V2-DIAGRAMS.md"),
                          flags=re.MULTILINE)
    require(len(diagrams) >= 14, f"Expected at least 14 Mermaid diagrams, found {len(diagrams)}")
    requirements = read("docs/requirements/SRS-V2-ADDENDUM.md")
    for identifier in [*(f"FR-{number}" for number in range(24, 34)),
                       *(f"NFR-{number:02d}" for number in range(1, 15))]:
        require(re.search(rf"\b{identifier}\b", requirements) is not None, f"Missing {identifier} in V2 SRS")
    print(f"PASS CR-002 documentation ({len(diagrams)} Mermaid diagrams, ADR-017, FR-24..33, NFR-01..14)")


def main() -> None:
    verify_task_chain()
    verify_migrations()
    verify_config()
    verify_documents()


if __name__ == "__main__":
    main()
