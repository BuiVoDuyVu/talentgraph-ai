"""Check the TG-026 working tree against its accepted local Git baseline."""
from graphlib import TopologicalSorter
from pathlib import Path
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[4]
subprocess.run(
    [sys.executable, "-I", "-B", str(ROOT / "docs/coordination/tasks/TG-025/verify.py"), "--workspace-only"],
    check=True,
)
BASE = "f461038"
JAVA = ROOT / "backend/src/main/java/com/talentgraph/ai"
MODULES = {"identity", "profiles", "recruitment", "resumes", "discovery", "administration", "aiusage"}
FROZEN = (
    "docs/architecture/ADRS.md", "docs/architecture/DATABASE-DESIGN.md",
    "docs/api/API-CONTRACT.md", "docs/architecture/AI-PIPELINE-DESIGN.md",
    "docs/security/SECURITY-PRIVACY-DESIGN.md", "docs/design/UI-UX-SPEC.md",
)
migrations = "backend/src/main/resources/db/migration"
historical = subprocess.check_output(
    ["git", "ls-tree", "-r", "--name-only", BASE, migrations], cwd=ROOT, text=True
).splitlines()
if len(historical) != 7:
    raise ValueError("Expected seven accepted Flyway migrations")
for name in (*FROZEN, *historical):
    expected = subprocess.check_output(["git", "show", f"{BASE}:{name}"], cwd=ROOT)
    if (ROOT / name).read_bytes() != expected:
        raise ValueError(f"Accepted baseline changed: {name}")
print("PASS six frozen documents and seven applied migrations")

if {p.name for p in JAVA.iterdir() if p.is_dir()} != MODULES | {"shared"}:
    raise ValueError("Unexpected business module inventory")
edges = {module: set() for module in MODULES | {"shared"}}
for module in edges:
    for source in (JAVA / module).rglob("*.java"):
        references = re.findall(r"\bcom\.talentgraph\.ai\.(\w+)\.", source.read_text(encoding="utf8"))
        edges[module].update(target for target in references if target != module and target in edges)
tuple(TopologicalSorter(edges).static_order())
if edges["aiusage"] - {"shared"} or edges["shared"]:
    raise ValueError("AI Usage or shared contracts depend on a business module")
print("PASS module graph and AI Usage boundary")
