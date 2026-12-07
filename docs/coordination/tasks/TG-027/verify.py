"""Verify the frozen baselines, module boundaries and local TG-027 delivery."""
from pathlib import Path
import subprocess
import sys


def main() -> None:
    root = Path(__file__).resolve().parents[4]
    baseline = root / "docs/coordination/tasks/TG-026/verify.py"
    subprocess.run([sys.executable, "-I", "-B", str(baseline)], cwd=root, check=True)
    extraction = root / "backend/src/main/java/com/talentgraph/ai/resumes/extraction"
    required = ("ExtractionController", "Stage2ExtractionService", "ProviderOutputValidator",
                "EvidenceOffsetResolver", "SkillTaxonomyLookup")
    for name in required:
        if not (extraction / f"{name}.java").is_file():
            raise FileNotFoundError(name)


if __name__ == "__main__":
    main()
