"""TG-047 DB and vector index optimization governance verifier."""
from hashlib import sha256
from importlib.util import module_from_spec, spec_from_file_location
from pathlib import Path
import re
import subprocess
import sys
from types import ModuleType

ROOT = Path(__file__).resolve().parents[4]
BASE = "f8c76e4cd3cce29037333196b38983d30a8a8d5b"
PREVIOUS = "docs/coordination/tasks/TG-046H/verify.py"
REVIEWED = "612987a264359b14c1879acf6719d664bf2242b60d703af185af79791e5e773c"
V10 = "backend/src/main/resources/db/migration/V10__db_and_vector_indexes.sql"


def require(ok: bool, message: str) -> None:
    if not ok:
        raise ValueError(message)


def load_tg046h() -> ModuleType:
    path = ROOT / PREVIOUS
    require(path.resolve() == path and sha256(path.read_bytes()).hexdigest() == REVIEWED, "TG-046H verifier changed")
    spec = spec_from_file_location("tg046h", path)
    if not spec or not spec.loader:
        raise ImportError("Missing TG-046H helper")
    module = module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


tg046h = load_tg046h()
tg046 = tg046h.tg046
old = tg046.old
broker = tg046.broker


def verify_baseline() -> None:
    route_policy = broker.JAVA + "identity/RoutePolicy.java"
    protected = tuple(p for p in broker.PROTECTED if p not in (route_policy, broker.MIGRATIONS)) + (
        old.PREVIOUS,
        tg046.PREVIOUS,
        tg046h.PREVIOUS,
        PREVIOUS,
        "docker-compose.yml",
        ".github/workflows/ci.yml",
        ".env.example",
        ".env.docker.example",
        broker.RESOURCES + "application-postgres-it.yml",
        broker.RESOURCES + "application-local.yml",
        broker.JAVA + "resumes/ProcessingJobScheduler.java",
        broker.JAVA + "shared/health/DatabaseReadinessIndicator.java",
        broker.JAVA + "shared/ports/ProfileScreeningSummaryPort.java",
    )
    names = broker.git("ls-tree", "-r", "--name-only", BASE, "--", *protected, broker.MIGRATIONS).decode().splitlines()
    require(all(any(n == p or n.startswith(p + "/") for n in names) for p in protected), "Incomplete baseline")
    applied = {n for n in names if n.startswith(broker.MIGRATIONS + "/")}
    actual = {p.relative_to(ROOT).as_posix() for p in (ROOT / broker.MIGRATIONS).rglob("*") if not p.is_dir()}
    require(len(applied) == 9 and actual == applied | {V10}, "Expected V1-V9 plus only V10")
    for rev in (("--cached", BASE), ()):
        diff = broker.git("diff", "--name-only", "-z", "--no-ext-diff", *rev, "--", *protected, broker.MIGRATIONS)
        require(set(diff.decode().split("\0")) <= {"", V10}, "Protected diff")
    require(not broker.git("ls-files", "--others", "--exclude-standard", "-z", "--", *protected),
            "Untracked protected file")
    old.BASE = BASE
    old.verify_bytes(names)


def verify_v10_and_queries() -> None:
    v10_raw = broker.read(V10)
    v10_sql = " ".join(re.sub(r"--[^\n]*", "", v10_raw).split())
    required_clauses = (
        "CREATE EXTENSION IF NOT EXISTS pg_trgm WITH SCHEMA public;",
        "CREATE INDEX embedding_vec_hnsw_1536 ON public.embedding USING hnsw ((vec::vector(1536)) vector_cosine_ops)",
        "WHERE dimensions = 1536;",
        "CREATE INDEX embedding_model_dim_hash ON public.embedding (model_version, dimensions, content_hash) INCLUDE (document_id);",
        "CREATE INDEX audit_event_redacted_action_id ON public.audit_event (action_type, id) WHERE reason_code IS NOT NULL;",
        "CREATE INDEX audit_event_redacted_target_id ON public.audit_event (target_ref, id) WHERE reason_code IS NOT NULL;",
        "CREATE INDEX audit_event_redacted_occurred_id ON public.audit_event (occurred_at, id) WHERE reason_code IS NOT NULL;",
        "CREATE INDEX search_document_canonical_skills_gin ON public.search_document USING gin (canonical_skill_ids);",
        "CREATE INDEX search_document_location_trgm ON public.search_document USING gin (lower(location) gin_trgm_ops) WHERE location IS NOT NULL;",
    )
    require(all(clause in v10_sql for clause in required_clauses), "Missing required V10 clause")
    require(not re.search(r"\b(?:ALTER|DROP|REVOKE|TRUNCATE|GRANT|EXECUTE|DELETE|UPDATE|INSERT)\b", v10_sql, re.I),
            "Forbidden non-forward-only V10 statement")

    semantic = tg046.java_code(broker.JAVA + "discovery/JdbcSemanticSearchRepository.java")
    require("AS MATERIALIZED" not in semantic, "MATERIALIZED CTE must be removed from JdbcSemanticSearchRepository")
    require("SET LOCAL hnsw.iterative_scan = strict_order" in semantic, "Missing hnsw.iterative_scan guard")
    require("e.dimensions = 1536" in semantic and "(e.vec::vector(1536)) <=> ?::vector(1536)" in semantic,
            "Missing 1536 HNSW expression predicate/order")

    pipeline = tg046.java_code(broker.JAVA + "recruitment/PipelineService.java")
    summary_block = re.search(r"public JobScreeningSummary getJobScreeningSummary\s*\((.*?)JOB_SCREENING_SUMMARY_SQL\s*=", pipeline, re.S)
    require(bool(summary_block) and "classifyLatestByProfileIds" not in summary_block[1],
            "getJobScreeningSummary must not load applicants into Java via classifyLatestByProfileIds")
    require("JOB_SCREENING_SUMMARY_SQL" in pipeline and "COUNT(*) FILTER (" in pipeline,
            "Missing single-SQL COUNT(*) FILTER aggregate in PipelineService")

    it_src = broker.read("backend/src/test/java/com/talentgraph/ai/DbAndVectorIndexOptimizationIT.java")
    require("@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)" in it_src
            and "spring.datasource.hikari.maximum-pool-size" in it_src
            and "EXPLAIN (ANALYZE, BUFFERS" in it_src,
            "Missing DirtiesContext/pool-size/EXPLAIN guard in DbAndVectorIndexOptimizationIT")


def main() -> None:
    Path(__file__).read_bytes().decode("ascii")
    verify_baseline()
    tg046.verify_dag()
    tg046.verify_settings()
    tg046.verify_cache()
    old.verify_relay()
    tg046.verify_ci()
    tg046h.verify_hardening()
    verify_v10_and_queries()
    subprocess.run([sys.executable, "-I", "-B", "docs/change-requests/verify_cr002.py"], cwd=ROOT, check=True)
    print("PASS TG-047: V10 HNSW/GIN/trgm/audit indexes, semantic HNSW query, single-SQL screening summary, V1-V9 and DAG")


if __name__ == "__main__":
    main()
