from pathlib import Path
import re
import subprocess
import sys
import yaml

root = Path(__file__).resolve().parents[2]


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8-sig")


def check(cond: bool, msg: str) -> None:
    if not cond:
        raise ValueError(msg)


# 1. Delegate frozen Phase 1 SHA-256 baseline & workspace link/credential scan to latest TG verifier (single source of truth).
latest_verifier = sorted((root / "docs/coordination/tasks").glob("TG-*/verify.py"))[-1]
res = subprocess.run([sys.executable, "-I", "-B", str(latest_verifier)], capture_output=True, text=True)
check(res.returncode == 0, f"Upstream verifier {latest_verifier.name} failed:\n{res.stdout}\n{res.stderr}")
print(f"PASS CR-001 upstream verifier ({latest_verifier.parent.name}/verify.py) + 6/6 frozen Phase 1 baselines")

# 2. Verify forward-only Flyway V1-V6 untouched and V7 present with USD 100 cap & cv_screening_result.
migrations_dir = root / "backend/src/main/resources/db/migration"
migrations = sorted(p.name for p in migrations_dir.glob("V*.sql"))
check(migrations == [
    "V1__extensions.sql",
    "V2__identity_and_profiles.sql",
    "V3__recruitment_and_pipeline.sql",
    "V4__resumes_processing_and_discovery.sql",
    "V5__administration_audit_budget_and_privileges.sql",
    "V6__indexes.sql",
    "V7__budget_v2_and_cv_screening.sql",
], f"Unexpected migrations list: {migrations}")
# Verify V1-V6 bytes match accepted TG-023 commit 75e951e cleanly when Git history is available (no embedded hex literals).
if (root / ".git").exists():
    diff_res = subprocess.run(
        ["git", "-C", str(root), "diff", "--quiet", "75e951e", "--",
         "backend/src/main/resources/db/migration/V1__extensions.sql",
         "backend/src/main/resources/db/migration/V2__identity_and_profiles.sql",
         "backend/src/main/resources/db/migration/V3__recruitment_and_pipeline.sql",
         "backend/src/main/resources/db/migration/V4__resumes_processing_and_discovery.sql",
         "backend/src/main/resources/db/migration/V5__administration_audit_budget_and_privileges.sql",
         "backend/src/main/resources/db/migration/V6__indexes.sql"],
        capture_output=True, text=True)
    check(diff_res.returncode == 0, "Applied Flyway migrations V1-V6 differ from accepted TG-023 baseline 75e951e")
v7 = read(migrations_dir / "V7__budget_v2_and_cv_screening.sql")
for needle in [
    "cap_usd <= 100.000000",
    "authorized_ceiling BETWEEN 0 AND 100.000000",
    "SET cap_usd = 100.000000",
    "CREATE TABLE cv_screening_result",
    "FOREIGN KEY (profile_id, duplicate_of_resume_id) REFERENCES resume(profile_id, id)",
    "NOT (stage2_eligible AND screening_status <> 'VALID')",
    "GRANT SELECT, INSERT, UPDATE, DELETE ON cv_screening_result TO talentgraph_app",
]:
    check(needle in v7, f"Missing V7 SQL clause: {needle}")
print("PASS CR-001 forward-only Flyway V7 checks")

# 3. Verify synchronized USD 100.000000 config and strict mock-AI default across app/Docker/CI/env templates.
app_yml = read(root / "backend/src/main/resources/application.yml")
check('lifetime-cap-usd: "${AI_LIFETIME_CAP_USD:100.000000}"' in app_yml, "application.yml cap mismatch")
for env_name in [".env.example", ".env.docker.example"]:
    env_txt = read(root / env_name)
    check("AI_PROVIDER_MODE=mock" in env_txt, f"{env_name} mock mode missing")
    check("AI_PAID_DISPATCH_ENABLED=false" in env_txt, f"{env_name} paid dispatch off missing")
    check("AI_LIFETIME_CAP_USD=100.000000" in env_txt, f"{env_name} USD 100 cap missing")

compose = yaml.load(read(root / "docker-compose.yml"), Loader=yaml.BaseLoader)
be_env = compose["services"]["backend"]["environment"]
check(be_env["AI_PROVIDER_MODE"] == "mock"
      and be_env["AI_PAID_DISPATCH_ENABLED"] == "false"
      and be_env["AI_LIFETIME_CAP_USD"] == "100.000000"
      and be_env["OPENAI_API_KEY"] == "", "docker-compose.yml AI config mismatch")

ci = yaml.load(read(root / ".github/workflows/ci.yml"), Loader=yaml.BaseLoader)
check(ci["env"]["AI_PROVIDER_MODE"] == "mock"
      and ci["env"]["AI_PAID_DISPATCH_ENABLED"] == "false"
      and ci["env"]["AI_LIFETIME_CAP_USD"] == "100.000000"
      and ci["env"]["OPENAI_API_KEY"] == "", "ci.yml AI env mismatch")
print("PASS CR-001 synchronized USD 100 config & mock AI default")

# 4. Verify all required V2.0 addenda & diagrams exist and cover FR-24..FR-33, ADR-013..ADR-016, Mermaid diagrams.
required_docs = [
    "docs/change-requests/CR-001-MASTER-UPDATE-V2.0.md",
    "docs/architecture/ADRS-V2.md",
    "docs/architecture/ARCHITECTURE-V2-DIAGRAMS.md",
    "docs/requirements/SRS-V2-ADDENDUM.md",
    "docs/api/API-CONTRACT-V2-ADDENDUM.md",
    "docs/design/UI-UX-SPEC-V2-ADDENDUM.md",
]
for rel in required_docs:
    check((root / rel).is_file(), f"Missing CR-001 document: {rel}")

srs_v2 = read(root / "docs/requirements/SRS-V2-ADDENDUM.md")
for fr in range(24, 34):
    check(f"FR-{fr}" in srs_v2, f"Missing FR-{fr} in SRS-V2-ADDENDUM.md")
for nfr in range(1, 15):
    check(f"NFR-{nfr:02d}" in srs_v2, f"Missing NFR-{nfr:02d} in SRS-V2-ADDENDUM.md")

adrs_v2 = read(root / "docs/architecture/ADRS-V2.md")
for adr in range(13, 17):
    check(f"ADR-0{adr}" in adrs_v2, f"Missing ADR-0{adr} in ADRS-V2.md")

diagrams = read(root / "docs/architecture/ARCHITECTURE-V2-DIAGRAMS.md")
mermaid_blocks = re.findall(r"```mermaid\b", diagrams)
check(len(mermaid_blocks) >= 12, f"Expected >=12 Mermaid diagrams, found {len(mermaid_blocks)}")
print(f"PASS CR-001 V2.0 documentation suite ({len(mermaid_blocks)} Mermaid diagrams, FR-24..33, NFR-01..14, ADR-013..016)")
